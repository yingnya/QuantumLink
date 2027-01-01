package com.quantstrato.quantumlink;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

public final class MedicalCardSmoke {
  static int passed;
  static void ok(boolean b,String name){ if(!b)throw new AssertionError(name); passed++;System.out.println("PASS "+name); }
  interface Try {void run()throws Exception;}
  static void rejected(Try test,String name)throws Exception{
    try{test.run();throw new AssertionError("Accepted: "+name);}catch(JSONException expected){ok(true,name);}
  }
  static int bytes(String s){return s.getBytes(StandardCharsets.UTF_8).length;}
  public static void main(String[] args)throws Exception{
    JSONObject catalog=new JSONObject(Files.readString(Path.of(args[0])));
    JSONArray frames=catalog.getJSONArray("frames"); QrParts qr=new QrParts();
    String joined=null;
    for (int i=frames.length()-1;i>=0;i--){
      String code=frames.getString(i);
      String x=qr.add(code);
      if(i>0){ok(x==null,"no complete descriptor before last QR"+i);ok(qr.add(code)==null,"duplicate QR ignored"+i);}
      else joined=x;
    }
    ok(joined!=null && !qr.pending() && joined.startsWith("QL1:") && bytes(joined)==611,"exact watch 611 B/5 QR descriptor");
    FormLibrary library=new FormLibrary("[]");
    FormLibrary.Entry entry=library.importCode(joined);
    Schema schema=entry.schema;
    ok(schema.type.equals("medical.card")&&schema.fields.size()==13&&schema.maxBodyBytes==1200&&schema.app.equals("com.quantstrato.textprobe"),"single 13-field MedicalID schema");
    ok(library.size()==1&&library.importCode(joined)==entry&&new FormLibrary(library.save()).size()==1,"single saved form, dedup and restore");
    Map<String,Object> blank=new LinkedHashMap<>();
    for(Schema.Field f:schema.fields)blank.put(f.key,"");
    JSONObject empty=schema.encode(123,blank);
    ok(empty.getJSONObject("data").length()==13&&empty.getJSONObject("data").getString("name").isEmpty(),"all keys required but explicit blanks valid");
    Map<String,Object> bad=new LinkedHashMap<>(blank);bad.remove("notes");
    rejected(()->schema.encode(123,bad),"missing key rejected");
    bad.put("fake","");rejected(()->schema.encode(123,bad),"unknown key cannot replace actual key");
    Map<String,Object> invalid=new LinkedHashMap<>(blank);invalid.put("sex","未知");
    rejected(()->schema.encode(123,invalid),"invalid sex rejected");
    invalid.put("sex","女");invalid.put("blood","C+");rejected(()->schema.encode(123,invalid),"invalid blood rejected");
    invalid.put("blood","A+");invalid.put("notes","测".repeat(41));rejected(()->schema.encode(123,invalid),"field length cap enforced");
    Map<String,Object> values=new LinkedHashMap<>();
    for(Schema.Field f:schema.fields)values.put(f.key,"测".repeat(f.limit));
    values.put("sex","女");values.put("blood","AB+");
    JSONObject whole=schema.encode(456,values); List<JSONObject> parts=MessageParts.split(whole,schema.maxBodyBytes);
    ok(bytes(whole.toString())>900&&bytes(whole.toString())<=1200&&parts.size()>8&&parts.size()<=10,"max-size complete form uses extended cap");
    StringBuilder reconstructed=new StringBuilder();
    for(int i=0;i<parts.size();i++){
      JSONObject f=parts.get(i);ok(f.getLong("id")==456&&f.getInt("i")==i&&f.getInt("n")==parts.size()&&bytes(f.getString("s"))<=128,"same id and sequenced bounded part "+i);
      reconstructed.append(f.getString("s"));
    }
    ok(whole.toString().equals(reconstructed.toString()),"one full JSON body reconstructs byte-for-byte");
    JSONObject legacy=new JSONObject(whole.toString()).put("t","memo.create");
    rejected(()->MessageParts.split(legacy),"old type stays 900-byte limit");
    JSONObject oversized=new JSONObject(whole.toString()).put("data",new JSONObject().put("notes","测".repeat(500)));
    rejected(()->MessageParts.split(oversized,schema.maxBodyBytes),"medical 1200-byte bound");
    JSONObject sixteen=new JSONObject(joined.substring(4));JSONArray rows=sixteen.getJSONArray("fields");
    rows.put(new JSONArray().put("extra1").put("额外1").put("s").put(5));rows.put(new JSONArray().put("extra2").put("额外2").put("s").put(5));
    ok(Schema.parse("QL1:"+sixteen).fields.size()==15,"max15 fields accepted");
    rows.put(new JSONArray().put("extra3").put("额外3").put("s").put(5));
    rejected(()->Schema.parse("QL1:"+sixteen),"16 fields rejected");
    String legacyCode="QL1:{\"v\":1,\"app\":\"com.example.memo\",\"name\":\"备忘\",\"type\":\"memo.create\",\"fields\":[[\"text\",\"正文\",\"s\",20]]}";
    rejected(()->Schema.parse(legacyCode).encode(123,Collections.singletonMap("text","")),"legacy required string unchanged");
    List<JSONObject> sent=new ArrayList<>();List<String> status=new ArrayList<>();
    Transfer transfer=new Transfer((f,done)->{sent.add(f);done.accept(null);},status::add);
    transfer.start(whole,schema.maxBodyBytes);
    ok(sent.size()==1&&transfer.active(),"one click starts one stop-wait submission");
    transfer.receive(new JSONObject().put("t","ql_part_ack").put("id",457).put("i",0).put("ok",true));
    ok(sent.size()==1&&transfer.active(),"wrong id ACK ignored");
    for(int i=0;i<parts.size();i++){
      ok(sent.size()==i+1&&transfer.active(),"only next piece sent after prior receipt "+i);
      if(i<parts.size()-1)ok(!status.contains("手表已确认收到"),"not complete until final receipt "+i);
      transfer.receive(new JSONObject().put("t","ql_part_ack").put("id",456).put("i",i).put("ok",true));
    }
    ok(!transfer.active()&&status.get(status.size()-1).equals("手表已确认收到"),"one complete submission after final ACK");
    // Write synthetic full-body frames for the actual companion watch host test.
    JSONArray output=new JSONArray();for(JSONObject f:sent)output.put(f);
    Files.writeString(Path.of(args[1]),output.toString(),StandardCharsets.UTF_8);
    System.out.println("PASS "+passed+" MedicalCard checks; synthetic body bytes="+bytes(whole.toString())+", parts="+parts.size());
  }
}
