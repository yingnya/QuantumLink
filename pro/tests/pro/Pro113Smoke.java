package com.quantstrato.quantumlink;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
public final class Pro113Smoke {
 static int passed;
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);passed++;System.out.println("PASS "+s);}
 interface Try{void run()throws Exception;}
 static void reject(Try t,String s)throws Exception{try{t.run();throw new AssertionError(s);}catch(Exception e){ok(true,s);}}
 static String code()throws Exception{
  JSONObject c=new JSONObject(Files.readString(Path.of("tests/medical/medical-card-14-catalog.json")));
  QrParts scan=new QrParts();String code=null;JSONArray frames=c.getJSONArray("frames");
  for(int i=0;i<frames.length();i++)code=scan.add(frames.getString(i));return code;
 }
 public static void main(String[] args)throws Exception{
  String oldCode=code();FormLibrary lib=new FormLibrary("[]");FormLibrary.Entry entry=lib.importCode(oldCode);Schema s=entry.schema;
  FormPull pull=new FormPull(s,9876);
  JSONObject request=pull.request();ok(request.getLong("id")==9876&&request.getString("app").equals(s.app)&&request.getString("type").equals("medical.card")&&request.getString("t").equals("ql_form_get"),"exact read-only request");
  JSONArray actual=new JSONArray(Files.readString(Path.of("tests/medical/medical-pull-watch-frames.json")));
  ok(actual.length()==9,"actual compiled Watch 9 frames");
  JSONObject first=actual.getJSONObject(0);
  JSONObject wrong=new JSONObject(first.toString()).put("id",9877);
  ok(!pull.matches(wrong)&&pull.receive(wrong,1)==null&&pull.pending(),"wrong request rejected");
  ok(!pull.receive(actual.getJSONObject(1),2).getBoolean("ok"),"out of order rejected");
  for(int i=0;i<actual.length();i++){
   JSONObject f=actual.getJSONObject(i);JSONObject ack=pull.receive(f,100+i);
   ok(ack.getBoolean("ok")&&ack.getInt("i")==i&&ack.getLong("id")==9876,"matching Watch frame ACK "+i);
   if(i<actual.length()-1)ok(pull.take()==null&&pull.pending(),"no partial form delivery "+i);
  }
  JSONObject snap=pull.take();ok(snap.length()==14&&snap.getString("selfphone").equals("012345678901234567890123"),"all 14 fields restored from actual persisted Watch snapshot");
  ok(pull.receive(actual.getJSONObject(8),105).getBoolean("ok")&&pull.take()==null&&!pull.pending(),"duplicate last ACK no repeat overwrite dialog");
  FormPull cancelled=new FormPull(s,9876);cancelled.cancel();
  JSONObject last=null;for(int i=0;i<actual.length();i++)last=cancelled.receive(actual.getJSONObject(i),100+i);
  ok(!last.getBoolean("ok")&&cancelled.take()==null,"cancelled snapshot cannot apply");
  FormPull mismatch=new FormPull(s,9876);
  String changed=first.getString("s").replace("medical.card","invalid.form");
  mismatch.receive(new JSONObject(first.toString()).put("s",changed),100);
  for(int i=1;i<actual.length();i++)last=mismatch.receive(actual.getJSONObject(i),100+i);
  ok(!last.getBoolean("ok")&&mismatch.take()==null,"wrong response type rejected");
  JSONObject updated=new JSONObject(oldCode.substring(4));updated.put("name","急救卡3");updated.getJSONArray("fields").getJSONArray(0).put(3,20);
  FormLibrary staged=lib.replacement(entry,"QL1:"+updated);
  ok(staged.get(0).schema.name.equals("急救卡3")&&lib.get(0)==entry,"staging update does not mutate current library");
  reject(()->lib.replacement(entry,"QL1:"+new JSONObject(updated.toString()).put("app","com.example.wrong")),"mismatched bundle rejected");
  Map<String,Object> v=new LinkedHashMap<>();for(Schema.Field f:s.fields)v.put(f.key,snap.get(f.key));
  ok(AppState.compatible(s,staged.get(0).schema,v).size()==14,"compatible existing fields preserved");
  updated.getJSONArray("fields").getJSONArray(0).put(3,2);FormLibrary shrink=lib.replacement(entry,"QL1:"+updated);
  ok(!AppState.compatible(s,shrink.get(0).schema,v).containsKey("name"),"incompatible shortened string not truncated");
  ok(AppState.partial(shrink.get(0).schema,new JSONObject(v).toString()).size()==13,"compatible partial draft restores without inventing values");
  JSONObject rel=new JSONObject().put("tag_name","v1.1.4").put("draft",false).put("prerelease",false).put("assets",new JSONArray());
  ok(GithubUpdate.parse(rel.toString(),"1.1.3").state==GithubUpdate.State.NO_RELEASE,"source-only release no Pro APK");
  String asset="QuantumLink-Pro-Android-v1.1.4-linkpro.apk";
  rel.getJSONArray("assets").put(new JSONObject().put("name",asset).put("browser_download_url",GithubUpdate.REPO+"/releases/download/v1.1.4/"+asset));
  ok(GithubUpdate.parse(rel.toString(),"1.1.3").state==GithubUpdate.State.NEWER,"official release exact Pro Android APK");
  ok(GithubUpdate.parse(rel.toString(),"1.1.4").state==GithubUpdate.State.CURRENT,"same version");
  ok(GithubUpdate.parse(rel.toString(),"1.2.0").state==GithubUpdate.State.CURRENT,"no downgrade");
  rel.getJSONArray("assets").getJSONObject(0).put("browser_download_url","https://example.com/"+asset);
  ok(GithubUpdate.parse(rel.toString(),"1.1.3").state==GithubUpdate.State.NO_RELEASE,"wrong host ignored");
  ok(GithubUpdate.parse("oops","1.1.3").state==GithubUpdate.State.UNAVAILABLE,"malformed release");
  if(args.length>=2){
   HapIdentity hap;try(InputStream in=Files.newInputStream(Path.of(args[0]))){hap=HapIdentity.read(in);}
   ok(hap.app.equals(s.app)&&new PeerIdentity(hap.app,hap.fingerprint).app.equals(s.app),"actual personally installed signed test HAP matches descriptor");
   ok(HapIdentity.manual(hap.fingerprint).fingerprint.equals(hap.fingerprint),"validated manual actual signing identity");
   reject(()->new PeerIdentity("com.example.wrong",hap.fingerprint),"app mismatch");
   reject(()->HapIdentity.read(Files.newInputStream(Path.of(args[1]))),"unsigned HAP rejected");
   byte[] corrupt=Files.readAllBytes(Path.of(args[0]));corrupt[123]^=1;
   reject(()->HapIdentity.read(new ByteArrayInputStream(corrupt)),"tampered HAP rejected");
  }
  System.out.println("PASS "+passed+" new app update/read/identity checks");
 }
}
