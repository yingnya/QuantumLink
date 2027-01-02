package com.quantstrato.quantumlink;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/** Validates a package entirely in memory before it may enter the installation transaction. */
final class DlcPackage {
    static final int MAX_PACKAGE = 8 * 1024 * 1024;
    static final int MAX_EXPANDED = 16 * 1024 * 1024;
    static final int MAX_ENTRIES = 128;
    private static final int MAX_MANIFEST = 32768;
    private static final Set<String> ALLOWED_PERMISSIONS;
    static {
        Set<String> allowed = new HashSet<>();
        Collections.addAll(allowed, "https", "cache", "watch_sync", "documents", "watch_file");
        ALLOWED_PERMISSIONS = Collections.unmodifiableSet(allowed);
    }

    final String id, name, version, minHost, engine;
    final Set<String> permissions, protocols;
    JSONObject manifest;
    JSONObject ui, workflow;
    DlcLayout layout;
    DlcRecords records;
    byte[] iconBytes;
    String emoji;

    private DlcPackage(String id, String name, String version, String minHost, String engine,
                       Set<String> permissions, Set<String> protocols) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.minHost = minHost;
        this.engine = engine;
        this.permissions = Collections.unmodifiableSet(permissions);
        this.protocols = Collections.unmodifiableSet(protocols);
    }

    /** expectedDigest and signature must come from an authenticated official index. */
    static DlcPackage verify(byte[] archive, byte[] expectedDigest, byte[] signature,
                             PublicKey trustedKey, String hostVersion, String supportedEngine)
            throws Exception {
        if (archive == null || archive.length == 0 || archive.length > MAX_PACKAGE)
            throw new IOException("扩展包大小无效");
        if (trustedKey == null || expectedDigest == null || expectedDigest.length != 32
                || signature == null || signature.length == 0)
            throw new IOException("缺少可信签名信息");
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(archive);
        if (!MessageDigest.isEqual(digest, expectedDigest)) throw new IOException("扩展包摘要不匹配");
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(trustedKey);
        verifier.update(archive);
        if (!verifier.verify(signature)) throw new IOException("扩展包签名无效");

        Set<String> names = new HashSet<>();
        java.util.Map<String,byte[]> content = new java.util.HashMap<>();
        byte[] manifestBytes = null;
        long expanded = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            int count = 0;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > MAX_ENTRIES) throw new IOException("扩展包含过多文件");
                String path = entry.getName();
                if (!validPath(path) || !names.add(path)) throw new IOException("扩展路径无效或重复");
                if (entry.isDirectory()) throw new IOException("扩展包应只包含文件");
                ByteArrayOutputStream manifest = new ByteArrayOutputStream();
                int n;
                while ((n = zip.read(buffer)) != -1) {
                    expanded += n;
                    if (expanded > MAX_EXPANDED) throw new IOException("扩展解压后过大");
                    if (manifest != null) {
                        if (path.endsWith(".json") && manifest.size() + n > MAX_MANIFEST) throw new IOException("扩展清单过大");
                        manifest.write(buffer, 0, n);
                    }
                }
                content.put(path, manifest.toByteArray());
                if ("manifest.json".equals(path)) manifestBytes = content.get(path);
                zip.closeEntry();
            }
        }
        if (manifestBytes == null) throw new IOException("扩展缺少清单");
        JSONObject json = new JSONObject(new String(manifestBytes, StandardCharsets.UTF_8));
        String id = required(json, "id", 100);
        if (!id.matches("[a-z][a-z0-9]*(\\.[a-z][a-z0-9_]*)+"))
            throw new IOException("扩展 ID 无效");
        String name = required(json, "name", 60);
        String version = version(json, "version");
        String minimum = version(json, "minHost");
        String engine = version(json, "engine");
        if (compareVersions(hostVersion, minimum) < 0) throw new IOException("需要更新宿主");
        if (!engine.equals(supportedEngine)) throw new IOException("扩展引擎版本不受支持");
        Set<String> permissions = strings(json.getJSONArray("permissions"), 8);
        if (!ALLOWED_PERMISSIONS.containsAll(permissions)) throw new IOException("扩展请求了不受支持的权限");
        Set<String> protocols = strings(json.getJSONArray("protocols"), 32);
        JSONArray dependencies = json.getJSONArray("dependencies");
        if (dependencies.length() > 32) throw new IOException("扩展依赖过多");
        for (int i = 0; i < dependencies.length(); i++) {
            JSONObject dependency = dependencies.getJSONObject(i);
            String dependencyId = required(dependency, "id", 100);
            if (!dependencyId.matches("[a-z][a-z0-9]*(\\.[a-z][a-z0-9_]*)+"))
                throw new IOException("依赖 ID 无效");
            version(dependency, "minVersion");
        }
        DlcPackage result = new DlcPackage(id, name, version, minimum, engine, permissions, protocols);
        result.manifest = json;
        if (json.has("model")) {
            if (!permissions.contains("cache")) throw new IOException("记录模型需要缓存权限");
            version(json, "protocolVersion");
            required(json, "author", 80);
            result.records = new DlcRecords(new JSONObject(new String(
                    resource(content, json, "model"), StandardCharsets.UTF_8)));
        }
        result.ui = new JSONObject(new String(resource(content, json, "ui"), StandardCharsets.UTF_8));
        result.workflow = new JSONObject(new String(resource(content, json, "workflow"), StandardCharsets.UTF_8));
        result.layout=DlcLayout.parse(result.ui,result.records!=null);
        result.emoji = json.optString("emoji", "");
        if (result.emoji.length() > 16) throw new IOException("图标文字过长");
        if (json.has("icon")) {
            String icon = required(json, "icon", 200);
            if (!icon.endsWith(".png") && !icon.endsWith(".webp"))
                throw new IOException("图标必须为 PNG 或 WebP");
            result.iconBytes = resource(content, json, "icon");
            if (result.iconBytes.length > 256 * 1024) throw new IOException("图标过大");
        }
        return result;
    }

    private static byte[] resource(java.util.Map<String,byte[]> content, JSONObject json, String key)
            throws Exception {
        String path = required(json, key, 200);
        if (!validPath(path) || !content.containsKey(path)) throw new IOException("资源不存在 " + key);
        return content.get(path);
    }

    private static boolean validPath(String path) {
        if (path == null || path.isEmpty() || path.length() > 200 || path.startsWith("/")
                || path.endsWith("/") || path.contains("\\") || path.contains(":")
                || path.indexOf('\0') >= 0) return false;
        for (String part : path.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        String lower = path.toLowerCase(java.util.Locale.ROOT);
        return !lower.endsWith(".dex") && !lower.endsWith(".jar") && !lower.endsWith(".so")
                && !lower.endsWith(".class") && !lower.endsWith(".apk");
    }

    private static String required(JSONObject object, String key, int limit) throws Exception {
        Object raw = object.get(key);
        if (!(raw instanceof String) || ((String) raw).trim().isEmpty() || ((String) raw).length() > limit)
            throw new IOException("扩展清单字段无效：" + key);
        return (String) raw;
    }

    private static String version(JSONObject object, String key) throws Exception {
        String value = required(object, key, 32);
        if (!value.matches("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})"))
            throw new IOException("版本号无效：" + key);
        return value;
    }

    static int compareVersions(String a, String b) throws IOException {
        if (!a.matches("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})"))
            throw new IOException("宿主版本无效");
        String[] left = a.split("\\."), right = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int comparison = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
            if (comparison != 0) return comparison;
        }
        return 0;
    }

    private static Set<String> strings(JSONArray array, int limit) throws Exception {
        if (array.length() > limit) throw new IOException("扩展清单列表过长");
        Set<String> values = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            Object raw = array.get(i);
            if (!(raw instanceof String) || ((String) raw).isEmpty()
                    || ((String) raw).length() > 100 || !values.add((String) raw))
                throw new IOException("扩展清单列表无效");
        }
        return values;
    }
}
