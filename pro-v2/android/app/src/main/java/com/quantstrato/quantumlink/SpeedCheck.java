package com.quantstrato.quantumlink;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.function.Consumer;
import org.json.JSONObject;

/** A bounded stop-and-wait measurement of application payload goodput. */
final class SpeedCheck {
    interface Sender { void send(JSONObject frame, Consumer<Exception> completion); }
    interface Result { void completed(double bytesPerSecond, String message); }

    private static final int COUNT = 20;
    private static final String PAYLOAD = repeat("Q", 256);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Sender sender;
    private final Result result;
    private long id, started, generation;
    private int index, attempts;
    private boolean active;

    SpeedCheck(Sender sender, Result result) {
        this.sender = sender;
        this.result = result;
    }

    void start(long messageId) {
        if (active) return;
        id = messageId;
        index = 0;
        attempts = 0;
        active = true;
        started = SystemClock.elapsedRealtime();
        sendCurrent();
    }

    boolean active() { return active; }

    void receive(JSONObject message) {
        if (!active || !"qls_ack".equals(message.optString("t"))
                || message.optLong("id", -1) != id || message.optInt("i", -1) != index
                || !(message.opt("ok") instanceof Boolean)) return;
        main.removeCallbacksAndMessages(this);
        generation++;
        if (!message.optBoolean("ok")) {
            finish(0, "手表未接受测速");
        } else if (++index == COUNT) {
            long elapsed = Math.max(1, SystemClock.elapsedRealtime() - started);
            double rate = COUNT * PAYLOAD.length() * 1000.0 / elapsed;
            finish(rate, String.format(java.util.Locale.getDefault(), "测速完成 · %.2f KiB/s", rate / 1024));
        } else {
            attempts = 0;
            sendCurrent();
        }
    }

    void cancel() {
        active = false;
        generation++;
        main.removeCallbacksAndMessages(this);
    }

    private void sendCurrent() {
        if (!active) return;
        try {
            JSONObject frame = new JSONObject().put("t", "qls_data")
                    .put("id", id).put("i", index).put("s", PAYLOAD);
            long token = ++generation;
            attempts++;
            main.postAtTime(() -> {
                if (!active || generation != token) return;
                if (attempts < 3) sendCurrent();
                else finish(0, "测速未完成，手表没有响应");
            }, this, SystemClock.uptimeMillis() + 3000);
            sender.send(frame, error -> {
                // A transient send error follows the same bounded retry path.
            });
        } catch (Exception error) {
            finish(0, "测速失败");
        }
    }

    private void finish(double rate, String message) {
        cancel();
        result.completed(rate, message);
    }

    private static String repeat(String value, int count) {
        StringBuilder result = new StringBuilder(count);
        for (int i = 0; i < count; i++) result.append(value);
        return result.toString();
    }
}
