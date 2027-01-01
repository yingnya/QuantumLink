package com.quantstrato.quantumlink;
import java.util.*;
import org.json.*;

public final class AppStateSmoke {
 static int passed;
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);passed++;System.out.println("PASS "+s);}
 static String schema(String app,String direction,String type)throws Exception {return "QL1:"+new JSONObject().put("v",2).put("app",app).put("appName",app).put("name","Form").put("direction",direction).put("type",type).put("fields",new JSONArray().put(new JSONArray().put("body").put("正文").put("s").put(50)));}
 public static void main(String[] args)throws Exception{
   String a="com.example.a",b="com.example.b";
   String fpA=a+"_public-A",fpB=b+"_public-B",fpA2=a+"_public-new";
   FormLibrary l=new FormLibrary("[]");
   FormLibrary.Entry as=l.importCode(schema(a,"send","same.form")),ar=l.importCode(schema(a,"receive","same.form")),br=l.importCode(schema(b,"receive","same.form"));
   Map<String,String> prefs=new HashMap<>();
   prefs.put(AppState.fingerprintKey(a),fpA);prefs.put(AppState.fingerprintKey(b),fpB);
   prefs.put(AppState.selectedKey(a),AppState.formKey(as.schema));prefs.put(AppState.selectedKey(b),AppState.formKey(br.schema));
   prefs.put(AppState.draftKey(ar.schema,fpA),new JSONObject().put("body","甲").toString());
   prefs.put(AppState.draftKey(br.schema,fpB),new JSONObject().put("body","乙").toString());
   FormLibrary restarted=new FormLibrary(l.save());
   ok(restarted.size()==3,"old catalog schema/directions retained after restart");
   ok(AppState.preferred(restarted,a,prefs.get(AppState.selectedKey(a))).schema.direction.equals("send"),"app A restores last chosen direction");
   ok(AppState.preferred(restarted,b,prefs.get(AppState.selectedKey(b))).schema.app.equals(b),"app B respects exact bundle");
   ok(AppState.preferred(restarted,a,"").schema.direction.equals("receive"),"legacy fallback selects receiving form");
   ok("甲".equals(AppState.restore(ar.schema,prefs.get(AppState.draftKey(ar.schema,fpA))).get("body")),"app A draft restored");
   ok("乙".equals(AppState.restore(br.schema,prefs.get(AppState.draftKey(br.schema,fpB))).get("body")),"app B draft restored");
   ok(!AppState.draftKey(ar.schema,fpA).equals(AppState.draftKey(br.schema,fpB))&&!AppState.draftKey(ar.schema,fpA).equals(AppState.draftKey(ar.schema,fpA2)),"draft key isolates app and changed signature");
   ok(AppState.restore(ar.schema,prefs.getOrDefault(AppState.draftKey(ar.schema,fpA2),"{}")).isEmpty(),"new signer cannot silently restore old draft");
   prefs.remove(AppState.draftKey(ar.schema,fpA));
   ok(prefs.containsKey(AppState.draftKey(br.schema,fpB))&&prefs.get(AppState.fingerprintKey(a)).equals(fpA),"clear one draft never removes another or fingerprints");
   String ta=AppState.tokenKey("watch",fpA),tb=AppState.tokenKey("watch",fpB),ta2=AppState.tokenKey("watch",fpA2);
   ok(!ta.equals(tb)&&!ta.equals(ta2)&&!ta.equals(AppState.tokenKey("other",fpA))&&!ta.equals("token_watch"),"token isolation by signer/app/device, no unsafe legacy fallback");
   prefs.put(ta,"testA");prefs.put(tb,"testB");prefs.remove(ta);
   ok(prefs.get(tb).equals("testB"),"clear current token preserves other app");
   System.out.println("PASS "+passed+" app-state checks");
 }
}
