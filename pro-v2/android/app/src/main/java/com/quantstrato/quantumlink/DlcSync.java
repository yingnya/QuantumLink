package com.quantstrato.quantumlink;

import android.os.Handler;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** Stop-and-wait sender, scoped to one authenticated session. */
final class DlcSync {
    interface Transport { void send(JSONObject frame, Consumer<Exception> complete); }
    private final Handler handler;
    private final Transport transport;
    private final Consumer<String> completed;
    private Consumer<String> progress = ignored -> {};
    private final JSONArray articles;
    private final long id;
    private final String protocol;
    private int articleIndex, part, attempts, skipped;
    private List<String> chunks;
    private String articleId, revision;
    private JSONObject pending;
    private boolean finished;
    private final Runnable timeout = () -> {
        if (attempts >= 3) finish("同步超时，可重连后继续");
        else send();
    };
    DlcSync(Handler handler, Transport transport, Consumer<String> completed, JSONArray articles, long id, String protocol) {
        this.handler = handler; this.transport = transport; this.completed = completed;
        this.articles = articles; this.id = id; this.protocol = protocol;
    }
    void onProgress(Consumer<String> listener) { progress = listener; }
    void start() { nextArticle(); }
    private void nextArticle() {
        if (articleIndex == articles.length()) {
            finish("同步完成 · " + (articleIndex-skipped) + " 条更新，" + skipped + " 条已存在");
            return;
        }
        try {
            JSONObject article = articles.getJSONObject(articleIndex);
            String body = article.toString();
            articleId = article.getString("id"); revision = DlcFeed.hash(body);
            // ASCII base64 gives an upper bound on the actual wire JSON size.
            chunks = DlcFeed.chunks(body, 360);
            frame("qld_batch_begin", -1).put("n", chunks.size()).put("h", DlcFeed.checksum(body));
            attempts = 0; send();
        } catch (Exception e) { finish("记录无法编码"); }
    }
    private JSONObject frame(String type, int index) throws JSONException {
        pending = new JSONObject().put("t", type).put("id", id).put("a", articleId)
                .put("r", revision).put("i", index).put("p", protocol);
        return pending;
    }
    void receive(JSONObject reply) {
        if (finished || pending == null || !"qld_batch_ack".equals(reply.optString("t"))
                || !(reply.opt("id") instanceof Number) || ((Number) reply.opt("id")).doubleValue() != id || !articleId.equals(reply.optString("a"))
                || !protocol.equals(reply.optString("p")) || !revision.equals(reply.optString("r")) || pending.optInt("i") != reply.optInt("i", -9)
                || !(reply.opt("ok") instanceof Boolean)) return;
        handler.removeCallbacks(timeout);
        if (!reply.optBoolean("ok")) { finish("手表保存失败，可重试"); return; }
        String phase = pending.optString("t");
        if (phase.equals("qld_batch_end")) { articleIndex++; nextArticle(); return; }
        if (phase.equals("qld_batch_begin")) {
            if (reply.optBoolean("done")) { skipped++; articleIndex++; nextArticle(); return; }
            part = reply.optInt("next", -1);
            if (part < 0 || part > chunks.size()) { finish("手表返回的续传位置无效"); return; }
        } else part++;
        try {
            if (part == chunks.size()) frame("qld_batch_end", -2);
            else {
                String text = chunks.get(part);
                frame("qld_batch_part", part).put("s", android.util.Base64.encodeToString(
                        text.getBytes(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.NO_WRAP))
                        .put("h", DlcFeed.checksum(text));
            }
            attempts = 0; send();
        } catch (Exception e) { finish("记录分片失败"); }
    }
    private void send() {
        if (finished) return;
        attempts++;
        progress.accept("记录 " + (articleIndex+1) + "/" + articles.length()
                + ("qld_batch_part".equals(pending.optString("t")) ? " · 分片 " + (part+1) + "/" + chunks.size() : ""));
        handler.postDelayed(timeout, 5000);
        try { transport.send(pending, error -> {}); }
        catch (RuntimeException e) { finish("手表连接已断开"); }
    }
    void cancel() { finish("同步中断，重连后可继续"); }
    private void finish(String text) {
        if (finished) return;
        finished = true; handler.removeCallbacks(timeout); completed.accept(text);
    }
}
