package com.quantstrato.quantumlink;

import static com.quantstrato.quantumlink.Protocol.*;

import android.bluetooth.*;
import android.content.*;
import android.os.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

// Quantum Reader RFCOMM and authentication transport, adapted under AGPL-3.0.
final class DirectClient {
  interface Ui {
    void log(String s);

    void state(String s);

    default void onMessage(JSONObject message) {}

    default void onAuthenticated() {}

    default void onPong() {}

    default void onHeartbeat() {}

    default void onDisconnected() {}

    default void onSetupFailed(String reason) {}

    default void onChannelReady() {}

    default void onProbeReady() {}

    default void onAuthRejected() {}

  }

  private final Context ctx;
  private final Ui ui;
  private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
  private final BlockingQueue<Packet> rx = new LinkedBlockingQueue<>(100);
  private final Parser parser = new Parser();
  private volatile BluetoothSocket socket;
  private volatile long generation;
  private volatile boolean linkReady;
  private volatile boolean channel, paired, closed, connecting, authInProgress;
  private final PeerIdentity peer;
  private int slice = 244, support = -1, authVersion = 0, encryptMethod = 0;
  private boolean usesGcm;
  private byte[] session;
  private String deviceAddr;
  private int sequence = 1, msgId = 1000, awaiting = 0, sent = 0, received = 0;
  private long pongDeadline, nextHeartbeat;
  private boolean heartbeat;

  private void checkLink() throws Exception {
    if (nextHeartbeat == 0
        || awaiting != 0
        || SystemClock.elapsedRealtime() < nextHeartbeat) return;
    heartbeat = true;
    awaiting = ++msgId;
    pongDeadline = System.currentTimeMillis() + 8000;
    sendMessage("ping", awaiting);
  }

  DirectClient(Context ctx, PeerIdentity peer, Ui ui) {
    this.ctx = ctx.getApplicationContext();
    this.peer = peer;
    this.ui = ui;
    worker.scheduleWithFixedDelay(this::drain, 0, 15, TimeUnit.MILLISECONDS);
  }

  boolean isChannel() {
    return channel;
  }

  boolean isPaired() {
    return paired;
  }

  void connectBr(BluetoothDevice dev) {
    if (closed) return;
    if (authInProgress || connecting) {
      ui.log("连接或认证正在进行，请等待");
      return;
    }
    if (channel) {
      ui.log("RFCOMM/现有通道已经连接，请先断开");
      return;
    }
    try {
      if (dev.getBondState() != BluetoothDevice.BOND_BONDED) {
        ui.onSetupFailed("请选择已配对的手表");
        return;
      }
    } catch (SecurityException denied) {
      ui.onSetupFailed("需要附近设备权限才能连接手表");
      return;
    }
    disconnect();
    long epoch = generation;
    deviceAddr = dev.getAddress();
    connecting = true;
    parser.reset();
    rx.clear();
    ui.state("正在连接经典蓝牙 RFCOMM…");
    Thread th =
        new Thread(
            () -> {
              try {
                // Allow the previous socket and stopScan operation time to settle.
                Thread.sleep(700);
                for (int attempt = 1; attempt <= 2 && epoch == generation && !closed; attempt++) {
                  BluetoothSocket s = null;
                  boolean opened = false;
                  try {
                    ui.log("RFCOMM 连接尝试 " + attempt + "/2");
                    s =
                        dev.createRfcommSocketToServiceRecord(
                            UUID.fromString("82FF3820-8411-400C-B85A-55BDB32CF060"));
                    if (epoch != generation || closed) {
                      s.close();
                      return;
                    }
                    socket = s;
                    final BluetoothSocket pending = s;
                    new Handler(Looper.getMainLooper())
                        .postDelayed(
                            () -> {
                              if (epoch == generation
                                  && socket == pending
                                  && connecting
                                  && !channel)
                                try {
                                  pending.close();
                                } catch (Exception ignored) {
                                }
                            },
                            15000);
                    s.connect();
                    if (epoch != generation || closed) {
                      s.close();
                      return;
                    }
                    opened = true;
                    channel = true;
                    connecting = false;
                    linkReady = false;
                    ui.state("RFCOMM 通道已打开（尚未认证）");
                    ui.log("经典蓝牙通道已打开；准备只读探测");
                    ui.onChannelReady();
                    byte[] buf = new byte[1032];
                    java.io.InputStream in = s.getInputStream();
                    while (socket == s && channel && !closed) {
                      int n = in.read(buf);
                      if (n < 0) break;
                      if (n > 0) notifyBytes(Arrays.copyOf(buf, n));
                    }
                  } catch (SecurityException denied) {
                    if (epoch == generation && !closed)
                      ui.onSetupFailed("需要附近设备权限才能连接手表");
                    return;
                  } catch (Exception e) {
                    if (epoch == generation && !closed)
                      ui.log(
                          "RFCOMM "
                              + (opened ? "读取断开" : "连接失败")
                              + "："
                              + e.getClass().getSimpleName()
                              + " "
                              + safeProblem(e));
                  } finally {
                    if (s != null)
                      try {
                        s.close();
                      } catch (Exception ignored) {
                      }
                    if (epoch == generation) {
                      socket = null;
                      channel = false;
                      paired = false;
                      session = null;
                      linkReady = false;
                      rx.clear();
                      parser.reset();
                    }
                  }
                  if (opened || epoch != generation || closed) break;
                  if (attempt < 2) {
                    ui.log("等待 1.2 秒后只重试一次连接（不会重新绑定）");
                    Thread.sleep(1200);
                  }
                }
              } catch (InterruptedException ignored) {
              } finally {
                if (epoch == generation) {
                  connecting = false;
                  channel = false;
                  paired = false;
                  session = null;
                  linkReady = false;
                  ui.onDisconnected();
                }
              }
            },
            "Watch-RFCOMM");
    th.setDaemon(true);
    th.start();
  }

  private static String safeProblem(Exception e) {
    String s = e.getMessage();
    if (s == null) return "";
    return s.replaceAll("(?i)[0-9a-f]{12,}", "[已隐藏]")
        .substring(0, Math.min(120, s.replaceAll("(?i)[0-9a-f]{12,}", "[已隐藏]").length()));
  }

  private void notifyBytes(byte[] value) {
    if (value == null) return;
    try {
      for (Packet p : parser.feed(value)) {
        if (!rx.offer(p)) {
          ui.log("接收队列已满，断开");
          disconnect();
          break;
        }
      }
    } catch (Exception e) {
      ui.log("数据帧校验错误: " + e.getMessage());
    }
  }

  private void sendFrames(int s, int c, TLV t, boolean encrypted, boolean sliced) throws Exception {
    if (!channel || socket == null)
      throw new IOException2("通道未连接");
    byte[] body = (encrypted ? Protocol.encrypt(t, session, usesGcm) : t).encode();
    int limit = 1032; // Reader RFCOMM write limit (1035 - 3).
    List<byte[]> frames =
        sliced
            ? Protocol.frames(s, c, body, Math.max(20, Math.min(limit, slice)))
            : Collections.singletonList(Protocol.frame(s, c, body));
    for (byte[] f : frames)
      for (int i = 0; i < f.length; i += limit)
        write(Arrays.copyOfRange(f, i, Math.min(i + limit, f.length)));
  }

  private void write(byte[] data) throws Exception {
    BluetoothSocket br = socket;
    if (br == null || !channel) throw new IOException2("经典蓝牙断开");
    br.getOutputStream().write(data);
    br.getOutputStream().flush();
  }

  private TLV request(
      int s, int c, TLV t, boolean encrypted, boolean sliced, int seconds, String label)
      throws Exception {
    ui.log(label);
    sendFrames(s, c, t, encrypted, sliced);
    long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    while (channel && !closed && System.nanoTime() < until) {
      Packet p = rx.poll(200, TimeUnit.MILLISECONDS);
      if (p == null) continue;
      TLV a;
      try {
        a = p.tlv();
        if (a.num(0x7c, 0) == 1) a = Protocol.decrypt(a, session, usesGcm);
      } catch (Exception ex) {
        ui.log("忽略无法验证的帧 " + p.s + "/" + p.c);
        continue;
      }
      if (p.s == s && p.c == c) return a;
      if (paired) handle(p, a);
    }
    throw new IOException2(label + " 超时或断开");
  }

  private void linkParams() throws Exception {
    TLV l = request(1, 1, new TLV().e(1).e(2).e(3).e(4), false, false, 8, "读取 LinkParams（只读）");
    slice = l.num(2, 244);
    if (slice < 20) slice = 244;
    support = l.num(7, -1);
    byte[] v = l.val(5);
    authVersion = v != null && v.length >= 2 ? u(v[1]) : 0;
    encryptMethod = l.num(0x0c, 0);
    usesGcm = encryptMethod == 1 || support == 4;
    ui.log(
        "支持类型 "
            + support
            + "；认证版本 "
            + authVersion
            + "；"
            + (usesGcm ? "AES-GCM" : "AES-CBC")
            + "；切片 "
            + slice);
    ui.log("绑定状态码 " + l.num(9, -1) + "（只读，不会自动更改）");
    linkReady = true;
  }

  void probe() {
    worker.execute(
        () -> {
          if (!channel || paired || authInProgress) {
            ui.log("当前不能探测");
            return;
          }
          try {
            linkParams();
            ui.state("LinkParams 成功，准备身份认证");
            ui.onProbeReady();
          } catch (Exception e) {
            ui.onSetupFailed("协议探测失败，请重新连接");
            ui.log(e.getMessage());
          }
        });
  }

  void authenticate() {
    if (authInProgress || paired) return;
    authInProgress = true;
    worker.execute(
        () -> {
          boolean rejected = false;
          try {
            if (!channel) throw new IOException2("先连接经典蓝牙通道");
            ui.state("正在身份认证（不发送账号设置）");
            if (!linkReady) linkParams();
            else ui.log("沿用本次连接已读取的 LinkParams");
            if (support != 1 && support != 3 && support != 4)
              throw new IOException2("该手表不是支持的 HiChain 类型 " + support + "；已停止");
            byte[] device = identity();
            int mode = support == 4 ? 4 : 2;
            TLV n = new TLV().put(1, b(mode)).put(2, b(1)).put(5, device).put(3, b(1)).put(4, b(0));
            if (mode == 4) n.e(6).put(7, text(Build.MODEL));
            if (encryptMethod == 1) n.put(0x0d, b(1));
            TLV nr = request(1, 0x33, n, false, false, 10, "安全协商");
            int code = first(nr, 0x7f), a = first(nr, 1), v = first(nr, 2);
            int type = a == 1 ? 0x186a0 : -1;
            if (v >= 0) type = (byte) v;
            if (a == 4 && v >= 0) type ^= 4;
            if (code >= 0) type = (byte) code;
            ui.log("安全协商响应认证类型 " + type);
            if (!(type == 0x186a0 || (type ^ 1) == 4 || (type ^ 2) == 4))
              throw new IOException2("认证类型 " + type + " 非 HiChain；停止");
            byte[] token = loadToken();
            boolean saved = token != null;
            if (token == null) {
              TLV pr = request(1, 0x2c, new TLV().e(1), false, false, 10, "请求本人手表配对 PIN");
              byte[] pin = Protocol.pin(pr, authVersion, encryptMethod);
              if (pin.length == 0) throw new IOException2("空 PIN");
              ui.state("等待手表认证，可在表上确认配对");
              token =
                  Protocol.hichain(
                      1,
                      sha(text(hex(pin))),
                      device,
                      (t, sec, label) -> request(1, 0x28, t, false, true, sec, label),
                      ui::log);
              Arrays.fill(pin, (byte) 0);
            } else ui.log("使用本应用以前完成认证的本地凭据");
            try {
              session =
                  Protocol.hichain(
                      2,
                      token,
                      device,
                      (t, sec, label) -> request(1, 0x28, t, false, true, sec, label),
                      ui::log);
            } catch (Exception ex) {
              if (saved) {
                ui.log("已保存凭据可能被运动健康重连替换；若是身份或 HMAC 校验失败，请仅清除本 APP 凭据，重新连接认证。不会自动重配对。");
                String m = ex.getMessage();
                rejected =
                    m != null
                        && (m.contains("groupErrorMsg")
                            || m.contains("errorCode")
                            || m.contains("验证失败"));
              }
              throw ex;
            }
            // No Account Setup / Extended Account / synchronization commands are implemented.
            paired = true;
            saveToken(token);
            ui.state("HiChain 认证完成 · 不发送账号设置");
            ui.log("已完成认证");
          } catch (Exception e) {
            rejected |= e instanceof LocalCredentialException;
            session = null;
            paired = false;
            linkReady = false;
            ui.state("认证未完成，已停止");
            ui.log(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            ui.log("先点断开，等几秒重连；如为旧凭据拒绝，可明确清除本应用凭据。不要重置手表。");
          } finally {
            authInProgress = false;
            if (paired) ui.onAuthenticated();
            else if (rejected) ui.onAuthRejected();
            else ui.onSetupFailed("认证未完成，请重新连接");
          }
        });
  }

  private int first(TLV t, int tag) {
    byte[] a = t.val(tag);
    return a == null || a.length == 0 ? -1 : u(a[0]);
  }

  private byte[] identity() {
    SharedPreferences p = ctx.getSharedPreferences("pair", 0);
    String id = p.getString("id", null);
    if (id == null) {
      id = hex(rand(16));
      p.edit().putString("id", id).apply();
    }
    return text(id);
  }

  private javax.crypto.SecretKey key() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    String alias = "QuantumLinkDirect";
    if (ks.containsAlias(alias)) return (javax.crypto.SecretKey) ks.getKey(alias, null);
    KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
    gen.init(
        new KeyGenParameterSpec.Builder(
                alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build());
    return gen.generateKey();
  }

  private byte[] loadToken() throws Exception {
    try {
      String v = ctx.getSharedPreferences("pair", 0).getString(AppState.tokenKey(deviceAddr, peer.fingerprint), null);
      if (v == null) return null;
      byte[] blob = Base64.decode(v, Base64.NO_WRAP);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(
          Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Arrays.copyOfRange(blob, 0, 12)));
      return c.doFinal(Arrays.copyOfRange(blob, 12, blob.length));
    } catch (Exception e) {
      throw new LocalCredentialException();
    }
  }

  private void saveToken(byte[] token) {
    try {
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.ENCRYPT_MODE, key());
      byte[] blob = cat(c.getIV(), c.doFinal(token));
      ctx.getSharedPreferences("pair", 0)
          .edit()
          .putString(AppState.tokenKey(deviceAddr, peer.fingerprint), Base64.encodeToString(blob, Base64.NO_WRAP))
          .apply();
    } catch (Exception e) {
      ui.log("凭据未保存；仅本次有效");
    }
  }

  static void clearLocal(Context context, String address, PeerIdentity peer) {
    context.getSharedPreferences("pair", 0).edit().remove(AppState.tokenKey(address, peer.fingerprint)).apply();
  }

  void ping() {
    worker.execute(
        () -> {
          if (!paired || !channel) {
            ui.log("先完成认证");
            return;
          }
          if (awaiting != 0) return;
          try {
            heartbeat = false;
            awaiting = ++msgId;
            pongDeadline = System.currentTimeMillis() + 8000;
            sendMessage("ping", awaiting);
            ui.state("已发 Ping #" + awaiting + "，等待 Pong");
          } catch (Exception e) {
            ui.log("发送失败 " + e.getMessage());
            awaiting = 0;
            ui.onSetupFailed("无法发送连通性测试");
          }
        });
  }

  void sendApplication(JSONObject message, java.util.function.Consumer<Exception> done) {
    worker.execute(() -> {
      try {
        if (!paired || !channel) throw new IllegalStateException("未认证或未连接");
        sendJson(message);
        done.accept(null);
      } catch (Exception e) { done.accept(e); }
    });
  }

  private void sendJson(JSONObject j) throws Exception {
    byte[] data = text(j.toString());
    if (data.length > 1000) throw new IOException2("JSON 超过 1000B");
    sequence = sequence % 32766 + 1;
    sendFrames(0x34, 1, p2p(2, sequence, PeerIdentity.PHONE, peer.app, PeerIdentity.PHONE_FP, peer.fingerprint, data, 0), true, true);
    sent++;
  }

  private void sendMessage(String type, long id) throws Exception {
    sendJson(new JSONObject().put("t", type).put("id", id).put("from", "Android"));
    ui.log("TX " + sent + " " + type + " #" + id);
  }

  private void drain() {
    if (closed || !paired || !channel || authInProgress) return;
    try {
      Packet p;
      while ((p = rx.poll()) != null) {
        TLV t = p.tlv();
        if (t.num(0x7c, 0) != 1) continue;
        t = Protocol.decrypt(t, session, usesGcm);
        handle(p, t);
      }
      checkLink();
      if (awaiting != 0 && System.currentTimeMillis() > pongDeadline) {
        awaiting = 0;
        ui.onSetupFailed("手表应用未回应，请打开腕上连接页后重试");
      }
    } catch (Exception e) {
      ui.log("收包处理异常 " + e.getMessage());
    }
  }

  private void handle(Packet p, TLV t) throws Exception {
    if (p.s == 1 && p.c == 0x10) { // A read-only phone-info query, never account setup.
      if (t.fields.size() == 1 && t.num(0x7f, -1) == OK) return;
      TLV reply = new TLV();
      for (int tag : t.fields.keySet()) {
        switch (tag) {
          case 0:
          case 15:
            break;
          case 2:
          case 4:
          case 0x15:
            reply.e(tag);
            break;
          case 8:
            reply.put(tag, text(Build.VERSION.RELEASE));
            break;
          case 0x11:
            reply.put(tag, be(1600103320, 4));
            break;
          default:
            reply.put(tag, b(0));
        }
      }
      sendFrames(1, 0x10, reply, true, false);
      return;
    }
    if (p.s != 0x34 || p.c != 1) return;
    int kind = t.num(1, -1), seq = t.num(2, 0);
    String src = str(t.val(3)), dst = str(t.val(4));
    if (!peer.app.equals(src) || !PeerIdentity.PHONE.equals(dst)) {
      ui.log("忽略非本测试应用 P2P");
      return;
    }
    if (kind != 1 && kind != 2) return;
    sendFrames(0x34, 1, p2p(3, seq, PeerIdentity.PHONE, peer.app, null, null, null, kind == 1 ? 0xCD : 0xCF), true, false);
    if (kind == 2 && t.val(7) != null && t.val(7).length <= 1000) {
      JSONObject j = new JSONObject(str(t.val(7)));
      String type = j.optString("t");
      long id = j.optLong("id", 0);
      if (id <= 0 || id > 9007199254740991L) return;
      received++;
      if (!type.equals("ping") && !type.equals("pong")) ui.onMessage(j);
      ui.log("RX " + received + " " + type + " #" + id);
      if (type.equals("ping")) {
        sendMessage("pong", id);
        ui.state("收到手表 Ping 并已回复 Pong");
      } else if (type.equals("pong") && awaiting == id) {
        awaiting = 0;
        nextHeartbeat = SystemClock.elapsedRealtime() + 15000;
        if (!heartbeat) {
          ui.state("双向通信成功 ✓ Pong #" + id);
          ui.onPong();
        } else ui.onHeartbeat();
        heartbeat = false;
      }
    }
  }

  void disconnect() {
    boolean notify = channel || connecting;
    nextHeartbeat = 0;
    generation++;
    connecting = false;
    linkReady = false;
    BluetoothSocket br = socket;
    socket = null;
    if (br != null)
      try {
        br.close();
      } catch (Exception ignored) {
      }
    channel = false;
    paired = false;
    session = null;
    awaiting = 0;
    rx.clear();
    parser.reset();
    if (notify) ui.onDisconnected();
  }

  void close() {
    closed = true;
    disconnect();
    worker.shutdownNow();
  }

  private static final class LocalCredentialException extends Exception {
    LocalCredentialException() { super("本地凭据读取失败"); }
  }

  static class IOException2 extends Exception {
    IOException2(String s) {
      super(s);
    }
  }
}
