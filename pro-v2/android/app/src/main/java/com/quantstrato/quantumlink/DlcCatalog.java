package com.quantstrato.quantumlink;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class DlcCatalog {
    static final String HOST = "2.0.1", ENGINE = "1.0.0";
    static final String ROOT = "https://github.com/yingnya/QuantumLink/releases/download/";
    static final String INDEX = ROOT + "dlc-index/index.json";
    final PublicKey key;
    DlcCatalog(PublicKey key) { this.key = key; }

    static final class Entry {
        final String id, version, name, minHost, engine, tag, asset, emoji;
        final int size;
        final byte[] hash, signature;
        Entry(JSONObject json) throws Exception {
            id = json.getString("id"); version = json.getString("version");
            name = json.getString("name"); minHost = json.getString("minHost");
            engine = json.getString("engine"); tag = json.optString("tag");
            asset = id + "-" + version + ".qldlc";
            emoji = json.optString("emoji", "▦");
            size = json.getInt("size");
            if (!id.matches("[a-z][a-z0-9]*(\\.[a-z][a-z0-9_]*)+") || id.length() > 100
                    || !version.matches("[0-9.]+") || name.trim().isEmpty() || name.length() > 60
                    || emoji.length() > 16 || size < 1 || size > DlcPackage.MAX_PACKAGE
                    || (!tag.isEmpty() && !tag.equals("dlc-" + id + "-v" + version)))
                throw new IOException("扩展索引项无效");
            DlcPackage.compareVersions(version, minHost);
            hash = hex(json.getString("sha256"));
            signature = android.util.Base64.decode(json.getString("signature"), android.util.Base64.NO_WRAP);
        }
        boolean compatible() throws IOException {
            return DlcPackage.compareVersions(HOST, minHost) >= 0 && ENGINE.equals(engine);
        }
    }

    List<Entry> official() throws Exception {
        if (key == null) throw new IOException("本发行版尚未配置官方扩展公钥");
        byte[] index = get(INDEX, 256 * 1024, true);
        byte[] signature = get(INDEX + ".sig", 256, true);
        return verifiedIndex(index, signature, true);
    }

    List<Entry> verifiedIndex(byte[] index, byte[] signature, boolean isRemote) throws Exception {
        if (key == null) throw new IOException("缺少目录签名公钥");
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(key);
        verifier.update(index);
        if (!verifier.verify(signature)) throw new IOException("官方索引签名无效");
        return parse(index, isRemote);
    }

    static List<Entry> parse(byte[] index, boolean remote) throws Exception {
        JSONObject json = new JSONObject(new String(index, StandardCharsets.UTF_8));
        if (json.getInt("format") != 1) throw new IOException("需要更新宿主以读取扩展索引");
        JSONArray rows = json.getJSONArray("packages");
        if (rows.length() > 128) throw new IOException("索引过大");
        List<Entry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            Entry item = new Entry(rows.getJSONObject(i));
            if (remote == item.tag.isEmpty() || !seen.add(item.id + "@" + item.version))
                throw new IOException("索引重复或发布位置无效");
            entries.add(item);
        }
        return entries;
    }

    static boolean isPackageName(String name) {
        return name != null && name.length() > 6
                && name.toLowerCase(Locale.ROOT).endsWith(".qldlc");
    }

    static Entry matchLocal(byte[] bytes, List<Entry> entries) throws GeneralSecurityException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        for (Entry entry : entries)
            if (entry.size == bytes.length && MessageDigest.isEqual(digest, entry.hash)) return entry;
        return null;
    }

    DlcPackage check(Entry entry, byte[] bytes) throws Exception {
        if (!entry.compatible()) throw new IOException("此扩展需要升级宿主");
        if (bytes.length != entry.size) throw new IOException("扩展包大小不符");
        DlcPackage pack = DlcPackage.verify(bytes, entry.hash, entry.signature, key, HOST, ENGINE);
        if (!pack.id.equals(entry.id) || !pack.version.equals(entry.version)
                || !pack.minHost.equals(entry.minHost) || !pack.engine.equals(entry.engine))
            throw new IOException("清单与索引不符");
        return pack;
    }

    static PublicKey publicKey(byte[] der) throws Exception {
        return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
    }

    static byte[] read(InputStream source, int max) throws IOException {
        try (InputStream in = source; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] block = new byte[8192];
            int size;
            while ((size = in.read(block)) != -1) {
                if (out.size() + size > max) throw new IOException("下载内容过大");
                out.write(block, 0, size);
            }
            return out.toByteArray();
        }
    }

    static byte[] get(String address, int limit, boolean release) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i < 4; i++) {
            String host = url.getHost().toLowerCase(Locale.ROOT);
            if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null || host.isEmpty()
                    || (release && !host.equals("github.com") && !host.equals("release-assets.githubusercontent.com")
                    && !host.equals("objects.githubusercontent.com"))) throw new IOException("HTTPS 地址无效");
            if (!release) {
                if (url.getPort() != -1 && url.getPort() != 443) throw new IOException("仅支持 HTTPS 标准端口");
                for (InetAddress ip : InetAddress.getAllByName(host)) {
                    byte[] raw = ip.getAddress();
                    if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                            || ip.isSiteLocalAddress() || ip.isMulticastAddress()
                            || (raw.length == 16 && (raw[0] & 254) == 252)
                            || (raw.length == 4 && (raw[0] & 255) == 100 && (raw[1] & 192) == 64))
                        throw new IOException("订阅须使用公网 HTTPS 地址");
                }
            }
            HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(7000); conn.setReadTimeout(7000);
                conn.setRequestProperty("User-Agent", "QuantumLink-DLC");
                int status = conn.getResponseCode();
                if (status == 200) return read(conn.getInputStream(), limit);
                String next = conn.getHeaderField("Location");
                if (status < 300 || status > 399 || next == null) throw new IOException("下载失败 HTTP " + status);
                url = new URL(url, next);
            } finally { conn.disconnect(); }
        }
        throw new IOException("跳转次数过多");
    }

    private static byte[] hex(String text) throws IOException {
        if (!text.matches("[0-9a-f]{64}")) throw new IOException("扩展摘要无效");
        byte[] result = new byte[32];
        for (int i = 0; i < result.length; i++) result[i] = (byte)Integer.parseInt(text.substring(2*i, 2*i+2), 16);
        return result;
    }
}
