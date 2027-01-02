package com.quantstrato.quantumlink;
import org.json.*;
import java.nio.file.*;
import java.util.*;
public final class AutoConnectSmoke {
 static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);System.out.println("PASS "+msg);}
 static String code(String id,String version,String pv)throws Exception{return "QL1:"+new JSONObject().put("v",4).put("dlc",new JSONArray().put(new JSONObject().put("id",id).put("minVersion",version).put("protocolVersion",pv)));}
 public static void main(String[] a)throws Exception{
  for(String reason:List.of("HiChain 组身份被拒绝（groupErrorMsg）","手表令牌 验证失败；已停止","返回 MAC 验证失败；已停止")){
    check(AutoConnectPolicy.stale(true,new Exception(reason)),"explicit cached rejection");check(!AutoConnectPolicy.stale(false,new Exception(reason)),"fresh PIN unchanged");
  }
  for(String reason:List.of("HiChain errorCode=1","请求超时或断开","其他验证失败","本地凭据读取失败"))check(!AutoConnectPolicy.stale(true,new Exception(reason)),"not stale: "+reason);
  check(!AutoConnectPolicy.deviceKey("a","fp1").equals(AutoConnectPolicy.deviceKey("b","fp1"))&&!AutoConnectPolicy.deviceKey("a","fp1").equals(AutoConnectPolicy.deviceKey("a","fp2")),"device preference isolated by profile and fingerprint");
  check(AutoConnectPolicy.matches("a","fp","a","fp")&&!AutoConnectPolicy.matches("a","fp","b","fp")&&!AutoConnectPolicy.matches("a","fp","a","other"),"target snapshot exact match");
  check(AutoConnectPolicy.canRetry(false,true,false)&&!AutoConnectPolicy.canRetry(true,true,false)&&!AutoConnectPolicy.canRetry(false,false,false)&&!AutoConnectPolicy.canRetry(false,true,true),"retry once, same target, activity alive");
  Path assets=Path.of("android/app/src/main/assets/dlc");DlcCatalog verifier=new DlcCatalog(DlcCatalog.publicKey(Files.readAllBytes(assets.resolve("test.pub"))));DlcCatalog.Entry entry=verifier.verifiedIndex(Files.readAllBytes(assets.resolve("test-index.json")),Files.readAllBytes(assets.resolve("test-index.json.sig")),false).get(0);
  Path old=Path.of(System.getenv().getOrDefault("QL_LEGACY_DLC",Path.of("dlc",entry.asset).toString()));if(Files.exists(old)){
   DlcPackage p=verifier.check(entry,Files.readAllBytes(old));
   check(DlcTargetPolicy.supports(code(p.id,"1.0.0","1.0.0"),p),"QR explicitly declares compatible extension");
   check(!DlcTargetPolicy.supports(code("other.app","1.0.0","1.0.0"),p)&&!DlcTargetPolicy.supports(code(p.id,"9.0.0","1.0.0"),p)&&!DlcTargetPolicy.supports(code(p.id,"1.0.0","2.0.0"),p),"incompatible app, version, protocol rejected");
  }
 }
}
