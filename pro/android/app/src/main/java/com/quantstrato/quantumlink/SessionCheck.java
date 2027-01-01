package com.quantstrato.quantumlink;

import java.security.SecureRandom;
import org.json.JSONException;
import org.json.JSONObject;

/** Checks app reachability inside a channel the host has already authenticated. */
final class SessionCheck {
    private static final SecureRandom RANDOM = new SecureRandom();
    final long id = (RANDOM.nextLong() & ((1L << 53) - 2)) + 1;
    private final String peer;

    SessionCheck(String peer) {
        if (peer == null || peer.trim().isEmpty()) throw new IllegalArgumentException("缺少对端包名");
        this.peer = peer;
    }

    JSONObject request() throws JSONException {
        return new JSONObject().put("t", "ql_hello").put("id", id).put("v", 1);
    }

    boolean accepts(JSONObject reply) {
        return reply != null && "ql_hello_ack".equals(reply.opt("t"))
                && matches(reply.opt("id"), id) && matches(reply.opt("v"), 1)
                && peer.equals(reply.opt("app"));
    }

    private static boolean matches(Object value, long expected) {
        return value instanceof Number && ((Number) value).doubleValue() == expected;
    }
}
