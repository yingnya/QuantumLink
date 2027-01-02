package com.quantstrato.quantumlink;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Sends one stream in bounded packets; success requires the receiver's commit receipt. */
final class FileTransfer {
    interface Sender { void send(JSONObject frame, Consumer<Exception> completion); }
    interface Opener { InputStream open() throws Exception; }
    interface Listener { void status(String message, boolean active); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    private final Sender sender;
    private final Listener listener;
    private final Runnable confirmed;
    private final Opener opener;
    private final long id, declaredSize;
    private final String name;
    private final double speed;
    private volatile boolean active;
    private InputStream stream;
    private JSONObject pending;
    private String expected;
    private long generation, total, hash, index;
    private int attempts;

    FileTransfer(Sender sender, Opener opener, Listener listener, long id,
                 String name, long declaredSize, double speed) {
        this(sender, opener, listener, id, name, declaredSize, speed, () -> {});
    }

    FileTransfer(Sender sender, Opener opener, Listener listener, long id,
                 String name, long declaredSize, double speed, Runnable confirmed) {
        this.sender = sender;
        this.opener = opener;
        this.confirmed = confirmed;
        this.listener = listener;
        this.id = id;
        this.name = name;
        this.declaredSize = declaredSize;
        this.speed = speed;
    }

    void start() {
        if (active) return;
        active = true;
        disk.execute(() -> {
            try {
                InputStream opened = opener.open();
                if (opened == null) throw new IllegalStateException("无法读取所选文件");
                stream = opened;
                main.post(() -> {
                    if (!active) { closeStream(); return; }
                    try {
                        sendFrame(new JSONObject().put("t", "qlf_start").put("id", id)
                                .put("name", name), "qlf_ready");
                    } catch (Exception e) { finish("无法开始文件传输"); }
                });
            } catch (Exception error) { main.post(() -> finish("无法读取所选文件")); }
        });
    }

    boolean active() { return active; }

    void receive(JSONObject message) {
        if (!active || pending == null || !expected.equals(message.optString("t"))
                || message.optLong("id", -1) != id || !(message.opt("ok") instanceof Boolean)) return;
        if ("qlf_ack".equals(expected) && message.optLong("i", -1) != index) return;
        main.removeCallbacksAndMessages(this);
        generation++;
        if (!message.optBoolean("ok")) { finish("手表拒绝或保存文件失败"); return; }
        String type = expected;
        pending = null;
        if ("qlf_done".equals(type)) { finish("文件已在手表保存"); confirmed.run(); return; }
        if ("qlf_ack".equals(type)) index++;
        readNext();
    }

    void cancel() {
        if (active) finish("文件传输已取消");
        else closeStream();
        disk.shutdown();
    }

    private void readNext() {
        disk.execute(() -> {
            try {
                byte[] buffer = new byte[192];
                int length = stream.read(buffer);
                main.post(() -> {
                    if (!active) return;
                    try {
                        if (length < 0) {
                            if (declaredSize >= 0 && declaredSize != total) {
                                finish("文件大小发生变化，传输未完成"); return;
                            }
                            sendFrame(new JSONObject().put("t", "qlf_end").put("id", id)
                                    .put("bytes", total).put("hash", hash), "qlf_done");
                            return;
                        }
                        if (length == 0) { readNext(); return; }
                        byte[] bytes = java.util.Arrays.copyOf(buffer, length);
                        for (byte value : bytes) hash = (hash * 31 + (value & 255)) & 0xffffffffL;
                        total += length;
                        JSONObject frame = new JSONObject().put("t", "qlf_data").put("id", id)
                                .put("i", index).put("s", Base64.encodeToString(bytes, Base64.NO_WRAP));
                        sendFrame(frame, "qlf_ack");
                    } catch (Exception e) { finish("文件分片失败"); }
                });
            } catch (Exception error) { main.post(() -> finish("读取文件失败")); }
        });
    }

    private void sendFrame(JSONObject frame, String reply) {
        pending = frame;
        expected = reply;
        attempts = 0;
        transmit();
    }

    private void transmit() {
        if (!active || pending == null) return;
        attempts++;
        long token = ++generation;
        String detail = "已发送 " + total + " B";
        if (declaredSize >= 0) detail += " / " + declaredSize + " B";
        if (declaredSize < 0 && total > 400L * 1024) {
            detail += " · 建议文件不超过 400 KiB";
        }
        if (speed > 0 && declaredSize > total) {
            long seconds = (long) Math.ceil((declaredSize - total) / (speed * 0.75));
            detail += " · 按测速估算约剩 " + seconds + " 秒";
        }
        listener.status(detail, true);
        main.postAtTime(() -> {
            if (!active || generation != token) return;
            if (attempts < 3) transmit();
            else finish("文件传输未确认，请重新连接后重试");
        }, this, SystemClock.uptimeMillis() + 10000);
        sender.send(pending, error -> { });
    }

    private void finish(String message) {
        if (!active) return;
        active = false;
        generation++;
        main.removeCallbacksAndMessages(this);
        pending = null;
        closeStream();
        listener.status(message, false);
        disk.shutdown();
    }

    private void closeStream() {
        InputStream input = stream;
        stream = null;
        if (input != null) try { input.close(); } catch (Exception ignored) { }
    }
}
