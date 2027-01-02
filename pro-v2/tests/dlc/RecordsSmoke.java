package com.quantstrato.quantumlink;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
import org.json.*;

public class RecordsSmoke {
    public static void main(String[] args) throws Exception {
        DlcRecords model = new DlcRecords(new JSONObject("{\"titleField\":\"title\",\"fields\":[{\"key\":\"title\",\"label\":\"Title\"}]}"));
        DlcRecords.State db = new DlcRecords.State("{}");
        JSONObject initial = model.edit(null,null,new JSONObject().put("title","one"),false);
        JSONObject local = model.edit(initial,null,new JSONObject().put("title","local"),false);
        JSONObject remote = new JSONObject(initial.toString()).put("watch",1)
                .put("data",new JSONObject().put("title","remote"));
        db.put(local); db.merge(model,remote); db.merge(model,remote);
        String id = initial.getString("id");
        if (db.conflicts.length()!=1 || db.collection(true).length()!=0) throw new AssertionError("conflict");
        JSONObject resolution=model.edit(local,remote,remote.getJSONObject("data"),false);
        if (DlcRecords.relation(resolution,remote)!=1 || DlcRecords.relation(resolution,local)!=1)
            throw new AssertionError("resolution");
        db.put(resolution); db.conflicts.remove(id);
        JSONObject tombstone=model.edit(resolution,null,new JSONObject(),true);
        db.merge(model,tombstone); db.merge(model,resolution);
        if(!new DlcRecords.State(db.encode()).rows.getJSONObject(id).getBoolean("deleted"))
            throw new AssertionError("resurrected revision");
        String body=remote.toString(); long h=DlcFeed.checksum(body);
        String r=String.format("%08x%08x%08x%08x",h,body.length(),1,1);
        List<JSONObject> frames=new ArrayList<>(); List<String> results=new ArrayList<>();
        DlcPull transfer=new DlcPull(new Handler(Looper.getMainLooper()),(x,c)->frames.add(x),
                "example.records",42,model::validate,results::add);
        transfer.start();
        JSONObject msg=new JSONObject().put("id",42).put("p","example.records").put("a",id).put("r",r);
        transfer.receive(new JSONObject(msg.toString()).put("t","qld_batch_begin").put("i",-1).put("n",1).put("h",h));
        transfer.receive(new JSONObject(msg.toString()).put("t","qld_batch_part").put("i",0).put("h",h)
                .put("s",Base64.getEncoder().encodeToString(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        transfer.receive(new JSONObject(msg.toString()).put("t","qld_batch_end").put("i",-2));
        if(!frames.get(frames.size()-1).optBoolean("ok"))throw new AssertionError("pull receipt");
        transfer.receive(new JSONObject(msg.toString()).put("t","qld_batch_pull_done").put("count",1).put("ok",true));
        if(results.size()!=1||!results.get(0).startsWith("读取完成"))throw new AssertionError(results);
        System.out.println("PASS: local edit, concurrent conflict, resolution, tombstones, and durable pull receipt");
    }
}
