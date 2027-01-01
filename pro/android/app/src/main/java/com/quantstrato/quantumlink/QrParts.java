package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import org.json.JSONException;

final class QrParts {
    private String group;
    private String[] parts;
    private int received;

    void reset() { group = null; parts = null; received = 0; }
    boolean pending() { return parts != null; }
    String progress() { return "已扫描 " + received + "/" + parts.length + " 张协议二维码"; }

    String add(String code) throws JSONException {
        if (code.startsWith(Schema.PREFIX)) {
            if (pending()) throw new JSONException("请先完成或清空当前拼接");
            return code;
        }
        if (code.getBytes(StandardCharsets.UTF_8).length > 160) throw new JSONException("二维码分片过大");
        String[] items = code.split(":", 5);
        if (items.length != 5 || !"QLP1".equals(items[0])
                || !items[1].matches("[0-9a-f]{16}") || !items[2].matches("[1-5]")
                || !items[3].matches("[2-5]") || items[4].isEmpty()
                || items[4].getBytes(StandardCharsets.UTF_8).length > 125) {
            throw new JSONException("二维码分片格式无效");
        }
        int index = Integer.parseInt(items[2]) - 1;
        int count = Integer.parseInt(items[3]);
        if (index >= count) throw new JSONException("二维码编号超出总张数");
        if (!pending()) { group = items[1]; parts = new String[count]; }
        if (!group.equals(items[1]) || count != parts.length) {
            throw new JSONException("这张码属于另一份表单，请先完成或清空当前拼接");
        }
        if (parts[index] == null) { parts[index] = items[4]; received++; }
        else if (!parts[index].equals(items[4])) throw new JSONException("同一编号的二维码内容不一致");
        if (received < parts.length) return null;
        StringBuilder buffer = new StringBuilder();
        for (String part : parts) buffer.append(part);
        String joined = buffer.toString();
        String expected = group;
        reset();
        if (!digest(joined).equals(expected)) throw new JSONException("拼接校验失败，请重新扫描");
        return joined;
    }

    private static String digest(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder(16);
            for (int i = 0; i < 8; i++) value.append(String.format(Locale.ROOT, "%02x", hash[i] & 255));
            return value.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
