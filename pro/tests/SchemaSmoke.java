package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

public final class SchemaSmoke {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        QrParts scanner = new QrParts();
        int separator = java.util.Arrays.asList(args).indexOf("--");
        Schema memo = null;
        for (int i = separator - 1; i >= 0; i--) {
            String value = scanner.add(read(args[i]));
            if (value != null) memo = Schema.parse(value);
        }
        check(memo != null && memo.type.equals("memo.create") && memo.direction.equals("receive"));
        Schema todo = null;
        for (int i = separator + 1; i < args.length; i++) {
            String value = scanner.add(read(args[i]));
            if (value != null) todo = Schema.parse(value);
        }
        check(todo != null && todo.type.equals("todo.create"));
        String code = "QL1:{\"v\":1,\"app\":\"com.example.weather\",\"name\":\"天气\","
                + "\"type\":\"weather.update\",\"fields\":[[\"city\",\"城市\",\"s\",50]]}";
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
        StringBuilder group = new StringBuilder();
        for (int i = 0; i < 8; i++) group.append(String.format(Locale.ROOT, "%02x", digest[i] & 255));
        String result = null;
        for (int i = 4; i >= 0; i--) {
            int start = i * code.length() / 5;
            int end = (i + 1) * code.length() / 5;
            result = scanner.add("QLP1:" + group + ":" + (i + 1) + ":5:" + code.substring(start, end));
        }
        check(Schema.parse(result).type.equals("weather.update"));
        try {
            scanner.add("QLP1:" + group + ":1:6:invalid");
            throw new AssertionError("Six tiles accepted");
        } catch (JSONException expected) {
            check(!scanner.pending());
        }
        String fileCode = "QL1:{\"v\":3,\"app\":\"com.example.files\","
                + "\"appName\":\"Files\",\"name\":\"文件\",\"direction\":\"receive\","
                + "\"type\":\"file.note\",\"fields\":[[\"note\",\"说明\",\"s\",20]],"
                + "\"features\":[\"file\"]}";
        check(Schema.parse(fileCode).acceptsFiles);
        try {
            Schema.parse(fileCode.replace("\"receive\"", "\"send\""));
            throw new AssertionError("File send capability accepted");
        } catch (JSONException expected) { }
        String choiceCode = "QL1:{\"v\":2,\"app\":\"com.example.weather\","
                + "\"appName\":\"天气\",\"name\":\"状态\",\"direction\":\"receive\","
                + "\"type\":\"weather.choice\",\"fields\":[[\"state\",\"状态\",\"e\",[\"晴\",\"雨\"]]]}";
        Schema choice = Schema.parse(choiceCode);
        Map<String, Object> choiceValues = new LinkedHashMap<>();
        choiceValues.put("state", "晴");
        check(choice.encode(999, choiceValues).getJSONObject("data").getString("state").equals("晴"));
        choiceValues.put("state", "雪");
        try {
            choice.encode(999, choiceValues);
            throw new AssertionError("Invalid choice accepted");
        } catch (JSONException expected) { }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("title", "联调");
        values.put("body", repeat("今天参加同步测试😀", 8));
        JSONObject message = memo.encode(123, values);
        for (JSONObject part : MessageParts.split(message)) System.out.println(part);
        FormLibrary library = new FormLibrary("[]");
        for (int i = 0; i < FormLibrary.LIMIT; i++) {
            library.importCode(code.replace("weather.update", "weather.form" + i));
        }
        FormLibrary.Entry old = library.get(0);
        check(library.importCode(old.code) == old);
        check(library.importCode(old.code.replace("天气", "气象")).schema.name.equals("气象"));
        try {
            library.importCode(code);
            throw new AssertionError("Over-limit form accepted");
        } catch (JSONException expected) {
            check(library.size() == FormLibrary.LIMIT);
        }
        FormLibrary restored = new FormLibrary(library.save());
        check(restored.size() == FormLibrary.LIMIT && restored.get(0).schema.name.equals("气象"));
        restored.remove(restored.get(0));
        check(restored.importCode(code).schema.type.equals("weather.update"));
    }

    private static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8).trim();
    }

    private static String repeat(String text, int count) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < count; i++) result.append(text);
        return result.toString();
    }
}
