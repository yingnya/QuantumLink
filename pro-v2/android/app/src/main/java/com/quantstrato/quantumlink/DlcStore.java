package com.quantstrato.quantumlink;

import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class DlcStore {
    final File directory;
    private final Map<String,Integer> busy = new HashMap<>();

    DlcStore(File directory) throws IOException {
        this.directory = directory;
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("无法创建扩展目录");
    }
    private AtomicFile state(String id) { return new AtomicFile(new File(directory, id + ".json")); }
    private File pkg(String id, String version) { return new File(directory, id + "-" + version + ".qldlc"); }
    synchronized JSONObject stateOf(String id) throws Exception {
        try { return new JSONObject(new String(state(id).readFully(), StandardCharsets.UTF_8)); }
        catch (FileNotFoundException e) { return new JSONObject(); }
    }
    static void write(AtomicFile file, byte[] data) throws IOException {
        FileOutputStream stream = file.startWrite();
        try { stream.write(data); file.finishWrite(stream); }
        catch (IOException | RuntimeException e) { file.failWrite(stream); throw e; }
    }
    private void save(String id, JSONObject state) throws IOException {
        write(state(id), state.toString().getBytes(StandardCharsets.UTF_8));
    }
    synchronized void install(DlcPackage pack, byte[] bytes, JSONObject provenance) throws Exception {
        JSONObject state = stateOf(pack.id);
        String latest = state.optString("pending", state.optString("active"));
        String previous = state.optString("previous");
        if ((!latest.isEmpty() && DlcPackage.compareVersions(pack.version, latest) <= 0)
                || (!previous.isEmpty() && DlcPackage.compareVersions(pack.version, previous) <= 0))
            throw new IOException("请选择更高版本；旧版可通过回滚恢复");
        write(new AtomicFile(pkg(pack.id, pack.version)), bytes);
        String oldPending = state.optString("pending");
        state.put("pending", pack.version).put("provenance:" + pack.version, provenance);
        if (!state.has("enabled")) state.put("enabled", true);
        String obsolete = "";
        if (busy.getOrDefault(pack.id, 0) == 0) obsolete = activate(state);
        if (!oldPending.isEmpty()) state.remove("provenance:" + oldPending);
        save(pack.id, state);
        deleteVersion(pack.id, oldPending);
        deleteVersion(pack.id, obsolete);
    }
    synchronized void recover(String id) throws Exception {
        JSONObject state = stateOf(id);
        if (busy.getOrDefault(id, 0) == 0 && state.has("pending")) {
            String previous = activate(state);
            save(id, state);
            deleteVersion(id, previous);
        }
    }
    private static String activate(JSONObject state) throws JSONException {
        String next = state.optString("pending");
        if (next.isEmpty()) return "";
        String obsolete = state.optString("previous");
        state.put("previous", state.optString("active")).put("active", next);
        state.remove("pending");
        if (obsolete.equals(next)) return "";
        if (!obsolete.isEmpty()) state.remove("provenance:" + obsolete);
        return obsolete;
    }

    private void deleteVersion(String id, String version) {
        if (!version.isEmpty()) new AtomicFile(pkg(id, version)).delete();
    }
    synchronized void begin(String id, String version) throws Exception {
        JSONObject state = stateOf(id);
        if (!state.optBoolean("enabled") || !version.equals(state.optString("active")))
            throw new IOException("扩展状态已变化，请重新打开页面");
        busy.put(id, busy.getOrDefault(id, 0) + 1);
    }
    synchronized void end(String id) throws Exception {
        int count = busy.getOrDefault(id, 0);
        if (count <= 1) { busy.remove(id); recover(id); }
        else busy.put(id, count - 1);
    }
    synchronized void enable(String id, boolean enabled) throws Exception {
        JSONObject state = stateOf(id);
        if (!state.has("active")) throw new IOException("扩展尚未安装");
        save(id, state.put("enabled", enabled));
    }
    synchronized void rollback(String id) throws Exception {
        JSONObject state = stateOf(id);
        if (busy.getOrDefault(id, 0) != 0) throw new IOException("请等同步任务完成");
        String previous = state.optString("previous");
        if (previous.isEmpty()) throw new IOException("没有可恢复的版本");
        state.put("previous", state.getString("active")).put("active", previous);
        save(id, state);
    }
    synchronized void uninstall(String id) throws Exception {
        if (busy.getOrDefault(id, 0) != 0) throw new IOException("请等同步任务完成");
        JSONObject state = stateOf(id);
        save(id, new JSONObject());
        for (String field : new String[]{"active", "previous", "pending"}) {
            String version = state.optString(field);
            if (!version.isEmpty()) new AtomicFile(pkg(id, version)).delete();
        }
    }
    synchronized byte[] bytes(String id, String version) throws IOException {
        return DlcCatalog.read(new FileInputStream(pkg(id, version)), DlcPackage.MAX_PACKAGE);
    }
    List<String> ids() {
        List<String> result = new ArrayList<>();
        String[] names = directory.list();
        if (names != null) for (String name : names)
            if (name.endsWith(".json")) result.add(name.substring(0, name.length()-5));
        Collections.sort(result);
        return result;
    }
}
