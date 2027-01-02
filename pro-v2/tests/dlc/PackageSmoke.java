package com.quantstrato.quantumlink;

import java.io.ByteArrayOutputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class PackageSmoke {
    static byte[] packageBytes(String extra, String permissions) throws Exception {
        return packageBytes(extra, permissions, "1.0.0");
    }

    static byte[] packageBytes(String extra, String permissions, String version) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            String manifest = "{\"id\":\"quantstrato.fixture\",\"name\":\"Fixture\",\"version\":\"" + version + "\","
                    + "\"minHost\":\"1.1.5\",\"engine\":\"1.0.0\",\"permissions\":" + permissions
                    + ",\"protocols\":[\"fixture.sync\"],\"dependencies\":[],"
                    + "\"ui\":\"ui.json\",\"workflow\":\"flow.json\",\"icon\":\"icon.png\"}";
            add(zip, "manifest.json", manifest);
            add(zip, "ui.json", "{}");
            add(zip, "flow.json", "{}");
            add(zip, "icon.png", "image");
            if (extra != null) add(zip, extra, "x");
        }
        return bytes.toByteArray();
    }

    private static void add(ZipOutputStream zip, String name, String text) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes("UTF-8"));
        zip.closeEntry();
    }

    private static DlcPackage verify(byte[] bytes, KeyPair key, byte[] digest, byte[] signature) throws Exception {
        return DlcPackage.verify(bytes, digest, signature, key.getPublic(), "1.1.5", "1.0.0");
    }

    static byte[] sign(byte[] bytes, KeyPair key) throws Exception {
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(key.getPrivate());
        signer.update(bytes);
        return signer.sign();
    }

    static byte[] digest(byte[] bytes) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(bytes);
    }

    private static void rejects(byte[] bytes, KeyPair key, byte[] digest, byte[] signature) throws Exception {
        try { verify(bytes, key, digest, signature); throw new AssertionError("invalid package accepted"); }
        catch (java.io.IOException expected) { }
    }

    public static void main(String[] args) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair key = generator.generateKeyPair();
        byte[] valid = packageBytes(null, "[\"https\",\"cache\"]");
        DlcPackage parsed = verify(valid, key, digest(valid), sign(valid, key));
        if (!parsed.id.equals("quantstrato.fixture") || !parsed.permissions.contains("https"))
            throw new AssertionError("manifest");
        byte[] badHash = digest(valid); badHash[0] ^= 1;
        rejects(valid, key, badHash, sign(valid, key));
        rejects(valid, generator.generateKeyPair(), digest(valid), sign(valid, key));
        byte[] badPath = packageBytes("../escape", "[]");
        rejects(badPath, key, digest(badPath), sign(badPath, key));
        byte[] badPermission = packageBytes(null, "[\"bluetooth\"]");
        rejects(badPermission, key, digest(badPermission), sign(badPermission, key));
        byte[] binary = packageBytes("payload.dex", "[]");
        rejects(binary, key, digest(binary), sign(binary, key));
        System.out.println("PASS: signed package, digest, trust key, paths, permissions and executable rejection");
    }
}
