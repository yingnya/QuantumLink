package com.quantstrato.quantumlink;

import org.json.*;

final class DlcDeclaration {
    final String id, version, protocolVersion;
    private DlcDeclaration(String id, String version, String protocolVersion) { this.id = id; this.version = version; this.protocolVersion = protocolVersion; }

    static JSONArray dependencies(String code) throws JSONException {
        if (!code.startsWith("QL1:")) throw new JSONException("无效二维码");
        JSONObject json = new JSONObject(code.substring(4));
        if (json.optInt("v") != 4) return new JSONArray();
        JSONArray list = json.getJSONArray("dlc");
        if (list.length() < 1 || list.length() > 5) throw new JSONException("DLC 依赖数量无效");
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < list.length(); i++) {
            DlcDeclaration item = item(list, i);
            if (!ids.add(item.id)) throw new JSONException("重复 DLC 依赖");
        }
        return list;
    }

    static DlcDeclaration item(JSONArray list, int index) throws JSONException {
        JSONObject item = list.getJSONObject(index);
        String id = item.getString("id"), version = item.getString("minVersion");
        if ((item.length() != 2 && (item.length() != 3 || !item.has("protocolVersion"))) || id.length() > 100 || !id.matches("[a-z][a-z0-9]*(\\.[a-z][a-z0-9_]*)+"))
            throw new JSONException("DLC ID 无效");
        try { DlcPackage.compareVersions(version, "0.0.0"); }
        catch (Exception e) { throw new JSONException("DLC 版本无效"); }
        String protocol = item.has("protocolVersion") ? item.getString("protocolVersion") : "";
        if (!protocol.isEmpty()) try { DlcPackage.compareVersions(protocol, "0.0.0"); }
        catch (Exception e) { throw new JSONException("协议版本无效"); }
        return new DlcDeclaration(id, version, protocol);
    }

    static Schema parse(String code) throws JSONException {
        if (dependencies(code).length() == 0) return Schema.parse(code);
        if (code.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 1024)
            throw new JSONException("二维码过长");
        JSONObject json = new JSONObject(code.substring(4));
        json.remove("dlc");
        json.put("v", json.has("features") ? 3 : 2);
        return Schema.parse("QL1:" + json);
    }
}
