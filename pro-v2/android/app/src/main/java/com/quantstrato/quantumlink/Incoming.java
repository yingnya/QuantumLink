package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

/** Reassembles one watch message and returns an application-level receipt. */
final class Incoming {
    interface Commit {
        boolean save(String peer, Schema schema, JSONObject message);
    }

    private final FormLibrary library;
    private final String peer;
    private final Commit commit;
    private final Schema requested;
    private final long requestId;
    private long id;
    private int count;
    private String[] pieces;
    private int received;
    private long lastTime;
    private boolean complete;
    private boolean accepted;

    Incoming(FormLibrary library, String peer, Commit commit) {
        this(library,peer,commit,null,0);
    }

    Incoming(FormLibrary library,String peer,Commit commit,Schema requested,long requestId) {
        this.library=library;
        this.peer=peer;
        this.commit=commit;
        this.requested=requested;
        this.requestId=requestId;
    }

    JSONObject receive(JSONObject frame, long time) {
        if (!"ql_part".equals(frame.optString("t"))) return null;
        Object idValue = frame.opt("id"), iValue = frame.opt("i"), nValue = frame.opt("n");
        if (!number(idValue, 1, 9007199254740991L)
                || !number(nValue, 1, MessageParts.maxParts(Schema.MAX_BODY_BYTES)) || !number(iValue, 0, MessageParts.maxParts(Schema.MAX_BODY_BYTES)-1)
                || !(frame.opt("s") instanceof String)) return null;
        long nextId = ((Number) idValue).longValue();
        if(requested!=null && requestId!=nextId)return null;
        int index = ((Number) iValue).intValue();
        int nextCount = ((Number) nValue).intValue();
        if(requested!=null && nextCount>MessageParts.maxParts(requested.maxBodyBytes))return null;
        String text = frame.optString("s");
        if (index >= nextCount || text.isEmpty() || bytes(text) > 128) return null;
        try {
            JSONObject ack = new JSONObject().put("t", "ql_part_ack")
                    .put("id", nextId).put("i", index).put("ok", false);
            if (pieces != null && time - lastTime > 15000) pieces = null;
            if (index == 0 && (pieces == null || nextId != id)) {
                id = nextId;
                count = nextCount;
                pieces = new String[count];
                received = 0;
                complete = false;
                accepted = false;
            }
            if (pieces == null || id != nextId || count != nextCount) return ack;
            if (index < received) {
                return ack.put("ok", pieces[index].equals(text)
                        && (index != count - 1 || accepted));
            }
            if (index != received || complete) return ack;
            pieces[index] = text;
            received++;
            lastTime = time;
            if (received == count) {
                complete = true;
                StringBuilder body = new StringBuilder();
                for (String part : pieces) body.append(part);
                if (bytes(body.toString()) <= Schema.MAX_BODY_BYTES) accepted = validateAndCommit(body.toString());
                return ack.put("ok", accepted);
            }
            return ack.put("ok", true);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean validateAndCommit(String body) {
        try {
            JSONObject message = new JSONObject(body);
            if (!number(message.opt("id"), 1, 9007199254740991L)
                    || message.getLong("id") != id || message.length() != 3) return false;
            JSONObject data = message.getJSONObject("data");
            for (int i = 0; i < (requested==null ? library.size() : 1); i++) {
                Schema schema = requested==null ? library.get(i).schema : requested;
                if (!schema.app.equals(peer) || (requested==null && !schema.direction.equals("send"))
                        || !schema.type.equals(message.optString("t"))
                        || data.length() != schema.fields.size()
                        || bytes(body) > schema.maxBodyBytes
                        || count > MessageParts.maxParts(schema.maxBodyBytes)) continue;
                Map<String, Object> values = new LinkedHashMap<>();
                for (Schema.Field field : schema.fields) values.put(field.key, data.get(field.key));
                if (MemoQuery.supports(schema)) schema.fieldsObject(values);
                else schema.encode(id, values);
                return commit.save(peer, schema, message);
            }
        } catch (Exception ignored) { }
        return false;
    }

    private static boolean number(Object value, long min, long max) {
        if (!(value instanceof Number)) return false;
        double n = ((Number) value).doubleValue();
        return Double.isFinite(n) && n == Math.floor(n) && n >= min && n <= max;
    }

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }
}
