package com.quantstrato.quantumlink;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

public final class SpeedCheckSmoke {
    public static void main(String[] args) {
        SpeedCheck[] speed = new SpeedCheck[1];
        AtomicInteger packets = new AtomicInteger();
        AtomicReference<Double> rate = new AtomicReference<>();
        speed[0] = new SpeedCheck((frame, completion) -> {
            try {
                int index = frame.getInt("i");
                if (frame.getString("s").length() != 256) throw new AssertionError("payload");
                packets.incrementAndGet();
                speed[0].receive(new JSONObject().put("t", "qls_ack")
                        .put("id", frame.getLong("id") + 1).put("i", index).put("ok", true));
                speed[0].receive(new JSONObject().put("t", "qls_ack")
                        .put("id", frame.getLong("id")).put("i", index).put("ok", true));
                completion.accept(null);
            } catch (Exception e) { throw new RuntimeException(e); }
        }, (value, message) -> rate.set(value));
        speed[0].start(123);
        if (packets.get() != 20 || rate.get() == null || rate.get() <= 0 || speed[0].active())
            throw new AssertionError("speed measurement failed");
        System.out.println("PASS: Android speed test counts 20 matched acknowledgements");
    }
}
