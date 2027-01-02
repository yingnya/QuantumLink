package com.quantstrato.quantumlink;
import java.util.*;
import org.json.*;
public final class ProfileSmoke {
 static int passed;
 static void check(boolean cond,String label){if(!cond)throw new AssertionError(label);passed++;System.out.println("PASS "+label);}
 static String code(String bundle,String name,String type,String dir,int v)throws Exception{
  JSONObject j=new JSONObject().put("v",v).put("app",bundle).put("name",type).put("type",type)
       .put("fields",new JSONArray("[[\"body\",\"正文\",\"s\",100]]"));
  if(v>1)j.put("appName",name).put("direction",dir);
  if(v==4)j.put("dlc",new JSONArray().put(new JSONObject().put("id","quantstrato.memo").put("minVersion","1.0.0")));
  return "QL1:"+j;
 }
 public static void main(String[] argv)throws Exception{
  String bundle="com.quantstrato.textprobe";
  String memo=code(bundle,"备忘录","memo.link","receive",4),medical=code(bundle,"医疗","memo.link","receive",2);
  FormLibrary lib=new FormLibrary(new JSONArray().put(memo).toString());FormLibrary.Entry first=lib.get(0);
  check(first.profile.equals(bundle),"legacy raw pref keys preserve original profile");
  FormLibrary.Entry second=lib.importCode(medical),third=lib.importCode(code("com.demo.rss","RSS","memo.link","receive",4));
  check(lib.size()==3&&lib.profiles().size()==3&&lib.indexOf(first)==0,"same bundle/name collision retains both apps and distinct bundle");
  check(first.profile.equals(bundle)&&!first.profile.equals(second.profile)&&second.schema.app.equals(bundle),"local profiles distinct; raw wire identity unchanged");
  check(lib.get(0).code.equals(memo)&&lib.get(1).code.equals(medical),"prior QR content untouched");
  check(lib.sharedBundle(first.profile)&&lib.sharedBundle(second.profile)&&!lib.sharedBundle(third.profile),"shared wire bundle detection");
  check(!AppState.fingerprintKey(first.profile).equals(AppState.fingerprintKey(second.profile)),"independent fingerprint keys");
  check(!AppState.draftKey(first.profile,first.schema,"fp").equals(AppState.draftKey(second.profile,second.schema,"fp")),"drafts isolated for same type and signature");
  check(!AppState.syncKey(first.profile,"fp").equals(AppState.syncKey(second.profile,"fp")),"sync history scoped");
  check(lib.forProfile(first.profile).size()==1&&lib.forProfile(second.profile).size()==1,"incoming session accepts only selected profile declarations");
  check(lib.importCode(memo)==first&&lib.size()==3,"rescan exact QR idempotent");
  FormLibrary.Entry send=lib.importCode(code(bundle,"医疗","medical.send","send",2));
  check(send.profile.equals(second.profile)&&lib.profiles().size()==3&&lib.size()==4,"same declared app groups directions");
  FormLibrary restored=new FormLibrary(lib.save());check(restored.size()==4&&restored.profiles().equals(lib.profiles()),"restart preserves all profile IDs");
  FormLibrary.Entry rfirst=AppState.preferred(restored,first.profile,""),rsecond=AppState.preferred(restored,second.profile,"");
  check(rfirst.code.equals(memo)&&rsecond.code.equals(medical),"selection resolves independent exact profile");
  check(AppState.displayName(restored,first.profile,"").equals("备忘录")&&AppState.displayName(restored,second.profile,"").equals("医疗"),"cards name not overwritten");
  try{restored.replacement(rfirst,medical);throw new AssertionError("cross-profile replacement");}catch(JSONException expected){check(true,"cross-profile update rejected");}
  String update=code(bundle,"备忘录","memo.new","receive",4);
  FormLibrary staged=restored.replacement(rfirst,update);
  check(staged.get(0).profile.equals(first.profile)&&staged.get(1).code.equals(medical)&&restored.get(0).code.equals(memo),"staged update isolates target");
  try{restored.importCode(code(bundle,"","legacy.form","receive",1));throw new AssertionError("ambiguous legacy");}catch(JSONException expected){check(true,"ambiguous legacy descriptor fails closed");}
  restored.remove(rfirst);FormLibrary removed=new FormLibrary(restored.save());
  FormLibrary.Entry newApp=removed.importCode(code(bundle,"RSS腕表","memo.link","receive",4));
  check(!newApp.profile.equals(first.profile)&&!newApp.profile.equals(second.profile),"deleted profile key never assigned to new app");
  FormLibrary.Entry readded=removed.importCode(memo);check(readded.profile.equals(first.profile),"re-add same identity retains original data");
  FormLibrary many=new FormLibrary("[]");for(int i=0;i<16;i++)many.importCode(code("com.demo.app"+i,"App "+i,"demo.link","receive",2));
  check(many.profiles().size()==16&&new FormLibrary(many.save()).size()==16,"supports >5 applications after restart");
  JSONObject unrecognized=new JSONObject().put("future",true);
  String future="QL1:"+new JSONObject().put("v",99);
  FormLibrary migration=new FormLibrary(new JSONArray().put(memo).put(medical).put(future).put(unrecognized).toString(),
      app->"医疗");
  check(AppState.preferred(migration,bundle,"").code.equals(medical),"migration uses prior saved appName as raw-key anchor");
  JSONArray opaque=new JSONObject(migration.save()).getJSONArray("opaque");
  check(opaque.length()==2&&opaque.getString(0).equals(future)&&opaque.getJSONObject(1).getBoolean("future"),"public 1.1.6 unknown descriptors retained");
  check(new JSONObject(new FormLibrary(migration.save()).save()).getJSONArray("opaque").toString().equals(opaque.toString()),"unknown descriptors retained after restart");
  String unknownCatalog="{\"version\":99,\"future\":true}";
  FormLibrary unreadable=new FormLibrary(unknownCatalog);
  try{unreadable.importCode(memo);throw new AssertionError("unknown catalog overwritten");}catch(JSONException expected){check(unreadable.save().equals(unknownCatalog),"unreadable future catalogue preserved verbatim");}
  // A real MessageParts/Incoming receipt for profile B must not be accepted into A.
  java.util.List<JSONObject> frames=MessageParts.split(new JSONObject().put("t","medical.send").put("id",17).put("data",new JSONObject().put("body","乙")));
  final int[] accepted={0};
  Incoming incomingA=new Incoming(lib.forProfile(first.profile),bundle,(peer,sch,msg)->{accepted[0]++;return true;});
  Incoming incomingB=new Incoming(lib.forProfile(second.profile),bundle,(peer,sch,msg)->{accepted[0]++;return true;});
  JSONObject ack=null;for(JSONObject f:frames)ack=incomingA.receive(f,100);
  check(ack!=null&&!ack.getBoolean("ok")&&accepted[0]==0,"wrong selected profile incoming protocol rejected");
  for(JSONObject f:frames)ack=incomingB.receive(f,101);
  check(ack!=null&&ack.getBoolean("ok")&&accepted[0]==1,"right selected profile incoming protocol accepted");
  System.out.println("PASS "+passed+" multi-profile checks");
 }
}
