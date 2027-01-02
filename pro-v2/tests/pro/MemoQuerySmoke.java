package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONArray;
import org.json.JSONObject;

public final class MemoQuerySmoke {
    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
    public static void main(String[] args) throws Exception {
        String descriptor = Files.readString(Path.of(args[0])).trim();
        Schema schema = Schema.parse(descriptor);
        check(MemoQuery.supports(schema), "memo schema");
        JSONArray replies = new JSONArray(Files.readString(Path.of(args[1])));
        MemoQuery catalog = new MemoQuery("");
        JSONObject last = null;
        for (int i = 0; i < replies.length(); i++) {
            JSONObject entry = replies.getJSONObject(i);
            JSONObject request = entry.getJSONObject("request");
            String selection = request.getString("memo_id");
            MemoQuery query = selection.isEmpty() ? catalog : new MemoQuery(selection);
            FormPull pull = new FormPull(schema, request.getLong("id"), query);
            check(pull.request().similar(request), "Android emits the watch request, including cursor");
            JSONArray parts = entry.getJSONArray("parts");
            for (int j = 0; j < parts.length(); j++) {
                JSONObject frame = parts.getJSONObject(j);
                check(frame.getString("s").getBytes(StandardCharsets.UTF_8).length <= 128, "part budget");
                check(pull.receive(frame, 1000+j).getBoolean("ok"), "watch frame reaches Android");
            }
            JSONObject data = pull.take();
            check(data != null, "complete payload");
            boolean more = query.accept(data);
            if (selection.isEmpty()) {
                check(more == (i < replies.length()-1), "next catalog page");
                last = data;
            } else {
                check(!more && query.result(data).startsWith("ID "+selection+"\n"), "same leading zeros");
                if (i == 0) check(data.getString("body").contains("𠮷"), "supplementary character");
                if (i == 1) check(data.getString("body").isEmpty(), "empty body");
            }
        }
        check(last != null && catalog.result(last).split("\n").length == 20, "all 20 titles");
        Schema old = Schema.parse("QL1:{\"v\":1,\"app\":\"com.example.old\",\"name\":\"Old\",\"type\":\"old.info\",\"fields\":[[\"body\",\"Body\",\"s\",20]]}");
        check(!new FormPull(old, 10).request().has("memo_id"), "legacy requests unchanged");
        System.out.println("PASS Android parsed actual watch frames, assembled all pages and retained generic request shape.");
    }
}
