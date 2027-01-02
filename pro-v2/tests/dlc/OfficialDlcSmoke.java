package com.quantstrato.quantumlink;
import java.nio.file.*;
import java.util.*;
import org.json.*;
public final class OfficialDlcSmoke {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);System.out.println("PASS "+s);}
 public static void main(String[] a)throws Exception{
  Path assets=Path.of("android/app/src/main/assets/dlc");byte[] index=Files.readAllBytes(assets.resolve("official-index.json"));byte[] sig=Files.readAllBytes(assets.resolve("official-index.json.sig"));
  DlcCatalog official=new DlcCatalog(DlcCatalog.publicKey(Files.readAllBytes(assets.resolve("official.pub"))));DlcCatalog.Entry memo=official.verifiedIndex(index,sig,true).get(0);
  check(memo.compatible()&&memo.id.equals("quantstrato.memo")&&memo.version.equals("1.0.1")&&memo.tag.equals("dlc-quantstrato.memo-v1.0.1"),"official signed index valid, central tag, host compatible");
  byte[] tampered=index.clone();tampered[0]^=1;try{official.verifiedIndex(tampered,sig,true);throw new AssertionError("bad index accepted");}catch(java.io.IOException e){check(true,"tampered official index rejected");}
  Path artifact=Path.of(System.getenv().getOrDefault("QL_OFFICIAL_DLC",Path.of("dlc",memo.asset).toString()));
  if(!Files.exists(artifact)){System.out.println("SKIP: optional official release package; set QL_OFFICIAL_DLC to run exact asset verification");return;}
  byte[] bytes=Files.readAllBytes(artifact);DlcPackage pack=official.check(memo,bytes);
  check(DlcCatalog.matchLocal(bytes,List.of(memo))==memo&&pack.records!=null&&Arrays.equals(pack.iconBytes,Files.readAllBytes(Path.of("dlc/memo/icon.png"))),"manual local official QLDLC, verified model and original icon bytes");
  DlcStore store=new DlcStore(Path.of(a[0]).toFile());DlcCatalog old=new DlcCatalog(DlcCatalog.publicKey(Files.readAllBytes(assets.resolve("test.pub"))));byte[] oldIndex=Files.readAllBytes(assets.resolve("test-index.json"));DlcCatalog.Entry legacy=old.verifiedIndex(oldIndex,Files.readAllBytes(assets.resolve("test-index.json.sig")),false).get(0);
  Path legacyFile=Path.of(System.getenv().getOrDefault("QL_LEGACY_DLC",Path.of("dlc",legacy.asset).toString()));
  if(Files.exists(legacyFile)){
   byte[] oldBytes=Files.readAllBytes(legacyFile);DlcPackage previous=old.check(legacy,oldBytes);
   store.install(previous,oldBytes,new JSONObject(new String(oldIndex,"UTF-8")).getJSONArray("packages").getJSONObject(0));
   store.install(pack,bytes,new JSONObject(new String(index,"UTF-8")).getJSONArray("packages").getJSONObject(0));
   DlcStore restored=new DlcStore(Path.of(a[0]).toFile());check(restored.stateOf(pack.id).optString("active").equals("1.0.1"),"old test package updates to independent official signature");
   restored.rollback(pack.id);check(old.check(legacy,restored.bytes(pack.id,restored.stateOf(pack.id).optString("active"))).version.equals("1.0.0"),"old test signer retained and rollback valid");
  }
 }
}
