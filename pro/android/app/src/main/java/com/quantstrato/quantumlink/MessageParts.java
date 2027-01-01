package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

final class MessageParts {
    // A 128-byte UTF-8 chunk may leave 0–3 bytes unused at a character boundary.
    // ceil(cap / 125) bounds the number of chunks without splitting a code point.
    static int maxParts(int bodyCap) { return (bodyCap + 124) / 125; }
    static List<JSONObject> split(JSONObject message) throws JSONException {
        return split(message, Schema.LEGACY_BODY_BYTES);
    }

    static List<JSONObject> split(JSONObject message, int maxBody) throws JSONException {
        long id = message.getLong("id");
        String body = message.toString();
        if (maxBody < 128 || maxBody > Schema.MAX_BODY_BYTES) throw new JSONException("对端消息上限无效");
        int maxParts = maxParts(maxBody);
        if (bytes(body) > maxBody) throw new JSONException("消息超过 " + maxBody + " UTF-8 字节");
        List<String> chunks = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        int size = 0;
        for (int i = 0; i < body.length();) {
            int cp = body.codePointAt(i);
            String character = new String(Character.toChars(cp));
            int width = bytes(character);
            if (size + width > 128) {
                chunks.add(part.toString());
                part.setLength(0);
                size = 0;
            }
            part.append(character);
            size += width;
            i += Character.charCount(cp);
        }
        if (part.length() > 0) chunks.add(part.toString());
        if (chunks.size() > maxParts) throw new JSONException("消息需要超过 " + maxParts + " 片");
        List<JSONObject> frames = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            JSONObject frame = new JSONObject().put("t", "ql_part").put("id", id)
                    .put("i", i).put("n", chunks.size()).put("s", chunks.get(i));
            if (bytes(frame.toString()) > 900) throw new JSONException("消息帧超过上限");
            frames.add(frame);
        }
        return frames;
    }

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }
}
