package com.quantstrato.quantumlink;

import android.os.Handler;
import android.os.Looper;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/** Stop-and-wait transfer for an already authenticated application message channel. */
final class Transfer {
    interface Transport {
        void send(JSONObject frame, Consumer<Exception> completion);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Transport transport;
    private final Consumer<String> status;
    private final Runnable confirmed;
    private List<JSONObject> frames;
    private int position, attempt;
    private long generation;
    private final Runnable timeout = () -> {
        if (frames == null) return;
        if (attempt < 3) sendCurrent();
        else finish("等待手表回执超时");
    };

    Transfer(Transport transport, Consumer<String> status) {
        this(transport, status, () -> {});
    }

    Transfer(Transport transport, Consumer<String> status, Runnable confirmed) {
        this.transport = transport;
        this.status = status;
        this.confirmed = confirmed;
    }

    void start(JSONObject message) throws JSONException { start(message, Schema.LEGACY_BODY_BYTES); }

    void start(JSONObject message, int maxBodyBytes) throws JSONException {
        if (frames != null) throw new JSONException("请等待当前消息发送完成");
        frames = MessageParts.split(message, maxBodyBytes);
        position = 0;
        attempt = 0;
        sendCurrent();
    }

    void receive(JSONObject reply) {
        if (frames == null || !"ql_part_ack".equals(reply.optString("t"))) return;
        if (!sameNumber(reply.opt("id"), frames.get(position).optLong("id"))
                || !sameNumber(reply.opt("i"), position)) return;
        Object ok = reply.opt("ok");
        if (!(ok instanceof Boolean)) return;
        main.removeCallbacks(timeout);
        if (!Boolean.TRUE.equals(ok)) {
            finish("手表拒绝了这条消息");
        } else if (++position == frames.size()) {
            finish("手表已确认收到");
            confirmed.run();
        } else {
            attempt = 0;
            sendCurrent();
        }
    }

    boolean active() { return frames != null; }

    void cancel() {
        main.removeCallbacks(timeout);
        frames = null;
        generation++;
    }

    private static boolean sameNumber(Object value, long expected) {
        return value instanceof Number && ((Number) value).doubleValue() == expected;
    }

    private void sendCurrent() {
        attempt++;
        long token = ++generation;
        status.accept("发送第 " + (position + 1) + "/" + frames.size() + " 片");
        main.postDelayed(timeout, 3000);
        try {
            transport.send(frames.get(position), error -> main.post(() -> {
                if (error != null && token == generation && frames != null) status.accept("发送失败，等待重试");
            }));
        } catch (RuntimeException error) {
            status.accept("发送失败，等待重试");
        }
    }

    private void finish(String result) {
        cancel();
        status.accept(result);
    }
}
