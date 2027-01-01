package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class Schema {
    static final String PREFIX = "QL1:";
    final String app;
    final String name;
    final String appName;
    final String direction;
    final String type;
    final List<Field> fields;

    static final class Field {
        final String key, label, kind;
        final int limit;

        Field(String key, String label, String kind, int limit) {
            this.key = key;
            this.label = label;
            this.kind = kind;
            this.limit = limit;
        }
    }

    private Schema(String app, String name, String appName, String direction, String type, List<Field> fields) {
        this.app = app;
        this.name = name;
        this.appName = appName;
        this.direction = direction;
        this.type = type;
        this.fields = Collections.unmodifiableList(fields);
    }

    static Schema parse(String code) throws JSONException {
        if (code == null || !code.startsWith(PREFIX) || bytes(code) > 1024) {
            throw new JSONException("需要 1 KB 以内的 QL1 二维码");
        }
        JSONObject json = new JSONObject(code.substring(PREFIX.length()));
        int version = integer(json.get("v"), 1, 2);
        if (json.length() != (version == 1 ? 5 : 7)) {
            throw new JSONException("二维码版本或字段不受支持");
        }
        String app = string(json.get("app"), 100);
        String name = string(json.get("name"), 30);
        String type = string(json.get("type"), 40);
        String appName = version == 1 ? name : string(json.get("appName"), 30);
        String direction = version == 1 ? "receive" : string(json.get("direction"), 7);
        if (!direction.equals("receive") && !direction.equals("send")) {
            throw new JSONException("协议方向无效");
        }
        if (!app.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
                || !type.matches("[a-z][a-z0-9]*(\\.[a-z][a-z0-9_]*)+")) {
            throw new JSONException("手表包名或消息类型无效");
        }
        JSONArray rows = json.getJSONArray("fields");
        if (rows.length() < 1 || rows.length() > 8) throw new JSONException("需要 1–8 个字段");
        Set<String> keys = new HashSet<>();
        List<Field> fields = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONArray row = rows.getJSONArray(i);
            String key = string(row.get(0), 24);
            String label = string(row.get(1), 24);
            String kind = string(row.get(2), 1);
            if (!key.matches("[a-z][a-z0-9_]*") || !keys.add(key)) {
                throw new JSONException("字段名无效或重复");
            }
            int limit;
            switch (kind) {
                case "s": limit = integer(row.get(3), 1, 120); break;
                case "i": limit = integer(row.get(3), 0, 1000000); break;
                case "b": limit = 0; break;
                default: throw new JSONException("字段类型不受支持");
            }
            if (row.length() != ("b".equals(kind) ? 3 : 4)) throw new JSONException("字段定义无效");
            fields.add(new Field(key, label, kind, limit));
        }
        return new Schema(app, name, appName, direction, type, fields);
    }

    JSONObject encode(long id, Map<String, Object> values) throws JSONException {
        if (id < 1 || id > 9007199254740991L || values.size() != fields.size()) {
            throw new JSONException("消息编号或字段数量无效");
        }
        JSONObject data = new JSONObject();
        for (Field field : fields) {
            Object value = values.get(field.key);
            try {
                switch (field.kind) {
                    case "s": value = string(value, field.limit); break;
                    case "i": value = integer(value, 0, field.limit); break;
                    case "b":
                        if (!(value instanceof Boolean)) throw new JSONException("需要布尔值");
                        break;
                    default: throw new JSONException("字段类型不受支持");
                }
            } catch (JSONException e) {
                throw new JSONException(field.label + "：" + e.getMessage());
            }
            data.put(field.key, value);
        }
        JSONObject result = new JSONObject().put("t", type).put("id", id).put("data", data);
        if (bytes(result.toString()) > 900) throw new JSONException("消息超过 900 UTF-8 字节");
        return result;
    }

    private static int integer(Object value, int min, int max) throws JSONException {
        if (!(value instanceof Number)) throw new JSONException("需要整数");
        double n = ((Number) value).doubleValue();
        if (n != Math.floor(n) || n < min || n > max) {
            throw new JSONException("整数范围为 " + min + "–" + max);
        }
        return (int) n;
    }

    private static String string(Object value, int limit) throws JSONException {
        if (!(value instanceof String)) throw new JSONException("需要文字");
        String text = (String) value;
        if (text.trim().isEmpty() || text.length() > limit) {
            throw new JSONException("需要 1–" + limit + " 个 UTF-16 字符单位");
        }
        return text;
    }

    private static int bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length;
    }
}
