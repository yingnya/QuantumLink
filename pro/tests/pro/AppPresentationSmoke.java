package com.quantstrato.quantumlink;
import java.nio.file.*;
import org.json.*;
public final class AppPresentationSmoke {
 static int passed;
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);passed++;System.out.println("PASS "+s);}
 public static void main(String[] args)throws Exception {
  ok("添加应用".equals(AppPresentation.appAction(0)),"empty app library shows add app");
  ok("选择应用".equals(AppPresentation.appAction(1))&&"选择应用".equals(AppPresentation.appAction(5)),"existing saved apps show choose app");
  JSONObject actual=new JSONObject(Files.readString(Path.of("tests/medical/medical-card-14-catalog.json")));
  QrParts reader=new QrParts();String code=null;JSONArray frames=actual.getJSONArray("frames");
  for(int i=0;i<frames.length();i++)code=reader.add(frames.getString(i));
  FormLibrary lib=new FormLibrary("[]");Schema medical=lib.importCode(code).schema;
  ok(medical.name.equals("急救卡2")&&AppPresentation.sendAction(medical).equals("发送急救卡2到手表"),"button sourced from actual watch QR name");
  JSONObject other=new JSONObject(code.substring(4)).put("app","com.example.notes").put("appName","笔记").put("name","读书笔记").put("type","notes.form");
  Schema notes=lib.importCode("QL1:"+other).schema;
  ok(AppPresentation.sendAction(notes).equals("发送读书笔记到手表"),"generic UI follows other app form name");
  ok(AppPresentation.sendAction(null).equals("发送表单到手表"),"generic no-schema fallback");
  ok(AppPresentation.target("笔记",notes.app,true).equals("当前应用 · 笔记\ncom.example.notes\n身份已配置"),"target identifies app and valid current identity");
  ok(AppPresentation.target("医疗急救卡",medical.app,false).endsWith("尚未配置应用身份"),"unconfigured app clearly labeled");
  FormLibrary restarted=new FormLibrary(lib.save());
  ok(AppState.preferred(restarted,notes.app,AppState.formKey(notes)).schema.app.equals(notes.app),"saved app picker resolves correct app");
  ok(!AppState.fingerprintKey(notes.app).equals(AppState.fingerprintKey(medical.app)),"each app identity independent");
  ok(!AppState.tokenKey("same watch",notes.app+"_key").equals(AppState.tokenKey("same watch",medical.app+"_key")),"each app credentials isolated");
  System.out.println("PASS "+passed+" app selection/UI label checks");
 }
}
