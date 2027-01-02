package com.quantstrato.quantumlink;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.*;
import com.google.zxing.*;
import com.google.zxing.common.*;

public final class ElasticFormSmoke {
 static int passed;
 static void ok(boolean b,String name){if(!b)throw new AssertionError(name);passed++;System.out.println("PASS "+name);}
 interface Try{void run()throws Exception;}
 static void rejected(Try t,String name)throws Exception{try{t.run();throw new AssertionError(name);}catch(JSONException e){ok(true,name);}}
 static int bytes(String s){return s.getBytes(StandardCharsets.UTF_8).length;}
 static JSONObject descriptor(String app,String direction,int n,int maxField,Integer cap)throws Exception{
   JSONObject j=new JSONObject().put("v",2).put("app",app).put("appName","Demo").put("name","Form").put("direction",direction).put("type","record.test");
   JSONArray fs=new JSONArray();for(int i=0;i<n;i++)fs.put(new JSONArray().put("f"+i).put("F").put("s").put(maxField));
   j.put("fields",fs);if(cap!=null)j.put("maxBytes",cap);return j;
 }
 static Map<String,Object> inputs(int n,int size){Map<String,Object> v=new LinkedHashMap<>();for(int i=0;i<n;i++)v.put("f"+i,"汉".repeat(size));return v;}
 static String qr(String code)throws Exception{
   Map<EncodeHintType,Object> hints=new HashMap<>();hints.put(EncodeHintType.CHARACTER_SET,"UTF-8");
   BitMatrix bits=new MultiFormatWriter().encode(code,BarcodeFormat.QR_CODE,454,454,hints);
   int w=bits.getWidth(),h=bits.getHeight();int[] pixels=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=bits.get(x,y)?0xff000000:0xffffffff;
   return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w,h,pixels)))).getText();
 }
 public static void main(String[] args)throws Exception{
   String app="com.example.pro";
   Schema one=Schema.parse("QL1:"+descriptor(app,"receive",1,500,2048));
   JSONObject a=one.encode(123,inputs(1,500));System.out.println("MEASURE one500 Chinese "+bytes(a.toString())+"B "+MessageParts.split(a,one.maxBodyBytes).size()+" chunks");
   ok(bytes(a.toString())>1500 && bytes(a.toString())<=2048,"one field 500 Chinese allowed");
   Schema eight=Schema.parse("QL1:"+descriptor(app,"receive",8,500,2048));
   JSONObject b=eight.encode(123,inputs(8,30));System.out.println("MEASURE eight30 Chinese "+bytes(b.toString())+"B "+MessageParts.split(b,eight.maxBodyBytes).size()+" chunks");
   ok(bytes(b.toString())<2048,"8 declared 500 each but actual 30 Chinese allowed");
   rejected(()->eight.encode(123,inputs(8,500)),"8x500 Chinese rejected by total JSON byte cap");
   Schema legacy=Schema.parse("QL1:"+descriptor(app,"receive",1,500,null));
   ok(legacy.maxBodyBytes==900,"old peer max default 900");
   rejected(()->legacy.encode(123,inputs(1,500)),"legacy never receives oversize");
   rejected(()->Schema.parse("QL1:"+descriptor(app,"receive",1,500,2049)),"invalid advertised capacity");
   rejected(()->Schema.parse("QL1:"+descriptor(app,"receive",1,2049,2048)),"invalid per-field maximum");
   JSONObject d=descriptor(app,"receive",15,500,2048);
   JSONArray fields=d.getJSONArray("fields");
   int delta=625-bytes("QL1:"+d);
   for(int i=0;i<fields.length()&&delta>0;i++){int add=Math.min(delta,23);fields.getJSONArray(i).put(1,"F"+"x".repeat(add));delta-=add;}
   String joined="QL1:"+d;
   ok(bytes(joined)==625&&Schema.parse(joined).fields.size()==15,"exact 625-byte fifteen-field descriptor");
   String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(joined.getBytes(StandardCharsets.UTF_8)),0,8);
   QrParts scan=new QrParts();String restored=null;
   for(int i=4;i>=0;i--){String frame="QLP1:"+digest+":"+(i+1)+":5:"+joined.substring(i*125,(i+1)*125);ok(bytes(frame)==151,"QR "+(i+1)+": 125B payload/151B encoded");String actual=qr(frame);ok(actual.equals(frame),"actual ZXing QR encode/decode "+(i+1));restored=scan.add(actual);}
   ok(joined.equals(restored),"5 full QR frames reconstruct exact 625B");
   rejected(()->scan.add("QLP1:"+digest+":1:6:x"),"sixth QR rejected");
   rejected(()->scan.add("QLP1:"+digest+":1:5:"+"x".repeat(126)),"126-byte QR fragment rejected");
   rejected(()->Schema.parse("QL1:"+descriptor(app,"receive",16,500,2048)),"16 fields rejected");
   // Verify worst-case UTF-8 chunking at the negotiated upper edge, no partial apply.
   Schema receive=Schema.parse("QL1:"+descriptor(app,"send",1,2048,2048));
   JSONObject msg=receive.encode(456,inputs(1,660));
   List<JSONObject> parts=MessageParts.split(msg,receive.maxBodyBytes);
   ok(parts.size()<=17 && parts.size()>8,"large Unicode message splits safely within new fragment count");
   FormLibrary lib=new FormLibrary("[]");lib.importCode("QL1:"+descriptor(app,"send",1,2048,2048));
   int[] saved={0};Incoming incoming=new Incoming(lib,app,(p,s,m)->{saved[0]++;return m.getJSONObject("data").getString("f0").length()==660;});
   for(int i=0;i<parts.size();i++){JSONObject ack=incoming.receive(parts.get(i),1000+i);ok(ack.getBoolean("ok"),"extended receipt "+i);if(i<parts.size()-1)ok(saved[0]==0,"no incomplete record applied "+i);}
   ok(saved[0]==1&&incoming.receive(parts.get(parts.size()-1),2000).getBoolean("ok")&&saved[0]==1,"complete extended record committed once");
   FormLibrary old=new FormLibrary("[]");old.importCode("QL1:"+descriptor(app,"send",1,2048,null));
   int[] legacySaves={0};Incoming oldIncoming=new Incoming(old,app,(p,s,m)->{legacySaves[0]++;return true;});
   JSONObject last=null;for(JSONObject f:parts)last=oldIncoming.receive(f,1000);
   ok(last!=null&&!last.getBoolean("ok")&&legacySaves[0]==0,"nonadvertised receiver rejects extended message without partial save");
   System.out.println("PASS "+passed+" elastic checks");
 }
}
