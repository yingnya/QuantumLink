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
    static final int MAX_FIELDS = 15;
    static final int MAX_FIELD_UNITS = 2048;
    static final int LEGACY_BODY_BYTES = 900;
    static final int MAX_BODY_BYTES = 2048;
    static final String MEDICAL_CARD = "medical.card";
    final String app;
    final String name;
    final String appName;
    final boolean hasAppName;
    final String direction;
    final boolean acceptsFiles;
    final int maxBodyBytes;
    final String type;
    final List<Field> fields;

    static final class Field {
        final String key, label, kind;
        final int limit;
        final List<String> choices;

        Field(String key, String label, String kind, int limit, List<String> choices) {
            this.key = key;
            this.label = label;
            this.kind = kind;
            this.limit = limit;
            this.choices = Collections.unmodifiableList(choices);
        }
    }

    private Schema(String app, String name, String appName, String direction, String type, List<Field> fields, boolean acceptsFiles, int maxBodyBytes, boolean hasAppName) {
        this.app = app;
        this.name = name;
        this.appName = appName;
        this.hasAppName = hasAppName;
        this.direction = direction;
        this.acceptsFiles = acceptsFiles;
        this.maxBodyBytes = maxBodyBytes;
        this.type = type;
        this.fields = Collections.unmodifiableList(fields);
    }

    static Schema parse(String code) throws JSONException {
        if (code == null || !code.startsWith(PREFIX) || bytes(code) > 1024) {
            throw new JSONException("需要 1 KB 以内的 QL1 二维码");
        }
        JSONObject json = new JSONObject(code.substring(PREFIX.length()));
        int version = integer(json.get("v"), 1, 3);
        int expected = version == 1 ? 5 : version == 2 ? 7 : 8;
        boolean extended = json.has("maxBytes");
        if (json.length() != expected + (extended ? 1 : 0)) {
            throw new JSONException("二维码版本或字段不受支持");
        }
        int maxBodyBytes = extended ? integer(json.get("maxBytes"), 128, MAX_BODY_BYTES) : LEGACY_BODY_BYTES;
        String app = string(json.get("app"), 100);
        String name = string(json.get("name"), 30);
        String type = string(json.get("type"), 40);
        String appName = version == 1 ? name : string(json.get("appName"), 30);
        String direction = version == 1 ? "receive" : string(json.get("direction"), 7);
        boolean acceptsFiles = false;
        if (version == 3) {
            JSONArray features = json.getJSONArray("features");
            if (features.length() != 1 || !"file".equals(features.getString(0)))
                throw new JSONException("文件能力声明无效");
            acceptsFiles = true;
        }
        if (acceptsFiles && !direction.equals("receive")) {
            throw new JSONException("文件能力需要手表接收方向");
        }
        if (!direction.equals("receive") && !direction.equals("send")) {
            throw new JSONException("协议方向无效");
        }
        if (!app.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
                || !type.matches("[a-z][a-z0-9]*(\\.[a-z][a-z0-9_]*)+")) {
            throw new JSONException("手表包名或消息类型无效");
        }
        JSONArray rows = json.getJSONArray("fields");
        if (rows.length() < 1 || rows.length() > MAX_FIELDS) throw new JSONException("需要 1–15 个字段");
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
            List<String> choices = new ArrayList<>();
            switch (kind) {
                case "s": limit = integer(row.get(3), 1, MAX_FIELD_UNITS); break;
                case "i": limit = integer(row.get(3), 0, 1000000); break;
                case "b": limit = 0; break;
                case "e":
                    limit = 0;
                    JSONArray options = row.getJSONArray(3);
                    if (options.length() < 1 || options.length() > 12)
                        throw new JSONException("单选字段需要 1–12 个选项");
                    Set<String> unique = new HashSet<>();
                    for (int option = 0; option < options.length(); option++) {
                        String item = string(options.get(option), 24);
                        if (!unique.add(item)) throw new JSONException("单选选项重复");
                        choices.add(item);
                    }
                    break;
                default: throw new JSONException("字段类型不受支持");
            }
            if (row.length() != ("b".equals(kind) ? 3 : 4)) throw new JSONException("字段定义无效");
            fields.add(new Field(key, label, kind, limit, choices));
        }
        return new Schema(app, name, appName, direction, type, fields, acceptsFiles, maxBodyBytes, version != 1);
    }

    JSONObject encode(long id, Map<String, Object> values) throws JSONException {
        if (id < 1 || id > 9007199254740991L || values.size() != fields.size()) {
            throw new JSONException("消息编号或字段数量无效");
        }
        JSONObject data = fieldsObject(values);
        JSONObject result = new JSONObject().put("t", type).put("id", id).put("data", data);
        if (bytes(result.toString()) > maxBodyBytes) throw new JSONException("整份消息超过对端声明的 " + maxBodyBytes + " UTF-8 字节上限");
        return result;
    }

    JSONObject fieldsObject(Map<String, Object> values) throws JSONException {
        JSONObject data = new JSONObject();
        for (Field field : fields) {
            Object value = values.get(field.key);
            try {
                switch (field.kind) {
                    case "s":
                        if (MEDICAL_CARD.equals(type)) value = medicalString(field, value);
                        else if (MemoQuery.supports(this) && "body".equals(field.key)) {
                            if (!(value instanceof String) || ((String) value).length() > field.limit)
                                throw new JSONException("正文长度无效");
                        } else if (MemoQuery.supports(this) && "title".equals(field.key)) {
                            String title = string(value, field.limit);
                            if (title.codePointCount(0, title.length()) > 30 ||
                                    title.indexOf('\n') >= 0 || title.indexOf('\r') >= 0)
                                throw new JSONException("标题需要 1–30 个字");
                        } else value = string(value, field.limit);
                        break;
                    case "i": value = integer(value, 0, field.limit); break;
                    case "e":
                        if (!(value instanceof String) || !field.choices.contains(value))
                            throw new JSONException("请选择有效选项");
                        break;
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
        return data;
    }

    // Every field key is still mandatory; only this record type permits an explicit blank value.
    private static String medicalString(Field field, Object value) throws JSONException {
        if (!(value instanceof String)) throw new JSONException("需要文字");
        String text = (String) value;
        if (text.length() > field.limit) throw new JSONException("不能超过 " + field.limit + " 个 UTF-16 字符单位");
        if (text.trim().isEmpty()) return "";
        if ("sex".equals(field.key) && !("男".equals(text) || "女".equals(text)))
            throw new JSONException("请填写男或女，或留空");
        if ("blood".equals(field.key) && !java.util.Arrays.asList(
                "A+","A-","B+","B-","AB+","AB-","O+","O-","不详").contains(text))
            throw new JSONException("请填写有效血型、不详或留空");
        return text;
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
