package com.quantstrato.quantumlink;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Data model and two-replica version-vector rules shared by all record collections. */
final class DlcRecords {
    static final int LIMIT = 96, MAX_RECORD = 3200;
    final List<Field> fields = new ArrayList<>();
    final String titleField;
    static final class Field {
        final String key, label, type;
        final int limit;
        Field(JSONObject row) throws JSONException {
            key = row.getString("key"); label = row.getString("label");
            type = row.optString("type", "text"); limit = row.optInt("maxBytes", 100);
            if (!key.matches("[a-z][a-z0-9_]{0,23}") || label.isEmpty() || label.length() > 48
                    || !Arrays.asList("text","boolean","integer").contains(type)
                    || limit < 1 || limit > 2400) throw new JSONException("数据字段声明无效");
        }
    }
    DlcRecords(JSONObject model) throws JSONException {
        JSONArray rows = model.getJSONArray("fields");
        if (rows.length() < 1 || rows.length() > 12) throw new JSONException("数据字段数量无效");
        Set<String> keys = new HashSet<>();
        for (int i=0; i<rows.length(); i++) {
            Field field = new Field(rows.getJSONObject(i));
            if (!keys.add(field.key)) throw new JSONException("重复数据字段");
            fields.add(field);
        }
        titleField = model.getString("titleField");
        if (!keys.contains(titleField)) throw new JSONException("标题字段不存在");
    }
    void validate(JSONObject row) throws JSONException {
        if (row.length() != 5 || !row.getString("id").matches("[0-9a-f]{32}")
                || !(row.opt("deleted") instanceof Boolean)) throw new JSONException("记录标识无效");
        clock(row,"phone"); clock(row,"watch");
        JSONObject data = row.getJSONObject("data");
        if (row.getBoolean("deleted")) {
            if (data.length() != 0) throw new JSONException("删除记录须为空");
        } else {
            if (data.length() != fields.size()) throw new JSONException("记录字段数量不符");
            for (Field f : fields) {
                Object value = data.get(f.key);
                if ("text".equals(f.type) && (!(value instanceof String)
                        || ((String)value).getBytes(StandardCharsets.UTF_8).length > f.limit)
                        || "boolean".equals(f.type) && !(value instanceof Boolean))
                    throw new JSONException(f.label + "超出长度或类型不符");
                if ("integer".equals(f.type)) clock(data,f.key);
            }
        }
        if (row.toString().getBytes(StandardCharsets.UTF_8).length > MAX_RECORD)
            throw new JSONException("记录超出 3200 UTF-8 字节");
    }
    private static int clock(JSONObject row, String key) throws JSONException {
        Object value = row.opt(key);
        if (!(value instanceof Number)) throw new JSONException("整数无效");
        double n = ((Number)value).doubleValue();
        if (n < 0 || n > Integer.MAX_VALUE || n != Math.floor(n)) throw new JSONException("整数超限");
        return (int)n;
    }
    JSONObject edit(JSONObject old, JSONObject other, JSONObject data, boolean deleted) throws JSONException {
        String id = old == null ? UUID.randomUUID().toString().replace("-", "") : old.getString("id");
        long phone = Math.max(old == null ? 0 : clock(old,"phone"),
                other == null ? 0 : clock(other,"phone")) + 1L;
        int watch = Math.max(old == null ? 0 : clock(old,"watch"), other == null ? 0 : clock(other,"watch"));
        JSONObject result = new JSONObject().put("id", id).put("phone", phone).put("watch", watch)
                .put("deleted", deleted).put("data", deleted ? new JSONObject() : data);
        validate(result);
        return result;
    }
    static int relation(JSONObject local, JSONObject remote) throws JSONException {
        int p = Integer.compare(clock(local,"phone"), clock(remote,"phone"));
        int w = Integer.compare(clock(local,"watch"), clock(remote,"watch"));
        if (p == 0 && w == 0) return 0;
        if (p >= 0 && w >= 0) return 1;
        if (p <= 0 && w <= 0) return -1;
        return 2;
    }
    static boolean equivalent(JSONObject a, JSONObject b) throws JSONException {
        if (!a.getString("id").equals(b.getString("id")) || relation(a,b) != 0
                || a.getBoolean("deleted") != b.getBoolean("deleted")) return false;
        JSONObject l = a.getJSONObject("data"), r = b.getJSONObject("data");
        if (l.length() != r.length()) return false;
        Iterator<String> keys = l.keys();
        while (keys.hasNext()) {
            String key = keys.next(); Object x = l.get(key), y = r.opt(key);
            if (x instanceof Number && y instanceof Number) {
                if (((Number)x).doubleValue() != ((Number)y).doubleValue()) return false;
            } else if (!x.equals(y)) return false;
        }
        return true;
    }

    /** A detached collection. The caller persists together before acknowledging. */
    static final class State {
        final JSONObject rows, conflicts;
        State(String saved) throws JSONException {
            JSONObject state = new JSONObject(saved);
            rows = state.optJSONObject("rows") == null ? new JSONObject() : state.getJSONObject("rows");
            conflicts = state.optJSONObject("conflicts") == null ? new JSONObject() : state.getJSONObject("conflicts");
        }
        void put(JSONObject record) throws JSONException {
            String id = record.getString("id");
            if (!rows.has(id) && rows.length() >= LIMIT) throw new JSONException("本地记录已满");
            rows.put(id, record);
        }
        void merge(DlcRecords model, JSONObject remote) throws JSONException {
            model.validate(remote);
            String id = remote.getString("id"); JSONObject local = rows.optJSONObject(id);
            if (local == null) { put(remote); return; }
            int order = relation(local,remote);
            JSONObject known = conflicts.optJSONObject(id);
            if (order == -1) {
                if (known == null || relation(remote,known) == 1 || equivalent(remote,known)) {
                    put(remote); conflicts.remove(id);
                } else throw new JSONException("已有另一份冲突内容，请先处理");
            } else if (order == 2 || (order == 0 && !equivalent(local,remote))) {
                if (known == null || relation(remote,known) == 1) conflicts.put(id,remote);
                else if (!equivalent(known,remote)) throw new JSONException("已有另一份冲突内容，请先处理");
            }
        }
        JSONArray collection(boolean forSync) throws JSONException {
            JSONArray data = new JSONArray();
            List<String> keys = new ArrayList<>();
            Iterator<String> iterator = rows.keys();
            while(iterator.hasNext()) keys.add(iterator.next());
            Collections.sort(keys);
            for (String key:keys) if (!forSync || !conflicts.has(key)) data.put(rows.getJSONObject(key));
            return data;
        }
        String encode() throws JSONException {
            return new JSONObject().put("rows",rows).put("conflicts",conflicts).toString();
        }
    }
}
