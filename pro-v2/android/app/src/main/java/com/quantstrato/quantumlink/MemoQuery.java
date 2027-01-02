package com.quantstrato.quantumlink;

import org.json.JSONException;
import org.json.JSONObject;

/** Read-only extension for the Quantum Memo protocol. */
final class MemoQuery {
    private final String selection;
    private final StringBuilder catalog = new StringBuilder();
    private int cursor;
    private int last = -1;

    static boolean supports(Schema schema) {
        return schema != null && "com.quantstrato.memo".equals(schema.app)
                && "memo.read".equals(schema.type) && "receive".equals(schema.direction);
    }

    static boolean isId(String text) {
        return text.matches("[0-9]{4}");
    }

    MemoQuery(String selection) throws JSONException {
        if (!selection.isEmpty() && !isId(selection)) throw new JSONException("请输入四位数字 ID，或留空获取目录");
        this.selection = selection;
    }

    void writeRequest(JSONObject request) throws JSONException {
        request.put("memo_id", selection).put("cursor", cursor);
    }

    boolean accept(JSONObject data) throws JSONException {
        String marker = data.getString("memo_id");
        int next = data.getInt("next");
        String body = data.getString("body");
        if (!selection.isEmpty()) {
            if (!selection.equals(marker) || next != 0) throw new JSONException("收到的备忘录 ID 不匹配");
            return false;
        }
        if (!"list".equals(marker) || next != 0 && (next <= cursor || body.isEmpty())) {
            throw new JSONException("目录响应异常");
        }
        if (!body.isEmpty()) {
            for (String row : body.split("\n", -1)) {
                if (row.length() < 7 || !isId(row.substring(0, 4)) || !row.startsWith("  ", 4)) {
                    throw new JSONException("目录行格式异常");
                }
                int id = Integer.parseInt(row.substring(0, 4));
                if (id < cursor || id <= last || next != 0 && id >= next) {
                    throw new JSONException("目录顺序异常");
                }
                last = id;
                if (catalog.length() > 0) catalog.append('\n');
                catalog.append(row);
            }
        }
        cursor = next;
        return next != 0;
    }

    String result(JSONObject data) throws JSONException {
        if (selection.isEmpty()) return catalog.length() == 0 ? "暂无备忘录" : catalog.toString();
        return "ID " + selection + "\n" + data.getString("title") + "\n\n" + data.getString("body");
    }
}
