package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.json.*;

public final class IntegrationSmoke {
    public static void main(String[] args) throws Exception {
        Path assets=Path.of("android/app/src/main/assets/dlc");
        byte[] publicKey=Files.readAllBytes(assets.resolve("test.pub"));
        DlcCatalog shipped=new DlcCatalog(DlcCatalog.publicKey(publicKey));
        DlcCatalog.Entry memo=shipped.verifiedIndex(Files.readAllBytes(assets.resolve("test-index.json")),
                Files.readAllBytes(assets.resolve("test-index.json.sig")),false).get(0);
        Path legacy=Path.of(System.getenv().getOrDefault("QL_LEGACY_DLC",Path.of("dlc",memo.asset).toString()));
        if(Files.exists(legacy)){
        DlcPackage memoPack=shipped.check(memo,Files.readAllBytes(legacy));
        if (memoPack.records==null || memoPack.records.fields.size()!=2)
            throw new AssertionError("missing shipped record schema");
        System.out.println("PASS: separately distributed memo package, signed catalog and declared model");
        // A fresh host contains only verification metadata, not an installed extension.
        Path installDir=Path.of(args[0],"manual-import-only");
        DlcStore fresh=new DlcStore(installDir.toFile());
        if(!fresh.ids().isEmpty()||fresh.stateOf(memo.id).has("active"))throw new AssertionError("preinstalled package");
        byte[] manualBytes=Files.readAllBytes(legacy);
        if(DlcCatalog.matchLocal(manualBytes,java.util.List.of(memo))!=memo)throw new AssertionError("local trust lost");
        JSONObject memoProof=new JSONObject(new String(Files.readAllBytes(assets.resolve("test-index.json")),StandardCharsets.UTF_8)).getJSONArray("packages").getJSONObject(0);
        fresh.install(memoPack,manualBytes,memoProof); // explicit confirmed local install
        DlcStore restoredInstall=new DlcStore(installDir.toFile());restoredInstall.recover(memo.id);
        if(!restoredInstall.stateOf(memo.id).optString("active").equals(memo.version)||!restoredInstall.stateOf(memo.id).optBoolean("enabled")||!shipped.check(memo,restoredInstall.bytes(memo.id,memo.version)).id.equals(memo.id))throw new AssertionError("manual install not retained");
        restoredInstall.uninstall(memo.id);
        if(restoredInstall.stateOf(memo.id).has("active"))throw new AssertionError("uninstalled extension still active");
        System.out.println("PASS: fresh DLC store empty, separately imported signed package verifies, remains installed after restart, and uninstall returns to empty active state");
        }else System.out.println("SKIP: optional legacy signed DLC fixture not distributed in public source; synthetic trust tests still run");

        java.security.KeyPairGenerator generator = java.security.KeyPairGenerator.getInstance("EC");
        generator.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"));
        java.security.KeyPair key = generator.generateKeyPair();
        byte[] zip = PackageSmoke.packageBytes(null, "[]");
        DlcPackage sample = DlcPackage.verify(zip, PackageSmoke.digest(zip), PackageSmoke.sign(zip,key),
                key.getPublic(), "1.2.0", "1.0.0");
        StringBuilder digestText = new StringBuilder();
        for (byte value : PackageSmoke.digest(zip)) digestText.append(String.format("%02x", value & 255));
        JSONObject entry = new JSONObject().put("id", sample.id).put("name", sample.name)
                .put("version", sample.version).put("minHost", sample.minHost).put("engine", sample.engine)
                .put("size", zip.length).put("sha256", digestText.toString())
                .put("signature", java.util.Base64.getEncoder().encodeToString(PackageSmoke.sign(zip, key)));
        byte[] index = new JSONObject().put("format", 1).put("packages", new JSONArray().put(entry))
                .toString().getBytes(StandardCharsets.UTF_8);
        DlcCatalog verifier = new DlcCatalog(key.getPublic());
        DlcCatalog.Entry trusted = verifier.verifiedIndex(index, PackageSmoke.sign(index,key), false).get(0);
        if (!verifier.check(trusted,zip).id.equals(sample.id)) throw new AssertionError("catalog trust");
        if (!DlcCatalog.isPackageName("extension.QLDLC") || DlcCatalog.isPackageName("extension.zip")
                || DlcCatalog.isPackageName("extension.qldlc.apk")
                || DlcCatalog.isPackageName(null)) throw new AssertionError("local filename check");
        if (DlcCatalog.matchLocal(zip, java.util.List.of(trusted)) != trusted
                || DlcCatalog.matchLocal(zip, java.util.Collections.emptyList()) != null)
            throw new AssertionError("local trust matching");
        byte[] tampered = zip.clone();
        tampered[0] ^= 1;
        if (DlcCatalog.matchLocal(tampered, java.util.List.of(trusted)) != null)
            throw new AssertionError("tampered local package accepted");
        System.out.println("PASS: local QLDLC filename and trusted digest checks");

        try {
            verifier.verifiedIndex(index, PackageSmoke.sign(zip,key), false);
            throw new AssertionError("bad catalog signature");
        } catch (java.io.IOException expected) { }
        Path storeDir = Path.of(args[0]);
        DlcStore store = new DlcStore(storeDir.toFile());
        store.install(sample, zip, new JSONObject());
        if (!store.stateOf(sample.id).optString("active").equals(sample.version)) throw new AssertionError();
        store.begin(sample.id, sample.version);
        // Store activation consumes a verified package. Test a second version with a temporary signing key.
        byte[] update = PackageSmoke.packageBytes(null, "[]", "1.1.0");
        DlcPackage next = DlcPackage.verify(update, PackageSmoke.digest(update), PackageSmoke.sign(update,key),
                key.getPublic(), "1.2.0", "1.0.0");
        store.install(next, update, new JSONObject());
        if (!store.stateOf(sample.id).optString("active").equals("1.0.0")) throw new AssertionError();
        store.end(sample.id);
        if (!store.stateOf(sample.id).optString("active").equals("1.1.0")) throw new AssertionError();
        store.rollback(sample.id);
        if (!store.stateOf(sample.id).optString("active").equals("1.0.0")) throw new AssertionError();
        store.enable(sample.id, false);
        if (store.stateOf(sample.id).optBoolean("enabled")) throw new AssertionError();
        store.uninstall(sample.id);
        if (store.stateOf(sample.id).has("active")) throw new AssertionError();

        String code = "QL1:" + new JSONObject().put("v", 4).put("app", "com.example.fixture")
                .put("appName", "Fixture").put("name", "Fixture").put("direction", "receive")
                .put("type", "fixture.sync").put("fields", new JSONArray("[[\"note\",\"Note\",\"s\",20]]"))
                .put("dlc", new JSONArray().put(new JSONObject().put("id", sample.id).put("minVersion", "1.0.0")));
        int split = code.length() / 2;
        byte[] digest = PackageSmoke.digest(code.getBytes(StandardCharsets.UTF_8));
        StringBuilder group = new StringBuilder();
        for (int i = 0; i < 8; i++) group.append(String.format("%02x", digest[i] & 255));
        QrParts assembler = new QrParts();
        if (assembler.add("QLP1:" + group + ":2:2:" + code.substring(split)) != null)
            throw new AssertionError("partial QR");
        String joined = assembler.add("QLP1:" + group + ":1:2:" + code.substring(0, split));
        FormLibrary library = new FormLibrary("[]");
        library.importCode(joined);
        FormLibrary restored = new FormLibrary(library.save());
        if (!DlcDeclaration.item(DlcDeclaration.dependencies(restored.get(0).code),0).id.equals(sample.id))
            throw new AssertionError();

        String xml = "<rss version='2.0'><channel><title>Feeds</title><item><guid>1</guid><title>A</title>"
                + "<description><![CDATA[hello<img src='x'>world]]></description></item>"
                + "<item><guid>1</guid><title>duplicate</title></item></channel></rss>";
        JSONArray parsed = DlcFeed.parse(xml.getBytes(StandardCharsets.UTF_8), "https://example.org/feed");
        if (parsed.length() != 1 || !parsed.getJSONObject(0).getString("body").equals("hello world"))
            throw new AssertionError(parsed.toString());
        String atom = "<feed xmlns='http://www.w3.org/2005/Atom'><title>Atom</title><entry><id>1</id>"
                + "<title>测试</title><category term='分类'/><content type='html'>hello</content></entry></feed>";
        if (!DlcFeed.parse(atom.getBytes(StandardCharsets.UTF_8), "https://example.org/atom")
                .getJSONObject(0).getString("category").equals("分类")) throw new AssertionError();
        try {
            DlcFeed.parse("<!DOCTYPE rss [<!ENTITY x SYSTEM 'file:///nonexistent'>]><rss>&x;</rss>"
                    .getBytes(StandardCharsets.UTF_8), "https://example.org");
            throw new AssertionError("DOCTYPE accepted");
        } catch (org.xml.sax.SAXException expected) { }
        System.out.println("PASS: temporary signed package, v4 QR, activation lease, rollback, disable, uninstall, RSS/Atom and XXE rejection");
    }
}
