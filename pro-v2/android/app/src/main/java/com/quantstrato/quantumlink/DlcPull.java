package com.quantstrato.quantumlink;

import android.os.Handler;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

final class DlcPull {
    interface Save { void record(JSONObject row) throws Exception; }
    private final Handler handler;
    private final DlcSync.Transport transport;
    private final String protocol;
    private final long id;
    private final Save save;
    private final Consumer<String> completion;
    private final Runnable timeout = () -> interrupt("读取超时，已保存的记录可离线查看");
    private final Set<String> saved = new HashSet<>();
    private final List<String> parts = new ArrayList<>();
    private String record = "", revision = "";
    private int total;
    private long checksum;
    private boolean done;

    DlcPull(Handler handler, DlcSync.Transport transport, String protocol, long id,
            Save save, Consumer<String> completion) {
        this.handler=handler; this.transport=transport; this.protocol=protocol; this.id=id;
        this.save=save; this.completion=completion;
    }

    void start() throws JSONException {
        arm();
        send(new JSONObject().put("t","qld_batch_pull").put("p",protocol).put("id",id));
    }
    private void arm() { handler.removeCallbacks(timeout); handler.postDelayed(timeout, 20000); }
    private void send(JSONObject frame) {
        try { transport.send(frame, error -> {}); }
        catch (RuntimeException e) { finish("连接已断开"); }
    }
    void receive(JSONObject frame) {
        if (done || frame.optLong("id",-1)!=id || !protocol.equals(frame.optString("p"))) return;
        String type=frame.optString("t");
        if ("qld_batch_pull_done".equals(type)) {
            finish(frame.optBoolean("ok") && frame.optInt("count",-1)==saved.size()
                    ? "读取完成 · " + saved.size() + " 条" : "读取未完成，已确认记录保留");
            return;
        }
        String a=frame.optString("a"), r=frame.optString("r");
        if (!a.matches("[0-9a-f]{32}") || !r.matches("[0-9a-f]{32}")) return;
        int index=frame.optInt("i",-9);
        try {
            JSONObject ack=new JSONObject().put("t","qld_batch_ack").put("id",id)
                    .put("a",a).put("r",r).put("p",protocol).put("i",index).put("ok",false);
            if ("qld_batch_begin".equals(type) && index==-1) {
                int count=frame.getInt("n"); long hash=frame.getLong("h");
                if (count>=1 && count<=10 && hash>=0 && hash<=0xffffffffL) {
                    if (!a.equals(record) || !r.equals(revision)) {
                        record=a; revision=r; total=count; checksum=hash; parts.clear();
                    }
                    if (count==total && hash==checksum)
                        ack.put("ok",true).put("next",parts.size()).put("done",saved.contains(a+r));
                }
            } else if (a.equals(record) && r.equals(revision)) {
                if ("qld_batch_part".equals(type) && index>=0 && index<total && index<=parts.size()) {
                    String encoded=frame.getString("s");
                    if (encoded.length()<=480) {
                        byte[] bytes=android.util.Base64.decode(encoded,android.util.Base64.NO_WRAP);
                        String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                        if (bytes.length>0 && bytes.length<=360 && DlcFeed.checksum(text)==frame.optLong("h",-1)) {
                            if (index==parts.size()) parts.add(text);
                            ack.put("ok",parts.get(index).equals(text));
                        }
                    }
                } else if ("qld_batch_end".equals(type) && index==-2 && parts.size()==total) {
                    if (!saved.contains(a+r)) {
                        StringBuilder full=new StringBuilder();
                        for (String part:parts) full.append(part);
                        String body=full.toString();
                        JSONObject row=new JSONObject(body);
                        if (!a.equals(row.optString("id")) || checksum!=DlcFeed.checksum(body)
                                || !r.equals(String.format(Locale.ROOT,"%08x%08x%08x%08x",
                                  checksum, body.length(), row.optInt("phone",-1), row.optInt("watch",-1)))) throw new JSONException("记录校验失败");
                        try { save.record(row); }
                        catch (Exception error) { send(ack); finish("保存失败 · "+error.getMessage()); return; }
                        saved.add(a+r);
                    }
                    ack.put("ok",true);
                }
            }
            if (ack.optBoolean("ok")) arm();
            send(ack);
        } catch (Exception ignored) { }
    }
    void cancel() { interrupt("读取中断，可重新读取"); }
    private void interrupt(String detail) {
        if (done) return;
        try { send(new JSONObject().put("t","qld_batch_cancel").put("id",id).put("p",protocol)); }
        catch (JSONException ignored) { }
        finish(detail);
    }
    private void finish(String status) {
        if (done) return;
        done=true; handler.removeCallbacks(timeout); completion.accept(status);
    }
}
