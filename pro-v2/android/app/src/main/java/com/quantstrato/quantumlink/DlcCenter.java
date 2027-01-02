package com.quantstrato.quantumlink;

import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

final class DlcCenter {
    interface Sync { void start(String profile, String app, String fingerprint, String protocol, JSONArray articles, Consumer<String> progress, Consumer<String> complete); }
    interface Pull { void start(String profile, String app, String fingerprint, String protocol, DlcPull.Save save, Consumer<String> complete); }
    interface Document { void pick(boolean export, Consumer<android.net.Uri> result); }
    interface TargetPicker { void pick(DlcPackage pack, Consumer<Target> result); }
    static final class Target { final String profile,app,fingerprint,name; Target(String p,String a,String f,String n){profile=p;app=a;fingerprint=f;name=n;} }
    private final TargetPicker targetPicker;
    private String targetName="";
    interface WatchFile { void pick(String profile, String app, String fingerprint, FileTransfer.Listener status); }
    private final Pull pull;
    private final Document documents;
    private final WatchFile watchFile;
    private final Runnable cancelSync;
    private String recordSearch = "";
    private final AppCompatActivity activity;
    private final DashboardUi dashboard;
    private final LinearLayout page;
    private final Runnable back, pickPackage, connectDevice;
    private final Sync sync;
    private final DlcStore store;
    private final SharedPreferences prefs;
    private final DlcCatalog remote, testCatalog;
    private final List<DlcCatalog.Entry> testEntries;
    private List<DlcCatalog.Entry> official = Collections.emptyList();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private TextView status;
    private boolean loading, closed, browseCatalog;
    private String filter = "", targetApp = "", targetProfile="", scope = "";
    private boolean lookup;
    private int navigation;
    private JSONArray requirements = new JSONArray();
    private DlcPackage open;
    private JSONArray articles = new JSONArray();
    private final Set<String> selected = new HashSet<>();
    private LinearLayout cards;

    DlcCenter(AppCompatActivity activity, LinearLayout page, Runnable back, Sync sync, Runnable pickPackage,
              Pull pull, Document documents, WatchFile watchFile, Runnable cancelSync, Runnable connectDevice, TargetPicker targetPicker) throws Exception {
        this.activity = activity; this.dashboard=new DashboardUi(activity); this.page = page; this.back = back; this.sync = sync; this.pickPackage = pickPackage;
        this.pull = pull; this.documents = documents; this.watchFile = watchFile; this.cancelSync = cancelSync;this.connectDevice=connectDevice;this.targetPicker=targetPicker;
        prefs = activity.getSharedPreferences("dlc-ui", 0);
        store = new DlcStore(new File(activity.getFilesDir(), "qldlc"));
        DlcCatalog catalog;
        try { catalog = new DlcCatalog(DlcCatalog.publicKey(asset("official.pub", 1024))); }
        catch (FileNotFoundException missing) { catalog = new DlcCatalog(null); }
        remote = catalog;
        // Public signed catalog seed permits explicit offline import of the official DLC.
        // It is trust metadata only; never a bundled .qldlc or an installed card.
        try { official=remote.verifiedIndex(asset("official-index.json",256*1024),
                asset("official-index.json.sig",256),true); } catch(Exception ignored) { }
        DlcCatalog testing = new DlcCatalog(null);
        List<DlcCatalog.Entry> local = Collections.emptyList();
        try {
            testing = new DlcCatalog(DlcCatalog.publicKey(asset("test.pub", 1024)));
            local = testing.verifiedIndex(asset("test-index.json", 256 * 1024),
                    asset("test-index.json.sig", 256), false);
        } catch (Exception ignored) { }
        testCatalog = testing;
        testEntries = local;
        for (String id : store.ids()) try { store.recover(id); } catch (Exception ignored) { }
    }

    void show(String profile, String app, String fingerprint, JSONArray dependencies) {
        navigation++;
        targetApp = app; targetProfile=profile; targetName=app; scope = profile + "|" + fingerprint; requirements = dependencies;
        open = null; filter = ""; browseCatalog = false;
        lookup = dependencies.length() > 0;
        try {
            if (openRequired()) return;
        } catch (Exception ignored) { }
        render();
        if (lookup) notice("当前应用需要扩展，请先导入所需 .qldlc 文件。");
    }

    private boolean openRequired() throws Exception {
        if (requirements.length() == 0) return false;
        DlcPackage primary = null;
        for (int i = 0; i < requirements.length(); i++) {
            DlcDeclaration dep = DlcDeclaration.item(requirements, i);
            DlcPackage candidate = installed(dep.id);
            if (candidate == null || !store.stateOf(dep.id).optBoolean("enabled")
                    || DlcPackage.compareVersions(candidate.version, dep.version) < 0) return false;
            if (!dep.protocolVersion.isEmpty() && !dep.protocolVersion.equals(
                    candidate.manifest.optString("protocolVersion"))) throw new IOException("DLC 协议版本不匹配");
            checkDependencies(candidate, new HashSet<>());
            if (primary == null) primary = candidate;
        }
        openDetails(primary); return true;
    }

    private byte[] asset(String name, int max) throws IOException {
        return DlcCatalog.read(activity.getAssets().open("dlc/" + name), max);
    }
    private DlcPackage installed(String id) throws Exception {
        JSONObject state = store.stateOf(id);
        String version = state.optString("active");
        if (version.isEmpty()) return null;
        JSONObject proof = state.getJSONObject("provenance:" + version);
        DlcCatalog.Entry entry = new DlcCatalog.Entry(proof);
        if (!id.equals(entry.id) || !version.equals(entry.version)) throw new IOException("扩展记录无效");
        return (entry.tag.isEmpty() ? testCatalog : remote).check(entry, store.bytes(id, version));
    }

    private JSONObject provenance(DlcCatalog.Entry entry) throws JSONException {
        StringBuilder hash = new StringBuilder();
        for (byte value : entry.hash) hash.append(String.format(Locale.ROOT, "%02x", value & 255));
        return new JSONObject().put("id", entry.id).put("name", entry.name).put("version", entry.version)
                .put("minHost", entry.minHost).put("engine", entry.engine).put("tag", entry.tag)
                .put("size", entry.size).put("emoji", entry.emoji).put("sha256", hash)
                .put("signature", android.util.Base64.encodeToString(entry.signature, android.util.Base64.NO_WRAP));
    }

    private void refresh(boolean resolve) {
        if (loading) return;
        loading = true; notice("正在查找官方扩展…");
        io.execute(() -> {
            List<DlcCatalog.Entry> entries = null;
            try { entries = remote.official(); } catch (Exception ignored) { }
            List<DlcCatalog.Entry> result = entries;
            ui(() -> {
                loading = false;
                if (result != null) { official = result; browseCatalog = true; }
                if (open != null) return;
                drawCards();
                notice(result == null ? "官方目录不可用，本机扩展仍可使用" : "官方目录已更新");
                if (resolve && lookup) {
                    lookup = false;
                    resolveNext();
                }
            });
        });
    }

    private void resolveNext() {
        try {
            if (openRequired()) return;
            for (int i = 0; i < requirements.length(); i++) {
                DlcDeclaration dep = DlcDeclaration.item(requirements, i);
                DlcPackage present = installed(dep.id);
                if (present != null && DlcPackage.compareVersions(present.version, dep.version) >= 0) {
                    if (!store.stateOf(dep.id).optBoolean("enabled")) {
                        notice("请启用 " + present.name);
                        return;
                    }
                    continue;
                }
                DlcCatalog.Entry found = choices().get(dep.id);
                if (found == null || DlcPackage.compareVersions(found.version, dep.version) < 0)
                    notice("找不到扩展 " + dep.id + " ≥ " + dep.version);
                else if (!found.compatible()) notice("请升级宿主后使用 " + found.name);
                else notice("请导入所需扩展，或在刷新目录后手动选择获取。");
                return;
            }
        } catch (Exception e) { notice(e.getMessage()); }
    }

    private Map<String,DlcCatalog.Entry> choices() throws Exception {
        Map<String,DlcCatalog.Entry> choices = new TreeMap<>();
        List<DlcCatalog.Entry> entries = new ArrayList<>(official);
        // Test entries are trust metadata for explicit local imports, not discoverable/installed packages.
        for (DlcCatalog.Entry entry : entries) {
            DlcCatalog.Entry previous = choices.get(entry.id);
            if (previous == null || (entry.compatible() && !previous.compatible())
                    || (entry.compatible() == previous.compatible()
                    && DlcPackage.compareVersions(entry.version, previous.version) > 0))
                choices.put(entry.id, entry);
        }
        return choices;
    }

    private void render() {
        open = null;
        page.removeAllViews();
        page.addView(button("‹  返回应用", () -> { navigation++; lookup = false; back.run(); }));
        LinearLayout intro=surface(page,"rose");
        intro.addView(title("扩展中心",25));intro.addView(label("发现与管理你的手表应用扩展",14));
        EditText search = new EditText(activity);
        search.setSingleLine(); search.setHint("搜索扩展"); search.setText(filter); page.addView(search);
        LinearLayout tools=new LinearLayout(activity);
        tools.addView(button("＋ 导入扩展", () -> {if(!loading)pickPackage.run();}),actionParams());
        tools.addView(button("刷新目录",()->refresh(false)),actionParams());page.addView(tools);
        status = label("", 14); page.addView(status);
        cards = new LinearLayout(activity); cards.setOrientation(LinearLayout.VERTICAL);
        page.addView(cards);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter = s.toString(); drawCards();
            }
            public void afterTextChanged(Editable s) {}
        });
        drawCards();
    }

    private void drawCards() {
        cards.removeAllViews();
        try {
            Map<String,DlcCatalog.Entry> available = choices();
            Map<String,DlcPackage> packs = new TreeMap<>();
            for (String id : store.ids()) {
                DlcPackage pack = installed(id);
                if (pack != null) packs.put(id, pack);
            }
            // Only installed packages appear by default. A verified online directory is
            // shown after the user explicitly refreshes; local test proofs never become cards.
            Set<String> ids = new TreeSet<>(packs.keySet());
            if (browseCatalog) ids.addAll(available.keySet());
            boolean empty = packs.isEmpty();
            if (empty) showEmptyExtensions();
            int count = 0;
            LinearLayout row = null;
            for (String id : ids) {
                DlcCatalog.Entry entry = available.get(id);
                DlcPackage pack = packs.get(id);
                if (pack == null && entry == null) continue;
                String name = pack == null ? entry.name : pack.name;
                if (!(id + " " + name).toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))) continue;
                if (count++ % 2 == 0) { row = new LinearLayout(activity); cards.addView(row); }
                MaterialCardView card = new MaterialCardView(activity);
                LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, dp(118), 1);
                layout.setMargins(dp(4), dp(4), dp(4), dp(4));
                row.addView(card, layout);
                card.setRadius(dp(20));card.setCardElevation(dp(1));card.setStrokeColor(0xffead7df);card.setStrokeWidth(dp(1));
                card.setCardBackgroundColor(0xfffffafb);card.setClickable(true);
                LinearLayout group = new LinearLayout(activity);
                group.setGravity(Gravity.CENTER_VERTICAL);
                group.setPadding(dp(10), 0, dp(8), 0); card.addView(group);
                group.addView(icon(pack, entry), new LinearLayout.LayoutParams(dp(38), dp(38)));
                LinearLayout text = new LinearLayout(activity); text.setOrientation(LinearLayout.VERTICAL);
                group.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
                TextView title = label(name, 16); title.setMaxLines(2); text.addView(title);
                text.addView(label("v"+(pack==null?entry.version:pack.version),12));
                text.addView(label(pack==null?"获取扩展 ›":store.stateOf(id).optBoolean("enabled")?"已安装 ›":"已停用 ›",12));
                card.setOnClickListener(v -> {
                    if (pack != null) manage(pack, entry);
                    else prepare(entry, false);
                });
            }
            if (count % 2 != 0 && row != null) row.addView(new View(activity), new LinearLayout.LayoutParams(0, dp(118), 1));
            if (count == 0 && !empty) cards.addView(label("没有匹配的扩展", 14));
        } catch (Exception e) { notice("无法读取扩展目录"); }
    }

    private void showEmptyExtensions() {
        LinearLayout empty = surface(cards, "neutral");
        empty.addView(title("暂无扩展", 22));
        empty.addView(label("未安装任何扩展。请选择你下载的 .qldlc 文件导入。", 14));
        empty.addView(button("导入扩展", () -> { if (!loading) pickPackage.run(); }));
    }

    private View icon(DlcPackage pack, DlcCatalog.Entry entry) {
        if (pack != null && pack.iconBytes != null && !prefs.contains("icon:" + pack.id)) {
            BitmapFactory.Options info = new BitmapFactory.Options(); info.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(pack.iconBytes, 0, pack.iconBytes.length, info);
            if (info.outWidth > 0 && info.outWidth <= 512 && info.outHeight > 0 && info.outHeight <= 512) {
                ImageView image = new ImageView(activity);
                image.setImageBitmap(BitmapFactory.decodeByteArray(pack.iconBytes, 0, pack.iconBytes.length));
                return image;
            }
        }
        String emoji = pack == null ? entry.emoji : prefs.getString("icon:" + pack.id, pack.emoji);
        TextView text = label(emoji.isEmpty() ? "▦" : emoji, 24);
        text.setGravity(Gravity.CENTER); return text;
    }

    private void prepare(DlcCatalog.Entry entry, boolean resolve) {
        if (loading) return;
        if (entry.tag.isEmpty()) { notice("请使用导入扩展选择本地 .qldlc 文件"); return; }
        try {
            if (!entry.compatible()) { notice("此扩展需要升级宿主"); return; }
        } catch (IOException invalid) { notice("扩展兼容信息无效"); return; }
        loading = true; notice("正在验证 " + entry.name);
        int requestedPage = navigation;
        io.execute(() -> {
            try {
                byte[] bytes = DlcCatalog.get(DlcCatalog.ROOT + entry.tag + "/" + entry.asset, entry.size, true);
                validateInstall(entry, bytes, resolve, false, requestedPage);
            } catch (Exception e) { installError(e, requestedPage); }
        });
    }

    void importLocal(android.net.Uri uri) {
        if (loading || closed || open != null) return;
        final List<DlcCatalog.Entry> officialEntries = official;
        final int requestedPage = navigation;
        loading = true;
        notice("正在验证本地扩展…");
        io.execute(() -> {
            try {
                String name = null;
                String column = android.provider.OpenableColumns.DISPLAY_NAME;
                try (android.database.Cursor cursor = activity.getContentResolver()
                        .query(uri, new String[]{column}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int index = cursor.getColumnIndex(column);
                        if (index >= 0) name = cursor.getString(index);
                    }
                }
                if (!DlcCatalog.isPackageName(name)) throw new IOException("请选择 .qldlc 文件");
                InputStream stream = activity.getContentResolver().openInputStream(uri);
                if (stream == null) throw new IOException("无法读取所选文件");
                byte[] bytes = DlcCatalog.read(stream, DlcPackage.MAX_PACKAGE);
                DlcCatalog.Entry entry = DlcCatalog.matchLocal(bytes, officialEntries);
                if (entry == null) entry = DlcCatalog.matchLocal(bytes, testEntries);
                if (entry == null)
                    throw new IOException("文件不在可信目录中。请使用已配置的签名测试目录或刷新官方目录");
                validateInstall(entry, bytes, false, true, requestedPage);
            } catch (Exception e) { installError(e, requestedPage); }
        });
    }

    private void installError(Exception error, int requestedPage) {
        ui(() -> {
            loading = false;
            if (requestedPage == navigation) notice("扩展无法安装。 " + error.getMessage());
        });
    }

    private void validateInstall(DlcCatalog.Entry entry, byte[] bytes, boolean resolve,
                                 boolean localImport, int requestedPage) throws Exception {
        DlcPackage pack = (entry.tag.isEmpty() ? testCatalog : remote).check(entry, bytes);
        checkWorkflow(pack);
        ui(() -> {
            loading = false;
            if (requestedPage != navigation) return;
            try {
                checkDependencies(pack, new HashSet<>());
                DlcPackage old = installed(pack.id);
                Set<String> added = new TreeSet<>(pack.permissions);
                if (old != null) added.removeAll(old.permissions);
                Runnable install = () -> {
                    try {
                        store.install(pack, bytes, provenance(entry));
                        drawCards();
                        notice("扩展已安装或已排队更新");
                        if (resolve) resolveNext();
                    } catch (Exception e) { notice(e.getMessage()); }
                };
                if (!localImport && old != null && added.isEmpty()) install.run();
                else new MaterialAlertDialogBuilder(activity).setTitle("安装 " + pack.name)
                        .setMessage("版本 " + pack.version + "\n" + (added.isEmpty()
                                ? "无需新增权限。" : "允许扩展使用 " + permissionLabels(added)))
                        .setNegativeButton("取消", null).setPositiveButton("确认", (d, w) -> install.run()).show();
            } catch (Exception e) { notice(e.getMessage()); }
        });
    }

    private void checkDependencies(DlcPackage pack, Set<String> path) throws Exception {
        if (!path.add(pack.id)) throw new IOException("DLC 存在循环依赖");
        JSONArray deps = pack.manifest.getJSONArray("dependencies");
        for (int i = 0; i < deps.length(); i++) {
            DlcDeclaration dep = DlcDeclaration.item(deps, i);
            DlcPackage needed = installed(dep.id);
            if (needed == null || !store.stateOf(dep.id).optBoolean("enabled")
                    || DlcPackage.compareVersions(needed.version, dep.version) < 0)
                throw new IOException("请先安装并启用 " + dep.id + " ≥ " + dep.version);
            checkDependencies(needed, path);
        }
        path.remove(pack.id);
    }

    private String permissionLabels(Set<String> permissions) {
        List<String> labels = new ArrayList<>();
        for (String item : permissions) labels.add(item.equals("https") ? "读取你添加的 HTTPS 数据源"
                : item.equals("cache") ? "保存扩展本地数据" : item.equals("documents") ? "导入和导出所选文件"
                : item.equals("watch_file") ? "向当前手表应用发送你选择的文件" : "同步所选数据到当前手表应用");
        return String.join("、", labels);
    }

    private void manage(DlcPackage pack, DlcCatalog.Entry available) {
        try {
            JSONObject state = store.stateOf(pack.id);
            boolean enabled = state.optBoolean("enabled");
            List<String> names = new ArrayList<>(); List<Runnable> actions = new ArrayList<>();
            if (enabled) { names.add("打开"); actions.add(() -> openDetails(pack)); }
            names.add(enabled ? "禁用" : "启用");
            actions.add(() -> change(() -> {
                store.enable(pack.id, !enabled);
                if (!enabled && requirements.length() > 0) openRequired();
            }));
            if (available != null && available.compatible()
                    && DlcPackage.compareVersions(available.version, pack.version) > 0) {
                names.add("更新"); actions.add(() -> prepare(available, false));
            }
            if (!state.optString("previous").isEmpty()) {
                names.add("回滚"); actions.add(() -> change(() -> store.rollback(pack.id)));
            }
            names.add("更换 emoji 图标");
            actions.add(() -> {
                EditText input = new EditText(activity); input.setSingleLine(); input.setHint("📰");
                new MaterialAlertDialogBuilder(activity).setTitle("DLC 图标").setView(input)
                        .setNeutralButton("恢复默认", (d,w) -> {
                            prefs.edit().remove("icon:" + pack.id).apply(); drawCards();
                        }).setNegativeButton("取消", null).setPositiveButton("保存", (d,w) -> {
                            String emoji = input.getText().toString().trim();
                            if (emoji.isEmpty() || emoji.length() > 16) { notice("请输入一个简短的 emoji"); return; }
                            prefs.edit().putString("icon:" + pack.id, emoji).apply(); drawCards();
                        }).show();
            });
            names.add("卸载");
            actions.add(() -> new MaterialAlertDialogBuilder(activity).setTitle("卸载 " + pack.name)
                    .setMessage("保留此扩展的订阅与本地缓存。").setNegativeButton("取消", null)
                    .setPositiveButton("卸载", (d,w) -> change(() -> store.uninstall(pack.id))).show());
            new MaterialAlertDialogBuilder(activity).setTitle(pack.name)
                    .setItems(names.toArray(new String[0]), (d,w) -> actions.get(w).run()).show();
        } catch (Exception e) { notice(e.getMessage()); }
    }

    interface Change { void run() throws Exception; }
    private void change(Change action) {
        try { action.run(); if (open == null) drawCards(); }
        catch (Exception e) { notice(e.getMessage()); }
    }

    static void checkWorkflow(DlcPackage pack) throws Exception {
        JSONArray actions = pack.ui.getJSONArray("actions");
        if (actions.length() < 1 || actions.length() > 12 || pack.ui.optString("title").length() > 80)
            throw new IOException("界面定义无效");
        for (int i = 0; i < actions.length(); i++) {
            JSONObject action = actions.getJSONObject(i);
            String label = action.getString("label");
            if (label.trim().isEmpty() || label.length() > 48) throw new IOException("控件名称无效");
            JSONArray steps = pack.workflow.getJSONArray(action.getString("run"));
            String sequence = steps.toString();
            String permission;
            switch (sequence) {
                case "[\"subscriptions\"]": permission = "cache"; break;
                case "[\"https\",\"xml\",\"normalize\",\"cache\"]":
                case "[\"https\",\"json\",\"normalize\",\"cache\"]":
                    if (!pack.permissions.contains("https")) throw new IOException("扩展未获 HTTPS 权限");
                    permission = "cache"; break;
                case "[\"create_record\"]":
                    if (pack.records == null) throw new IOException("缺少记录模型");
                    permission = "cache"; break;
                case "[\"import_records\"]":
                case "[\"export_records\"]":
                    if (pack.records == null || !pack.permissions.contains("cache"))
                        throw new IOException("导入导出缺少数据模型或缓存权限");
                    permission = "documents"; break;
                case "[\"watch_file\"]": permission = "watch_file"; break;
                case "[\"pull_records\"]":
                    if (pack.records == null || !pack.permissions.contains("cache"))
                        throw new IOException("读取缺少数据模型或缓存权限");
                    protocol(pack, action);
                    permission = "watch_sync"; break;
                case "[\"batch_sync\"]":
                    protocol(pack, action);
                    permission = "watch_sync"; break;
                default: throw new IOException("此工作流需要更新宿主");
            }
            if (!pack.permissions.contains(permission)) throw new IOException("工作流权限缺失");
        }
    }

    private String cacheKey(DlcPackage pack, String key) { return pack.id + "|" + scope + "|" + key; }
    private JSONArray load(DlcPackage pack, String key) {
        try { return new JSONArray(prefs.getString(cacheKey(pack,key), "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }
    private void openDetails(DlcPackage pack) {
        try {
            checkWorkflow(pack); checkDependencies(pack, new HashSet<>());
            open = pack; recordSearch = ""; selected.clear(); articles = load(pack,"articles"); renderDetails();
        } catch (Exception e) { notice(e.getMessage()); }
    }
    private void chooseTarget(DlcPackage pack){
        final int requested=navigation;
        targetPicker.pick(pack,target->{
            if(closed||open!=pack||navigation!=requested)return;
            targetProfile=target.profile;targetApp=target.app;targetName=target.name;scope=target.profile+"|"+target.fingerprint;
            openDetails(pack);
        });
    }
    private void renderDetails() throws JSONException {
        DlcPackage pack = open;
        page.removeAllViews();LinearLayout navigationRow=dashboard.row();page.addView(navigationRow);
        navigationRow.addView(dashboard.compact("扩展",R.drawable.ql_list,this::render),dashboard.cell());
        navigationRow.addView(dashboard.compact("设备",R.drawable.ql_link,connectDevice),dashboard.cell());
        DlcLayout layout=pack.layout;
        String theme=layout==null?"rose":layout.color;
        LinearLayout header=surface(page,theme);
        TextView heading=title((layout==null?(pack.emoji.isEmpty()?"▦":pack.emoji):glyph(layout.icon))+"  "+pack.ui.optString("title",pack.name),25);
        if(pack.iconBytes!=null){LinearLayout titleRow=dashboard.row();titleRow.addView(icon(pack,null),new LinearLayout.LayoutParams(dp(48),dp(48)));titleRow.addView(heading,new LinearLayout.LayoutParams(0,-2,1));header.addView(titleRow);}else header.addView(heading);
        String description=layout==null?(pack.records!=null?"在手机与手表之间管理、同步记录":"管理这个扩展的内容与同步"):layout.subtitle;
        if(!description.isEmpty())header.addView(label(description,14));
        header.addView(label("v"+pack.version+"  ·  "+(targetApp.isEmpty()?"未绑定手表应用":targetName+" · "+targetApp),12));
        header.addView(button(targetApp.isEmpty()?"选择手表应用":"更换手表应用",()->chooseTarget(pack)));
        if(targetApp.isEmpty())header.addView(label("先选择对应应用再同步。不同应用的数据独立保存，不会自动移动未绑定记录。",13));
        status=dashboard.text("",13,false,DashboardUi.MUTED);status.setHint("等待操作");status.setMaxLines(3);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout feedback=dashboard.row();page.addView(feedback);
        feedback.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        MaterialButton statusDetails=dashboard.compact("详情",R.drawable.ql_eye,()->{
            if(status.length()>0)new MaterialAlertDialogBuilder(activity).setTitle("操作详情")
                .setMessage(status.getText()).setPositiveButton("关闭",null).show();
        });
        feedback.addView(statusDetails,new LinearLayout.LayoutParams(dp(82),-2));
        if(pack.permissions.contains("watch_sync"))
            feedback.addView(dashboard.compact("取消",R.drawable.ql_stop,cancelSync),new LinearLayout.LayoutParams(dp(82),-2));
        JSONArray actions=pack.ui.getJSONArray("actions");
        Map<String,JSONObject> byRun=new LinkedHashMap<>();
        for(int i=0;i<actions.length();i++){JSONObject action=actions.getJSONObject(i);byRun.put(action.getString("run"),action);}
        if(layout==null){
            renderDefaultDashboard(pack,new ArrayList<>(byRun.values()));
        }else{
            // Custom signed sections retain the developer's declared order and labels.
            if(pack.permissions.contains("watch_sync")){
                LinearLayout row=dashboard.row();page.addView(row);
                row.addView(dashboard.compact("同步历史",R.drawable.ql_history,()->showHistory(pack)),dashboard.cell());
                row.addView(dashboard.compact("取消同步",R.drawable.ql_stop,cancelSync),dashboard.cell());
            }
            boolean rendered=false;
            for(DlcLayout.Section section:layout.sections){
                if("card".equals(section.kind)){
                    LinearLayout card=surface(page,section.color);
                    card.addView(title(glyph(section.icon)+"  "+section.title,18));
                    if(!section.subtitle.isEmpty())card.addView(label(section.subtitle,14));
                }else if("actions".equals(section.kind)){
                    LinearLayout card=surface(page,section.color);
                    if(!section.title.isEmpty())card.addView(title(section.title,18));
                    if(!section.subtitle.isEmpty())card.addView(label(section.subtitle,14));
                    List<JSONObject> list=new ArrayList<>();
                    for(String key:section.actions)list.add(byRun.get(key));renderActions(pack,card,list);
                }else{
                    sectionLabel(section.title,section.subtitle);
                    if("records".equals(section.kind))renderRecords(pack,section.color);else renderArticles(pack,section.color);
                    rendered=true;
                }
            }
            if(!rendered&&articles.length()>0)renderArticles(pack,"neutral");
        }
    }
    private String firstStep(DlcPackage pack, JSONObject action)throws JSONException{
        return pack.workflow.getJSONArray(action.getString("run")).getString(0);
    }
    private int actionIcon(String op){
        switch(op){
            case "create_record":return R.drawable.ql_plus;
            case "batch_sync":return R.drawable.ql_send;
            case "pull_records":return R.drawable.ql_read;
            case "watch_file":return R.drawable.ql_file;
            case "export_records":return R.drawable.ql_send;
            case "import_records":return R.drawable.ql_read;
            case "subscriptions":return R.drawable.ql_list;
            case "https":return R.drawable.ql_refresh;
            default:return R.drawable.ql_more;
        }
    }
    private void renderDefaultDashboard(DlcPackage pack,List<JSONObject> actions)throws JSONException{
        List<JSONObject> main=new ArrayList<>(),secondary=new ArrayList<>();
        for(JSONObject action:actions){
            String op=firstStep(pack,action);
            if(op.equals("create_record")||op.equals("pull_records")||op.equals("batch_sync")||op.equals("https"))main.add(action);
            else secondary.add(action);
        }
        if(main.isEmpty()&&!secondary.isEmpty())main.add(secondary.remove(0));
        LinearLayout quick=dashboard.card(page,DashboardUi.SURFACE);
        LinearLayout heading=dashboard.row();quick.addView(heading);
        heading.addView(dashboard.text("快捷操作",18,true,DashboardUi.INK),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout extra=dashboard.column();
        MaterialButton more=dashboard.compact("更多",R.drawable.ql_more,()->{});
        more.setOnClickListener(v->{boolean show=extra.getVisibility()!=View.VISIBLE;extra.setVisibility(show?View.VISIBLE:View.GONE);more.setText(show?"收起":"更多");});
        if(pack.records!=null){
            JSONObject creation=null;
            for(JSONObject action:main)if("create_record".equals(firstStep(pack,action))){creation=action;break;}
            if(creation!=null){
                final JSONObject selectedAction=creation;
                final JSONArray steps=pack.workflow.getJSONArray(creation.getString("run"));
                MaterialButton create=dashboard.action(creation.getString("label"),R.drawable.ql_plus,true,()->execute(pack,selectedAction,steps));
                create.setTextSize(12);heading.addView(create,new LinearLayout.LayoutParams(0,-2,1.6f));main.remove(creation);
            }
        }
        heading.addView(more,new LinearLayout.LayoutParams(dp(80),-2));
        renderActions(pack,quick,main);
        quick.addView(extra);extra.setVisibility(View.GONE);
        renderActions(pack,extra,secondary);
        if(pack.permissions.contains("watch_sync")){
            LinearLayout row=dashboard.row();extra.addView(row);
            row.addView(dashboard.compact("同步历史",R.drawable.ql_history,()->showHistory(pack)),dashboard.cell());
            row.addView(dashboard.compact("取消同步",R.drawable.ql_stop,cancelSync),dashboard.cell());
        }
        if(secondary.isEmpty()&&!pack.permissions.contains("watch_sync"))more.setVisibility(View.GONE);
        sectionLabel(pack.records==null?"我的内容":"记录列表","");
        if(pack.records!=null)renderRecords(pack,"neutral");else renderArticles(pack,"neutral");
    }
    private void sectionLabel(String t,String subtitle){
        if(!t.isEmpty())page.addView(title(t,20));
        if(!subtitle.isEmpty())page.addView(label(subtitle,14));
    }
    private void renderActions(DlcPackage pack, LinearLayout container,List<JSONObject> actions)throws JSONException{
        LinearLayout row=null;
        for(int i=0;i<actions.size();i++){
            JSONObject action=actions.get(i);
            if(action==null)continue; // validation also rejects unbound actions
            if(i%2==0){row=new LinearLayout(activity);container.addView(row);}
            JSONArray steps=pack.workflow.getJSONArray(action.getString("run"));
            String op=steps.getString(0);
            MaterialButton b=dashboard.action(action.getString("label"),actionIcon(op),
                    "create_record".equals(op)||"batch_sync".equals(op),()->execute(pack,action,steps));
            row.addView(b,dashboard.cell());
        }
        if(actions.size()%2!=0&&row!=null)row.addView(new View(activity),actionParams());
    }
    private void renderArticles(DlcPackage pack,String color)throws JSONException{
        for(int i=0;i<articles.length();i++){
            JSONObject article=articles.getJSONObject(i);LinearLayout card=surface(page,color);
            LinearLayout row=dashboard.row();card.addView(row);
            LinearLayout info=dashboard.column();row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView header=dashboard.text(article.getString("title"),16,true,DashboardUi.INK);header.setMaxLines(2);header.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(header);
            info.addView(dashboard.text(article.optString("source")+"  "+article.optString("date"),12,false,DashboardUi.MUTED));
            String id=article.getString("id");CheckBox checkbox=new CheckBox(activity);
            checkbox.setContentDescription("选择 "+article.optString("title"));checkbox.setChecked(selected.contains(id));row.addView(checkbox);
            checkbox.setOnCheckedChangeListener((view,checked)->{if(checked)selected.add(id);else selected.remove(id);});
            info.setContentDescription("查看全文 "+article.optString("title"));info.setClickable(true);info.setFocusable(true);
            info.setOnClickListener(v->new MaterialAlertDialogBuilder(activity).setTitle(article.optString("title"))
                .setMessage(article.optString("source")+"\n\n"+article.optString("summary")+"\n\n"+article.optString("body"))
                .setPositiveButton("关闭",null).show());
        }
        if(articles.length()==0)surface(page,"neutral").addView(label(pack.layout==null?"暂无缓存数据":pack.layout.empty,14));
    }

    private static String protocol(DlcPackage pack, JSONObject action) throws Exception {
        String protocol = action.getString("protocol");
        if (!pack.protocols.contains(protocol) || !protocol.matches("[a-z][a-z0-9_.]{1,63}"))
            throw new IOException("同步协议未在清单中声明");
        return protocol;
    }
    private void execute(DlcPackage pack, JSONObject actionDefinition, JSONArray steps) {
        if (open != pack || loading) return;
        try {
            checkWorkflow(pack); checkDependencies(pack, new HashSet<>());
            String action = steps.getString(0);
            if (action.equals("subscriptions")) subscriptions(pack);
            else if (action.equals("https")) refreshFeeds(pack, steps.getString(1));
            else if (action.equals("create_record")) editor(pack, null, null);
            else if (action.equals("import_records") || action.equals("export_records"))
                document(pack, action.equals("export_records"));
            else if (action.equals("pull_records")) pullRecords(pack, protocol(pack, actionDefinition));
            else if (action.equals("watch_file")) {
                if (targetApp.isEmpty()) { chooseTarget(pack); return; }
                store.begin(pack.id,pack.version);
                String context = scope;
                try {
                    watchFile.pick(targetProfile,targetApp, scope.substring(scope.indexOf('|')+1), (message, active) -> {
                        if (!active) finishTask(pack, context, message);
                        else if (open==pack && context.equals(scope)) notice(message);
                    });
                } catch (RuntimeException e) {
                    finishTask(pack,context,"无法打开文件选择器");
                }
            } else doSync(pack, protocol(pack, actionDefinition));
        } catch (Exception e) { notice(e.getMessage()); }
    }
    private void subscriptions(DlcPackage pack) {
        JSONArray subscriptions = load(pack, "subscriptions");
        String[] items = new String[subscriptions.length()];
        for (int i = 0; i < items.length; i++) items[i] = subscriptions.optString(i);
        new MaterialAlertDialogBuilder(activity).setTitle("数据源")
                .setItems(items, (d, index) -> new MaterialAlertDialogBuilder(activity)
                        .setTitle("删除数据源").setMessage(items[index]).setNegativeButton("取消", null)
                        .setPositiveButton("删除", (x,w) -> {
                            subscriptions.remove(index);
                            prefs.edit().putString(cacheKey(pack,"subscriptions"), subscriptions.toString()).apply();
                        }).show())
                .setNegativeButton("关闭", null).setPositiveButton("添加", (d,w) -> {
                    EditText input = new EditText(activity); input.setSingleLine();
                    input.setHint("https://");
                    new MaterialAlertDialogBuilder(activity).setTitle("添加数据源").setView(input)
                            .setNegativeButton("取消", null).setPositiveButton("保存", (x,y) -> {
                                String url = input.getText().toString().trim();
                                try {
                                    java.net.URI uri = new java.net.URI(url);
                                    if (!"https".equals(uri.getScheme()) || uri.getHost() == null
                                            || uri.getUserInfo() != null || url.length() > 2048
                                            || subscriptions.length() >= 20) throw new IOException();
                                    for (int i = 0; i < subscriptions.length(); i++)
                                        if (url.equals(subscriptions.optString(i))) return;
                                    subscriptions.put(url);
                                    prefs.edit().putString(cacheKey(pack,"subscriptions"), subscriptions.toString()).apply();
                                } catch (Exception e) { notice("请输入有效的 HTTPS 数据源地址，最多 20 个"); }
                            }).show();
                }).show();
    }
    private void refreshFeeds(DlcPackage pack, String format) {
        JSONArray sources = load(pack, "subscriptions");
        if (sources.length() == 0) { notice("请先添加数据源"); return; }
        String key = cacheKey(pack,"articles");
        loading = true; notice("正在刷新…");
        io.execute(() -> {
            Map<String,JSONObject> items = new LinkedHashMap<>();
            int failures = 0, successes = 0;
            for (int i = 0; i < sources.length(); i++) {
                if (Thread.currentThread().isInterrupted()) break;
                try {
                    String url = sources.getString(i);
                    byte[] raw = DlcCatalog.get(url, 1024*1024, false);
                    JSONArray feed = format.equals("xml") ? DlcFeed.parse(raw, url) : parseJson(raw, url);
                    for (int j = 0; j < feed.length() && items.size() < 80; j++) {
                        JSONObject article = feed.getJSONObject(j); items.put(article.getString("id"),article);
                    }
                    successes++;
                } catch (Exception e) { failures++; }
            }
            JSONArray old;
            try { old = new JSONArray(prefs.getString(key, "[]")); } catch (Exception e) { old = new JSONArray(); }
            for (int j = 0; j < old.length() && items.size() < 80; j++) {
                JSONObject article = old.optJSONObject(j);
                if (article != null) items.putIfAbsent(article.optString("id"), article);
            }
            JSONArray result = new JSONArray(items.values());
            int failed = failures, done = successes;
            if (done > 0 && !Thread.currentThread().isInterrupted())
                prefs.edit().putString(key, result.toString()).apply();
            ui(() -> {
                loading = false;
                if (open != pack || !key.equals(cacheKey(pack,"articles"))) return;
                if (done > 0) articles = result;
                try { renderDetails(); } catch (JSONException ignored) {}
                notice(failed == 0 ? "数据已刷新" : failed + " 个数据源刷新失败，已保留可用缓存");
            });
        });
    }

    private static JSONArray parseJson(byte[] bytes, String url) throws Exception {
        JSONObject feed = new JSONObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
        JSONArray items = feed.getJSONArray("items"), result = new JSONArray();
        for (int i = 0; i < Math.min(60, items.length()); i++) {
            JSONObject item = items.getJSONObject(i);
            result.put(new JSONObject().put("id", DlcFeed.hash(url + "\n" + item.getString("id")))
                    .put("title", DlcFeed.clip(DlcFeed.clean(item.optString("title")),192))
                    .put("source", DlcFeed.clip(feed.optString("title",url),96))
                    .put("date", DlcFeed.clip(item.optString("date_published"),96)).put("category","")
                    .put("summary", DlcFeed.clip(DlcFeed.clean(item.optString("summary")),480))
                    .put("body", DlcFeed.clip(DlcFeed.clean(item.optString("content_text",item.optString("content_html"))),3200)));
        }
        return result;
    }

    private void doSync(DlcPackage pack, String protocol) throws Exception {
        if (targetApp.isEmpty()) { chooseTarget(pack); return; }
        JSONArray batch = new JSONArray();
        JSONArray source = pack.records == null ? articles : records(recordKey(pack)).collection(true);
        for (int i = 0; i < source.length(); i++) {
            JSONObject article = source.getJSONObject(i);
            if ((pack.records != null && selected.isEmpty()) || selected.contains(article.getString("id"))) batch.put(article);
        }
        if (batch.length() == 0) throw new IOException("请先选择记录");
        if (pack.records == null && batch.length() > 16) throw new IOException("每批最多同步 16 条");
        store.begin(pack.id, pack.version); notice("正在同步…");
        String context = scope;
        String history = cacheKey(pack,"history");
        sync.start(targetProfile,targetApp, scope.substring(scope.indexOf('|')+1), protocol, batch,
                progress -> { if (open == pack && context.equals(scope)) notice(progress); }, result -> {
            recordHistory(history, result);
            finishTask(pack,context,result);
        });
    }

    private String recordKey(DlcPackage pack) { return cacheKey(pack,"records-v1"); }
    private DlcRecords.State records(String key) throws JSONException {
        return new DlcRecords.State(prefs.getString(key,"{}"));
    }
    private void persist(String key, DlcRecords.State state) throws Exception {
        if (!prefs.edit().putString(key,state.encode()).commit()) throw new IOException("本地保存失败");
    }
    private void redraw(DlcPackage pack, String key) {
        if (open == pack && key.equals(recordKey(pack))) {
            try { renderDetails(); } catch (Exception e) { notice(e.getMessage()); }
        }
    }
    private void renderRecords(DlcPackage pack,String color) throws JSONException {
        String key = recordKey(pack);
        DlcRecords.State state = records(key);
        com.google.android.material.textfield.TextInputLayout searchBox=new com.google.android.material.textfield.TextInputLayout(activity);
        searchBox.setHint("搜索记录");searchBox.setBoxBackgroundMode(com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE);
        EditText search=new com.google.android.material.textfield.TextInputEditText(searchBox.getContext());search.setSingleLine();
        search.setText(recordSearch);searchBox.addView(search);page.addView(searchBox);
        LinearLayout list = new LinearLayout(activity); list.setOrientation(LinearLayout.VERTICAL); page.addView(list);
        Runnable refresh = () -> {
            list.removeAllViews();
            try {
                JSONArray values = state.collection(false);
                for (int i=0; i<values.length(); i++) {
                    JSONObject row = values.getJSONObject(i);
                    String id = row.getString("id"); JSONObject conflict = state.conflicts.optJSONObject(id);
                    if (row.getBoolean("deleted") && conflict == null) continue;
                    JSONObject data = row.getJSONObject("data");
                    if (conflict == null && !data.toString().toLowerCase(Locale.ROOT)
                            .contains(recordSearch.toLowerCase(Locale.ROOT))) continue;
                    String title = data.optString(pack.records.titleField,"已删除");
                    LinearLayout item=surface(list,conflict==null?color:"amber");
                    LinearLayout line=dashboard.row();item.addView(line);
                    LinearLayout summary=dashboard.column();line.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
                    TextView recordTitle=dashboard.text(title.isEmpty()?"未命名记录":title,17,true,DashboardUi.INK);
                    recordTitle.setMaxLines(2);recordTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);summary.addView(recordTitle);
                    CheckBox choice=new CheckBox(activity);
                    choice.setContentDescription("选择同步 "+title);choice.setChecked(selected.contains(id));choice.setEnabled(conflict==null);
                    choice.setOnCheckedChangeListener((b,on)->{if(on)selected.add(id);else selected.remove(id);});
                    line.addView(choice);
                    StringBuilder excerpt=new StringBuilder();
                    for(DlcRecords.Field field:pack.records.fields)if(!pack.records.titleField.equals(field.key)&&data.has(field.key)){
                        if(excerpt.length()>0)excerpt.append("  ·  ");excerpt.append(data.optString(field.key));
                        if(excerpt.length()>90){excerpt.setLength(90);excerpt.append("…");break;}
                    }
                    if(excerpt.length()>0){
                        TextView desc=dashboard.text(excerpt.toString(),13,false,DashboardUi.MUTED);desc.setMaxLines(2);desc.setEllipsize(android.text.TextUtils.TruncateAt.END);summary.addView(desc);
                    }
                    LinearLayout footer=dashboard.row();item.addView(footer);
                    TextView hint=dashboard.text(conflict==null?"查看详情 ›":"解决冲突 ›",12,true,DashboardUi.ACCENT);
                    footer.addView(hint,new LinearLayout.LayoutParams(0,-2,1));
                    View.OnClickListener openRecord=v->detail(pack,row,conflict);
                    summary.setClickable(true);summary.setFocusable(true);summary.setOnClickListener(openRecord);
                    summary.setContentDescription("打开记录 "+title);
                    footer.setClickable(true);footer.setFocusable(true);footer.setOnClickListener(openRecord);
                }
                if(list.getChildCount()==0)surface(list,"neutral").addView(label(pack.layout==null?"暂无记录，点击新建开始":pack.layout.empty,14));
            } catch (Exception e) { notice(e.getMessage()); }
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) { recordSearch=s.toString();refresh.run(); }
            public void afterTextChanged(Editable s) {}
        });
        refresh.run();
    }
    private String describe(DlcPackage pack, JSONObject row) {
        if (row.optBoolean("deleted")) return "已删除";
        JSONObject data = row.optJSONObject("data");
        StringBuilder message = new StringBuilder();
        for (DlcRecords.Field field : pack.records.fields)
            message.append(field.label).append("\n").append(data.optString(field.key)).append("\n\n");
        return message.toString().trim();
    }
    private void detail(DlcPackage pack, JSONObject row, JSONObject conflict) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(activity).setTitle(pack.layout==null?"记录详情":pack.layout.detailTitle)
                .setNegativeButton("关闭",null);
        if (conflict != null) {
            dialog.setMessage("手机版\n"+describe(pack,row)+"\n\n手表版\n"+describe(pack,conflict))
                    .setNeutralButton("保留手机版",(d,w) -> resolve(pack,row,conflict,row))
                    .setPositiveButton("保留手表版",(d,w) -> resolve(pack,row,conflict,conflict));
        } else {
            dialog.setMessage(describe(pack,row)).setPositiveButton("编辑",(d,w) -> editor(pack,row,null))
                    .setNeutralButton("删除",(d,w) -> new MaterialAlertDialogBuilder(activity).setTitle("删除记录？")
                            .setNegativeButton("取消",null).setPositiveButton("删除",(x,y) ->
                                    saveEdit(pack,recordKey(pack),row,null,new JSONObject(),true)).show());
        }
        dialog.show();
    }
    private void resolve(DlcPackage pack, JSONObject row, JSONObject conflict, JSONObject kept) {
        saveEdit(pack,recordKey(pack),row,conflict,kept.optJSONObject("data"),kept.optBoolean("deleted"));
    }
    private void editor(DlcPackage pack, JSONObject row, JSONObject conflict) {
        String key=recordKey(pack);
        LinearLayout form=new LinearLayout(activity); form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(20),dp(8),dp(20),dp(8));
        ScrollView scroll=new ScrollView(activity); scroll.addView(form);
        form.addView(dashboard.text(row==null?"新建记录  ·  先保存到本机":"编辑记录  ·  修改后可继续同步",13,false,DashboardUi.MUTED));
        List<View> inputs=new ArrayList<>();
        JSONObject data=row == null ? new JSONObject() : row.optJSONObject("data");
        for (DlcRecords.Field field : pack.records.fields) {
            if ("boolean".equals(field.type)) {
                CheckBox box=new CheckBox(activity); box.setText(field.label); box.setChecked(data.optBoolean(field.key));
                form.addView(box); inputs.add(box);
            } else {
                com.google.android.material.textfield.TextInputLayout box=new com.google.android.material.textfield.TextInputLayout(activity);
                box.setHint(field.label);
                box.setBoxBackgroundMode(com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE);
                com.google.android.material.textfield.TextInputEditText text=new com.google.android.material.textfield.TextInputEditText(box.getContext());
                text.setText(data.optString(field.key));text.setTextSize(16);
                if("integer".equals(field.type))text.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                else if(!pack.records.titleField.equals(field.key)){text.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);text.setMinLines(4);text.setGravity(Gravity.TOP|Gravity.START);}
                box.addView(text);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);form.addView(box,lp);inputs.add(text);
            }
        }
        androidx.appcompat.app.AlertDialog dialog=new MaterialAlertDialogBuilder(activity).setTitle(pack.layout==null?"编辑记录":pack.layout.editorTitle).setView(scroll)
                .setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        JSONObject values=new JSONObject();
                        for (int i=0;i<inputs.size();i++) {
                            DlcRecords.Field field=pack.records.fields.get(i); View input=inputs.get(i);
                            if (input instanceof CheckBox) values.put(field.key,((CheckBox)input).isChecked());
                            else {
                                String text=((EditText)input).getText().toString();
                                if ("integer".equals(field.type)) values.put(field.key,Integer.parseInt(text));
                                else values.put(field.key,text);
                            }
                        }
                        if (saveEdit(pack,key,row,conflict,values,false)) dialog.dismiss();
                    } catch (Exception error) { notice(error.getMessage()); form.announceForAccessibility("字段校验失败"); }
                }));
        dialog.show();
    }
    private boolean saveEdit(DlcPackage pack,String key,JSONObject row,JSONObject conflict,JSONObject data,boolean erased) {
        try {
            DlcRecords.State state=records(key);
            if (row!=null) {
                String id=row.getString("id"); JSONObject latest=state.rows.optJSONObject(id);
                JSONObject other=state.conflicts.optJSONObject(id);
                if (latest==null || !DlcRecords.equivalent(row,latest)
                        || (conflict==null ? other!=null : other==null || !DlcRecords.equivalent(conflict,other)))
                    throw new IOException("记录已改变，请重新打开");
            }
            JSONObject next=pack.records.edit(row,conflict,data,erased);
            state.put(next);state.conflicts.remove(next.getString("id"));persist(key,state);
            redraw(pack,key);return true;
        } catch (Exception e) {
            new MaterialAlertDialogBuilder(activity).setTitle("保存失败").setMessage(e.getMessage())
                    .setPositiveButton("关闭",null).show();return false;
        }
    }
    private void document(DlcPackage pack, boolean export) {
        String key=recordKey(pack);
        documents.pick(export, uri -> {
            if (uri==null) return;
            try {
                DlcRecords.State state=records(key);
                if (export) {
                    try (OutputStream out=activity.getContentResolver().openOutputStream(uri,"wt")) {
                        if (out==null) throw new IOException("无法打开文件");
                        out.write(state.collection(false).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                } else {
                    InputStream in=activity.getContentResolver().openInputStream(uri);
                    if (in==null) throw new IOException("无法读取文件");
                    JSONArray rows=new JSONArray(new String(DlcCatalog.read(in,384*1024),java.nio.charset.StandardCharsets.UTF_8));
                    if (rows.length()>DlcRecords.LIMIT) throw new IOException("记录过多");
                    for (int i=0;i<rows.length();i++) state.merge(pack.records,rows.getJSONObject(i));
                    persist(key,state);redraw(pack,key);
                }
                notice(export ? "已导出记录" : "已导入，冲突记录可单独处理");
            } catch (Exception e) { notice(e.getMessage()); }
        });
    }
    private void pullRecords(DlcPackage pack,String protocol) throws Exception {
        if (targetApp.isEmpty()) { chooseTarget(pack); return; }
        String key=recordKey(pack);
        String context=scope;
        store.begin(pack.id,pack.version);
        notice("正在读取手表记录…");
        String history=cacheKey(pack,"history");
        int[] count={0};
        pull.start(targetProfile,targetApp,scope.substring(scope.indexOf('|')+1),protocol, row -> {
            DlcRecords.State state=records(key);state.merge(pack.records,row);persist(key,state);
            if (open==pack && key.equals(recordKey(pack))) notice("已读取并保存 "+(++count[0])+" 条");
        }, result -> {
            recordHistory(history,result);
            redraw(pack,key);
            finishTask(pack,context,result);
        });
    }

    private void finishTask(DlcPackage pack, String context, String message) {
        try {
            store.end(pack.id);
            if (open == pack && context.equals(scope)) {
                DlcPackage current = installed(pack.id);
                if (current != null && !current.version.equals(pack.version)) openDetails(current);
                notice(message);
            }
        } catch (Exception error) {
            if (open == pack && context.equals(scope)) notice(message + " · 扩展更新未切换");
        }
    }

    private void recordHistory(String key, String result) {
        JSONArray next=new JSONArray().put(java.text.DateFormat.getDateTimeInstance()
                .format(new java.util.Date()) + " · " + result);
        try {
            JSONArray previous=new JSONArray(prefs.getString(key,"[]"));
            for (int i=0;i<previous.length()&&i<19;i++) next.put(previous.optString(i));
        } catch (JSONException ignored) { }
        prefs.edit().putString(key,next.toString()).apply();
    }

    private void showHistory(DlcPackage pack) {
        JSONArray rows=load(pack,"history");
        List<String> lines=new ArrayList<>();
        for (int i=0;i<rows.length();i++) lines.add(rows.optString(i));
        new MaterialAlertDialogBuilder(activity).setTitle("同步历史")
                .setMessage(lines.isEmpty() ? "暂无同步记录" : android.text.TextUtils.join("\n\n",lines))
                .setPositiveButton("关闭",null).show();
    }

    void close() { closed = true; io.shutdownNow(); }
    private void notice(String text) { if (status != null) status.setText(text == null ? "操作失败" : text); }
    private void ui(Runnable action) { activity.runOnUiThread(() -> { if (!closed) action.run(); }); }
    private static String glyph(String icon){
        switch(icon){case "note":return "▤";case "sync":return "↔";case "folder":return "▣";case "star":return "★";case "info":return "ⓘ";default:return "▦";}
    }
    private int tint(String token){
        switch(token){case "blue":return 0xffeef4ff;case "green":return 0xffedf7ef;case "amber":return 0xfffff5e6;case "rose":return 0xfff9eaf0;default:return 0xfffffafb;}
    }
    private LinearLayout surface(LinearLayout parent,String color){
        MaterialCardView card=new MaterialCardView(activity);card.setRadius(dp(20));card.setCardElevation(dp(1));
        card.setStrokeColor(0xffeadde1);card.setStrokeWidth(dp(1));card.setCardBackgroundColor(tint(color));
        LinearLayout.LayoutParams m=new LinearLayout.LayoutParams(-1,-2);m.setMargins(0,dp(5),0,dp(10));parent.addView(card,m);
        LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(14),dp(16),dp(14));card.addView(body);
        return body;
    }
    private TextView title(String text,int size){
        TextView view=label(text,size);view.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);view.setTextColor(0xff3e2930);view.setPadding(0,dp(4),0,dp(6));return view;
    }
    private LinearLayout.LayoutParams actionParams(){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),dp(2),dp(3),dp(2));return p;
    }
    private int dp(int n) { return Math.round(n * activity.getResources().getDisplayMetrics().density); }
    private TextView label(String value, int size) {
        TextView view = new TextView(activity); view.setText(value); view.setTextSize(size);view.setPadding(0,dp(5),0,dp(5)); return view;
    }
    private MaterialButton button(String name, Runnable action) {
        MaterialButton button = new MaterialButton(activity);
        button.setText(name);button.setCornerRadius(dp(16));button.setMinHeight(dp(48));button.setOnClickListener(v -> action.run());return button;
    }
}
