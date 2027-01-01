package com.quantstrato.quantumlink;
import java.util.*;
import org.json.*;
public final class Catalog116Smoke {
 static int n;
 static void ok(boolean test,String msg){if(!test)throw new AssertionError(msg);n++;System.out.println("PASS "+msg);}
 static String code(String app,String name,String dir,String type)throws Exception{
  return "QL1:"+new JSONObject().put("v",2).put("app",app).put("appName",name).put("name","Form").put("direction",dir).put("type",type).put("fields",new JSONArray().put(new JSONArray().put("body").put("正文").put("s").put(50)));
 }
 static void conflict(FormLibrary l,String c,String name)throws Exception{
  String before=l.save();try{l.importCode(c,name);throw new AssertionError("same bundle silently overwrites");}
  catch(JSONException e){ok(e.getMessage().contains("同一手表不能同时安装")&&l.save().equals(before),"conflict rejected before mutation");}
 }
 public static void main(String[] args)throws Exception{
  String a="com.example.a",b="com.example.b";
  String ca=code(a,"A","receive","same.form"),cb=code(b,"B","receive","same.form");
  String fake=code(a,"B","receive","same.form"),different=code(a,"B","send","other.form");
  FormLibrary l=new FormLibrary("[]");l.importCode(ca);l.importCode(cb);
  ok(l.size()==2&&AppState.preferred(l,a,"")!=null&&AppState.preferred(l,b,"")!=null,"distinct packages same protocol coexist");
  conflict(l,fake,"A");conflict(l,different,"A");
  l.importCode(code(a,"A","send","other.form"),"A");
  l.importCode(code(a,"A","receive","same.form").replace("Form","Changed"),"A");
  ok(l.size()==3&&AppState.displayName(l,a,"").equals("A")&&AppState.preferred(l,b,"").code.equals(cb),"same name merges new direction and same key updates without touching B");
  FormLibrary restart=new FormLibrary(l.save());
  ok(restart.size()==3&&AppState.preferred(restart,b,"").code.equals(cb),"restart preserves both cards");
  String fpA=a+"_publicA",fpB=b+"_publicB";
  Map<String,String> prefs=new HashMap<>();
  prefs.put(AppState.fingerprintKey(a),fpA);prefs.put(AppState.fingerprintKey(b),fpB);
  prefs.put(AppState.draftKey(Schema.parse(ca),fpA),"draftA");prefs.put(AppState.draftKey(Schema.parse(cb),fpB),"draftB");
  conflict(restart,fake,"A");
  ok(prefs.get(AppState.fingerprintKey(a)).equals(fpA)&&prefs.get(AppState.fingerprintKey(b)).equals(fpB),"rejected import leaves fingerprints");
  FormLibrary staged=restart.replacement(restart.get(0),fake);
  ok(restart.get(0).schema.appName.equals("A")&&staged.get(0).schema.appName.equals("B")&&staged.size()==3,"explicit staged update only, cancel preserves current");
  ok(staged.importCode(code(a,"B","receive","new.form"),"B").schema.appName.equals("B"),"confirmed app rename accepts additional new-name protocol");
  staged.remove(AppState.preferred(staged,b,""));
  ok(staged.size()==3&&AppState.preferred(staged,a,"")!=null&&prefs.size()==4,"delete B does not alter A or persisted credentials/drafts");
  // Unknown future descriptor treated as opaque data: not in visible catalog, not deleted.
  String future=ca.replace("\"v\":2","\"v\":99");
  FormLibrary opaque=new FormLibrary(new JSONArray().put(future).put(ca).toString());
  ok(opaque.size()==1&&opaque.get(0).schema.app.equals(a),"unknown future descriptor not displayed");
  opaque.importCode(cb);
  ok(new JSONArray(opaque.save()).getString(2).equals(future),"ordinary save keeps exact unknown descriptor");
  FormLibrary next=opaque.replacement(opaque.get(0),ca.replace("Form","Changed"));
  ok(new JSONArray(next.save()).getString(2).equals(future),"atomic replacement also keeps unknown descriptor");
  FormLibrary loaded=new FormLibrary(next.save());
  ok(loaded.size()==2&&new JSONArray(loaded.save()).getString(2).equals(future),"unknown preserved across restart");
  FormLibrary unreadable=new FormLibrary("future catalog");try{unreadable.importCode(cb);throw new AssertionError("invalid directory overwritten");}catch(JSONException expected){}
  ok(unreadable.save().equals("future catalog"),"unreadable original catalog not overwritten");
  FormLibrary many=new FormLibrary("[]");
  for(int i=0;i<FormLibrary.LIMIT;i++)many.importCode(code("com.example.app"+i,"App"+i,"receive","same.form"));
  ok(new FormLibrary(many.save()).size()==64,"64 different applications/1 protocol each survive restart");
  String old=many.save();try{many.importCode(cb);throw new AssertionError("overflow");}catch(JSONException expected){}
  ok(many.save().equals(old),"65th protocol rejected without eviction");
  System.out.println("PASS "+n+" catalog protection checks");
 }
}
