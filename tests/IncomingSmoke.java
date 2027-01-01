package com.quantstrato.quantumlink;

import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

public final class IncomingSmoke {
    public static void main(String[] args) throws Exception {
        String code = "QL1:{\"v\":2,\"app\":\"com.example.memo\",\"appName\":\"Memo\","
                + "\"name\":\"分享\",\"direction\":\"send\",\"type\":\"memo.share\","
                + "\"fields\":[[\"body\",\"正文\",\"s\",120]]}";
        FormLibrary library = new FormLibrary("[]");
        Schema schema = library.importCode(code).schema;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("body", "测试😀");
        JSONObject body = schema.encode(123, data);
        final int[] saves = {0};
        Incoming receiver = new Incoming(library, schema.app, (app, form, message) -> {
            saves[0]++;
            return true;
        });
        for (JSONObject part : MessageParts.split(body)) {
            if (!receiver.receive(part, 1000).getBoolean("ok")) throw new AssertionError("ack");
            if (!receiver.receive(part, 1000).getBoolean("ok")) throw new AssertionError("duplicate");
        }
        if (saves[0] != 1) throw new AssertionError("duplicate commit");
        Incoming other = new Incoming(library, "com.example.other", (a, b, c) -> true);
        JSONObject last = null;
        for (JSONObject part : MessageParts.split(body)) last = other.receive(part, 1000);
        if (last.getBoolean("ok")) throw new AssertionError("wrong peer accepted");
        System.out.println("PASS: watch messages validate, commit once, and reject other peers");
    }
}
