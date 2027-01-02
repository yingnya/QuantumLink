package com.quantstrato.quantumlink;

import android.os.Handler;
import android.os.Looper;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

public final class SyncSmoke {
    public static void main(String[] args) throws Exception {
        String protocol = "example.records.v1";
        JSONObject item = new JSONObject().put("id", DlcFeed.hash("record1")).put("body", "学习📦".repeat(140));
        JSONArray records = new JSONArray().put(item);
        List<JSONObject> sent = new ArrayList<>();
        List<String> results = new ArrayList<>();
        DlcSync sync = new DlcSync(new Handler(Looper.getMainLooper()), (frame, callback) -> sent.add(frame),
                results::add, records, 15, protocol);
        sync.start();
        JSONObject first = sent.get(0);
        if (first.getInt("n") < 2) throw new AssertionError("test requires multiple parts");
        sync.receive(ack(first).put("p", "wrong").put("next",1));
        if (sent.size() != 1) throw new AssertionError("accepted different protocol");
        sync.receive(ack(first).put("next",1));
        int index = 1;
        while (true) {
            JSONObject frame = sent.get(sent.size()-1);
            if (frame.getString("t").equals("qld_batch_end")) {
                if (!results.isEmpty()) throw new AssertionError("completed before final receipt");
                sync.receive(ack(frame)); break;
            }
            if (frame.getInt("i") != index++ || frame.toString().getBytes(StandardCharsets.UTF_8).length > 900)
                throw new AssertionError("fragment");
            sync.receive(ack(frame));
        }
        if (results.size() != 1 || !results.get(0).startsWith("同步完成"))
            throw new AssertionError(results.toString());
        System.out.println("PASS: generic batch protocol, resumed offset, wire limit and final receipt");
    }

    private static JSONObject ack(JSONObject frame) throws JSONException {
        return new JSONObject(frame.toString()).put("t","qld_batch_ack").put("ok",true);
    }
}
