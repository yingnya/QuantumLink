package com.quantstrato.quantumlink;
import java.nio.file.*;
import java.util.*;
import org.json.*;
public final class CardStateSmoke {
 static int passed;
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);passed++;System.out.println("PASS "+s);}
 static JSONObject ack(JSONObject frame,boolean yes)throws Exception{return new JSONObject().put("t","ql_part_ack").put("id",frame.getLong("id")).put("i",frame.getInt("i")).put("ok",yes);}
 public static void main(String[] args)throws Exception {
  String a="com.quantstrato.textprobe",b="com.example.legacy";
  JSONObject actual=new JSONObject(Files.readString(Path.of(args[0])));
  JSONArray qr=actual.optJSONArray("parts"); 
  if(qr==null)qr=actual.optJSONArray("codes");
  if(qr==null) qr=actual.optJSONArray("frames");
  if(qr==null)throw new AssertionError("catalog QR array");
  QrParts reader=new QrParts();String code=null;
  for(int i=0;i<qr.length();i++) code=reader.add(ElasticFormSmoke.qr(qr.getString(i)));
  ok(code.getBytes(java.nio.charset.StandardCharsets.UTF_8).length==618&&qr.length()==5,"exact current watch descriptor 618B, five QR");
  FormLibrary lib=new FormLibrary("[]");FormLibrary.Entry e=lib.importCode(code);
  ok(e.schema.hasAppName&&e.schema.appName.equals("医疗急救卡")&&!e.schema.name.equals(e.schema.appName)&&e.schema.fields.size()==14,"separate appName and form name retained");
  String old="QL1:"+new JSONObject().put("v",1).put("app",b).put("name","旧表单").put("type","legacy.form").put("fields",new JSONArray().put(new JSONArray().put("body").put("Body").put("s").put(50)));
  FormLibrary.Entry legacy=lib.importCode(old); lib=new FormLibrary(lib.save());
  ok(!legacy.schema.hasAppName&&AppState.displayName(lib,b,"").equals("旧表单"),"legacy QR fallback label");
  ok(AppState.displayName(lib,a,"").equals("医疗急救卡"),"saved catalog migrates appName across process restart");
  ok(AppState.displayName(lib,a,"更新名称").equals("更新名称"),"explicit latest named schema persists independently of chosen form");
  ok(AppState.displayName(lib,"com.missing",null).equals("com.missing"),"no descriptor fallback bundle");
  String keyA=AppState.syncKey(a,"keyA"),keyA2=AppState.syncKey(a,"keyA2"),keyB=AppState.syncKey(b,"keyB");
  Map<String,Long> dates=new HashMap<>();
  List<JSONObject> sent=new ArrayList<>();
  Transfer tx=new Transfer((f,c)->{sent.add(f);c.accept(null);},status->{},()->dates.put(keyA,AppState.syncTime(dates.getOrDefault(keyA,0L),1234L)));
  JSONObject body=new JSONObject().put("t","legacy.form").put("id",1).put("data",new JSONObject().put("body","汉".repeat(100)));
  tx.start(body);ok(dates.isEmpty(),"scan, connect, attempt never claim sync");
  JSONObject first=sent.get(0);tx.receive(new JSONObject().put("t","ql_part_ack").put("id",999).put("i",0).put("ok",true));
  ok(dates.isEmpty(),"wrong id not confirmation");
  tx.receive(ack(first,true));ok(dates.isEmpty(),"partial ACK not confirmation");
  tx.receive(ack(sent.get(sent.size()-1),false));ok(dates.isEmpty()&&!tx.active(),"rejection not confirmation");
  tx.start(body); tx.cancel();tx.receive(ack(sent.get(sent.size()-1),true));ok(dates.isEmpty(),"cancelled transfer cannot confirm");
  tx.start(body);while(tx.active()) tx.receive(ack(sent.get(sent.size()-1),true));
  ok(dates.get(keyA)==1234&&!dates.containsKey(keyA2)&&!dates.containsKey(keyB),"final matching ACK updates correct app+identity only");
  dates.put(keyB,5678L);ok(AppState.syncTime(dates.get(keyB),1000L)==5678L,"clock adjustment cannot regress existing recent sync");
  tx.receive(ack(sent.get(sent.size()-1),true));ok(dates.get(keyA)==1234,"duplicate final ACK does not update");
  System.out.println("PASS "+passed+" card state checks");
 }
}
