package com.quantstrato.quantumlink;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.SharedPreferences;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONObject;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import android.content.res.ColorStateList;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MainActivity extends AppCompatActivity {
    private final Map<String, View> inputs = new LinkedHashMap<>();
    private LinearLayout form, appsPage, devicePage, dataPage, settingsPage, appCards;
    private BottomNavigationView dock;
    private MaterialButton saveDraftButton, clearDraftButton, fetchButton, updateAppButton;
    private TextView githubStatus;
    private MaterialButton githubCheck;
    private boolean checkingUpdate, destroyed;
    private long lastUpdateCheck;
    private FormLibrary.Entry updateOriginal;
    private String stagedFingerprint;
    private boolean reusedIdentityForUpdate;
    private final QrParts updateQr = new QrParts();
    private String hapTarget;
    private boolean hapForUpdate;
    private final ActivityResultLauncher<String[]> hapPicker=registerForActivityResult(
        new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(), uri -> {
            String target=hapTarget; boolean updating=hapForUpdate;
            hapTarget=null;
            if(uri==null){if(updating)cancelUpdate("已取消更新，原配置保留");return;}
            if(target!=null)parseHap(uri,target,updating);
        });
    private TextView receivedView;
    private TextView heading, output, connection, importStatus;
    private MaterialButton preview, send, connect, peerSetup, removeForm;
    private TextView forms, selectedAppView;
    private MaterialButton configureApp;
    private boolean addingFromDevice;
    private SharedPreferences preferences;
    private FormLibrary library;
    private FormLibrary.Entry selected;
    private WatchConnection watch;
    private final ActivityResultLauncher<String> bluetoothPermission = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) chooseDevice();
                else connection.setText("需要附近设备权限才能连接手表");
            });
    private Transfer transfer;
    private SpeedCheck speedCheck;
    private FileTransfer fileTransfer;
    private MaterialButton fileButton;
    private double measuredSpeed;
    private TextView speedStatus, connectionSpeed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private AuthenticatedSession session;

    private String authenticatedPeer;
    private final QrParts qrParts = new QrParts();
    private Schema schema;
    private long lastId;
    private final ActivityResultLauncher<String[]> pickFile = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            uri -> { if (uri != null) startFile(uri); });
    private final ActivityResultLauncher<ScanOptions> scan = registerForActivityResult(
            new ScanContract(), result -> {
                if (updateOriginal!=null) {
                    if(result.getContents()==null)cancelUpdate("已取消更新，原配置保留");
                    else importUpdateCode(result.getContents());
                } else if (result.getContents() != null) importCode(result.getContents());
                else addingFromDevice=false;
            });

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        preferences = getSharedPreferences("forms", MODE_PRIVATE);
        library = new FormLibrary(preferences.getString("catalog", "[]"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle("QuantumLink Pro");
        toolbar.setSubtitle("手表与手机，轻松互联");
        toolbar.setTitleTextColor(android.graphics.Color.rgb(62, 41, 48));
        toolbar.setSubtitleTextColor(android.graphics.Color.rgb(121, 101, 104));
        toolbar.setBackgroundColor(android.graphics.Color.rgb(255, 248, 247));
        toolbar.getMenu().add("GitHub")
                .setIcon(com.quantstrato.quantumlink.R.drawable.ic_github)
                .setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
        toolbar.setOnMenuItemClickListener(item -> {
            Intent browser = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/yingnya/QuantumLink"));
            if (browser.resolveActivity(getPackageManager()) != null) startActivity(browser);
            return true;
        });
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(content);

        appsPage = page(content);
        devicePage = page(content);
        dataPage = page(content);
        settingsPage = page(content);
        appsPage.addView(sectionTitle("我的应用", "选择应用继续上次使用的协议。"));
        forms = label("已保存应用", 13);
        forms.setTextColor(android.graphics.Color.rgb(121,101,104));
        appsPage.addView(forms);
        appCards = new LinearLayout(this); appCards.setOrientation(LinearLayout.VERTICAL); appsPage.addView(appCards);
        appsPage.addView(button("扫描协议二维码", this::scanProtocol));
        appsPage.addView(button("粘贴协议文本", this::pasteCode));
        appsPage.addView(button("清空扫码拼接", () -> {
            qrParts.reset();
            importStatus.setVisibility(View.VISIBLE);
            importStatus.setText("已清空待拼接的二维码");
        }));
        importStatus = label("", 14);
        importStatus.setVisibility(View.GONE);
        appsPage.addView(importStatus);
        heading = label("尚未导入表单", 20);
        
        removeForm = button("删除此表单", this::removeSelected);
        
        devicePage.addView(sectionTitle("连接手表", "先选择要连接的应用，再选择已配对的手表。"));
        selectedAppView=label("尚未选择应用",16);
        devicePage.addView(selectedAppView);
        peerSetup = button("选择应用", this::chooseApp);
        devicePage.addView(peerSetup);
        configureApp=button("配置当前应用身份",this::setupPeer);
        devicePage.addView(configureApp);
        connect = button("连接已配对的手表", this::connectOrDisconnect);
        devicePage.addView(connect);
        devicePage.addView(helper("连接时请打开手表应用的同步页面，并保持该页面常亮显示。"));
        connection = label("手表未连接", 14);
        devicePage.addView(connection);
        connectionSpeed = label("当前连接尚未测速", 14);
        devicePage.addView(connectionSpeed);
        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        dataPage.addView(sectionTitle("数据传输", "发送表单，或查看手表发来的内容。"));
        dataPage.addView(heading);
        dataPage.addView(removeForm);
        dataPage.addView(button("选择当前应用的协议", this::chooseForm));
        fetchButton=button("获取信息 · 从手表读取整份表单",this::fetchForm);
        dataPage.addView(fetchButton);
        topBudget = label("", 14); dataPage.addView(topBudget);
        dataPage.addView(form);
        bottomBudget = label("", 14); dataPage.addView(bottomBudget);
        saveDraftButton = button("保存当前表单草稿（仅本机）", this::saveDraft);
        clearDraftButton = button("清除此表单草稿", this::clearDraft);
        dataPage.addView(saveDraftButton); dataPage.addView(clearDraftButton);
        preview = button("预览消息 JSON", this::previewMessage);
        preview.setEnabled(false);
        dataPage.addView(preview);
        output = label("", 15);
        output.setTextIsSelectable(true);
        dataPage.addView(output);
        send = button("发送到手表", this::sendMessage);
        send.setEnabled(false);
        dataPage.addView(send);
        fileButton = button("选择文件发送", () -> {
            if (watch == null || !hasFileCapability(watch.peer.app)) {
                output.setText("请扫描该应用的文件接收二维码");
                return;
            }
            pickFile.launch(new String[]{"*/*"});
        });
        dataPage.addView(fileButton);
        dataPage.addView(button("取消文件传输", () -> {
            if (fileTransfer != null) fileTransfer.cancel();
        }));
        receivedView = label("尚未收到手表数据", 15);
        receivedView.setTextIsSelectable(true);
        dataPage.addView(receivedView);
        updateAppButton=button("更新应用 / 更新表单",this::beginUpdate);
        dataPage.addView(updateAppButton);
        settingsPage.addView(sectionTitle("连接设置", "测速仅测通信，估时未包含手表写入。"));
        MaterialSwitch autoSpeed = new MaterialSwitch(this);
        autoSpeed.setText("连接后自动测速");
        autoSpeed.setChecked(preferences.getBoolean("autoSpeed", false));
        autoSpeed.setOnCheckedChangeListener((button, enabled) ->
                preferences.edit().putBoolean("autoSpeed", enabled).apply());
        settingsPage.addView(autoSpeed);
        settingsPage.addView(helper("仅适配支持测速的应用；如应用不支持，可能会拖慢连接速度。"));
        speedStatus = label("当前连接尚未测速", 14);
        settingsPage.addView(speedStatus);
        settingsPage.addView(sectionTitle("关于 QuantumLink Pro", "面向手表应用的开放互联工具。当前版本 1.1.6"));
        githubStatus=label("尚未检查更新",14);settingsPage.addView(githubStatus);
        githubCheck=button("检查 GitHub 更新",()->checkGithub(true));settingsPage.addView(githubCheck);
        settingsPage.addView(button("使用前必读！！！",()->showGuide(false)));
        MaterialButton githubProject=button("GitHub 开源项目", () -> {
            Intent browser = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/yingnya/QuantumLink"));
            if (browser.resolveActivity(getPackageManager()) != null) startActivity(browser);
        });
        githubProject.setIconResource(R.drawable.ic_github);
        githubProject.setIconSize(dp(18));
        githubProject.setIconPadding(dp(8));
        githubProject.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        settingsPage.addView(githubProject);
        dock = new BottomNavigationView(this);
        dock.getMenu().add(0, 1, 0, "应用").setIcon(android.R.drawable.ic_menu_agenda);
        dock.getMenu().add(0, 2, 1, "设备").setIcon(R.drawable.ic_round_watch);
        dock.getMenu().add(0, 3, 2, "传输").setIcon(android.R.drawable.ic_menu_send);
        dock.getMenu().add(0, 4, 3, "设置").setIcon(R.drawable.ic_settings_gear);
        dock.setOnItemSelectedListener(item -> {
            showPage(item.getItemId());
            scroll.smoothScrollTo(0, 0);
            return true;
        });
        root.addView(dock);
        setContentView(root);
        dock.setSelectedItemId(1);
        int index = preferences.getInt("selected", 0);
        selectForm(library.size() == 0 ? null : library.get(Math.max(0, Math.min(index, library.size() - 1))));
        if(!preferences.getBoolean("importantGuide113",false))showGuide(true);
        if(System.currentTimeMillis()-preferences.getLong("githubCheck113",0L)>24L*60*60*1000)checkGithub(false);
    }

    private void scanProtocol() {
        scan.launch(new ScanOptions().setCaptureActivity(PortraitScanActivity.class)
            .setOrientationLocked(true).setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .addExtra(com.google.zxing.client.android.Intents.Scan.CHARACTER_SET,"UTF-8")
            .setPrompt("将手表二维码放入取景框").setBeepEnabled(false));
    }

    private void showGuide(boolean required) {
        TextView message=label("1. 在手机内部存储根目录 /storage/emulated/0/haps 查找手表的已签名 HAP。没有 haps 文件夹可以自己创建；也可从下载或其他导出目录选择。\n\n2. 找不到 HAP 时检查腕连是否打开了安装后自动删除安装包。如果原安装包已删除，请重新构建、签名，并在手表安装这次生成的完全相同的 HAP。不要仅导入未签名包或与实际安装版本不同的文件。\n\n3. 先扫描手表的协议二维码，打开对应应用卡片；设备页先选择应用，再点「配置当前应用身份」选择已签名 HAP，应用会在本地验证签名、读取实际包名及公开签名公钥。也可以手动填同一签名版本的指纹。无需登录华为开发者账号，不需重置手表。\n\n4. 更新应用时请完成新的 HAP 或有效指纹与全部协议二维码，确认后才替换；取消不会清空现有配置。",16);
        message.setPadding(dp(20),dp(8),dp(20),dp(8));
        ScrollView sc=new ScrollView(this);sc.addView(message);
        new MaterialAlertDialogBuilder(this).setTitle("使用前必读！！！").setView(sc)
            .setCancelable(!required).setPositiveButton("我已阅读",(d,w)->preferences.edit().putBoolean("importantGuide113",true).apply()).show();
    }

    private void checkGithub(boolean manual) {
        if(checkingUpdate)return;
        long now=System.currentTimeMillis();
        if(now-lastUpdateCheck<30000L){githubStatus.setText("请稍后再检查更新");return;}
        checkingUpdate=true;lastUpdateCheck=now;githubCheck.setEnabled(false);
        githubStatus.setText("正在检查 GitHub 发布版本…");
        new Thread(()->{
            GithubUpdate.Result result=GithubUpdate.fetch("1.1.6");
            main.post(()->{
                if(destroyed)return;
                checkingUpdate=false;githubCheck.setEnabled(true);
                if(result.state!=GithubUpdate.State.UNAVAILABLE) preferences.edit().putLong("githubCheck113",System.currentTimeMillis()).apply();
                String info=result.state==GithubUpdate.State.NO_RELEASE?"官方仓库暂无可下载的 QuantumLink Pro APK":result.state==GithubUpdate.State.UNAVAILABLE?"暂时无法访问 GitHub 或识别最新发布，请稍后重试":result.state==GithubUpdate.State.CURRENT?"当前版本已是最新（GitHub："+result.version+"）":"发现官方新版 "+result.version;
                githubStatus.setText(info);
                if(manual && result.state==GithubUpdate.State.NEWER)
                    new MaterialAlertDialogBuilder(this).setTitle(info).setMessage("在浏览器中打开 GitHub 发布的 APK 下载链接，不会自动安装。")
                    .setNegativeButton("稍后",null).setPositiveButton("浏览器下载",(d,w)->{
                        Intent browser=new Intent(Intent.ACTION_VIEW,Uri.parse(result.apkUrl));
                        if(browser.resolveActivity(getPackageManager())!=null)startActivity(browser);
                    }).show();
            });
        },"GitHub release check").start();
    }

    private View sectionTitle(String title, String subtitle) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(0, dp(12), 0, dp(16));
        TextView heading = label(title, 26);
        heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        heading.setTextColor(android.graphics.Color.rgb(62, 41, 48));
        section.addView(heading);
        TextView description = label(subtitle, 14);
        description.setTextColor(android.graphics.Color.rgb(121, 101, 104));
        section.addView(description);
        return section;
    }

    private LinearLayout page(LinearLayout parent) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        parent.addView(section);
        return section;
    }

    private void showPage(int id) {
        appsPage.setVisibility(id == 1 ? View.VISIBLE : View.GONE);
        devicePage.setVisibility(id == 2 ? View.VISIBLE : View.GONE);
        dataPage.setVisibility(id == 3 ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(id == 4 ? View.VISIBLE : View.GONE);
    }

    private void pasteCode() {
        TextInputEditText input = new TextInputEditText(this);
        input.setHint("QL1:…");
        new MaterialAlertDialogBuilder(this).setTitle("导入协议文本").setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("导入", (dialog, which) -> importCode(input.getText().toString()))
                .show();
    }

    private void importCode(String code) {
        importStatus.setVisibility(View.VISIBLE);
        try {
            String joined = qrParts.add(code);
            if (joined == null) {
                importStatus.setText(qrParts.progress());
                return;
            }
            Schema incoming = Schema.parse(joined);
            FormLibrary.Entry imported = library.importCode(joined,
                    preferences.getString(AppState.displayNameKey(incoming.app),""));
            if (imported.schema.hasAppName) preferences.edit()
                    .putString(AppState.displayNameKey(imported.schema.app), imported.schema.appName).apply();
            selectForm(imported);
            saveLibrary();
            importStatus.setText("表单已导入");
            if(addingFromDevice){
                addingFromDevice=false;
                dock.setSelectedItemId(2);
                if(!preferences.contains(fingerprintKey(imported.schema.app)))setupPeer();
            }
        } catch (Exception error) {
            importStatus.setText("二维码未导入\n" + error.getMessage());
        }
    }

    private void addDeviceApp(){
        addingFromDevice=true;
        dock.setSelectedItemId(1);
        scanProtocol();
    }
    private void chooseApp() {
        if(watch!=null)return;
        Map<String, FormLibrary.Entry> apps = new LinkedHashMap<>();
        for (int i = 0; i < library.size(); i++) {
            FormLibrary.Entry entry = library.get(i);
            if (!apps.containsKey(entry.schema.app)) apps.put(entry.schema.app, preferredForm(entry.schema.app));
        }
        List<FormLibrary.Entry> entries = new ArrayList<>(apps.values());
        if(entries.isEmpty()){addDeviceApp();return;}
        String[] names = new String[entries.size()+1];
        for (int i = 0; i < entries.size(); i++) {
            Schema app = entries.get(i).schema;
            names[i] = displayName(app.app) + "\n" + app.app
                + (preferences.contains(fingerprintKey(app.app))?" · 已配置":" · 待配置")
                + (schema!=null&&schema.app.equals(app.app)?" · 当前":"");
        }
        names[entries.size()]="＋ 添加应用（扫描协议二维码）";
        new MaterialAlertDialogBuilder(this).setTitle("选择应用")
                .setItems(names, (dialog, index) -> {
                    if(index==entries.size()){addDeviceApp();return;}
                    FormLibrary.Entry entry=entries.get(index);
                    selectForm(entry);saveLibrary();
                    dock.setSelectedItemId(2);
                    if(!preferences.contains(fingerprintKey(entry.schema.app)))setupPeer();
                }).setNegativeButton("取消", null).show();
    }

    private void chooseForm() {
        if (schema == null) {
            output.setText("请先扫描手表应用的协议二维码");
            return;
        }
        List<FormLibrary.Entry> entries = new ArrayList<>();
        for (int i = 0; i < library.size(); i++) {
            FormLibrary.Entry entry = library.get(i);
            if (entry.schema.app.equals(schema.app)) entries.add(entry);
        }
        String[] choices = new String[entries.size()];
        for (int i = 0; i < choices.length; i++) {
            Schema item = entries.get(i).schema;
            choices[i] = item.name + " · " + (item.direction.equals("send") ? "手表发送" : "手表接收");
        }
        new MaterialAlertDialogBuilder(this).setTitle("选择协议")
                .setSingleChoiceItems(choices, entries.indexOf(selected), (dialog, index) -> {
                    selectForm(entries.get(index));
                    saveLibrary();
                    dialog.dismiss();
                }).setNegativeButton("取消", null).show();
    }

    private void removeSelected() {
        FormLibrary.Entry entry = selected;
        if (entry == null) return;
        new MaterialAlertDialogBuilder(this).setTitle("删除「" + entry.schema.name + "」？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {
                    int index = library.indexOf(entry);
                    library.remove(entry);
                    selectForm(library.size() == 0 ? null : library.get(Math.min(index, library.size() - 1)));
                    saveLibrary();
                }).show();
    }

    private FormLibrary.Entry preferredForm(String app) {
        return AppState.preferred(library,app,preferences.getString(AppState.selectedKey(app),""));
    }

    private void openSavedApp(String app) {
        FormLibrary.Entry e=preferredForm(app);
        if(e==null)return;
        selectForm(e);
        saveLibrary();
        dock.setSelectedItemId(3);
    }

    private String displayName(String app) {
        return AppState.displayName(library, app, preferences.getString(AppState.displayNameKey(app), ""));
    }

    private String syncLabel(String app) {
        String fingerprint = preferences.getString(fingerprintKey(app), "");
        long time = preferences.getLong(AppState.syncKey(app, fingerprint), 0L);
        if (time <= 0) return "尚未同步";
        return "最近同步 · " + java.text.DateFormat.getDateTimeInstance(
                java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new java.util.Date(time));
    }

    private void markSynced(String app, String fingerprint) {
        String key = AppState.syncKey(app, fingerprint);
        preferences.edit().putLong(key, AppState.syncTime(preferences.getLong(key, 0L),
                System.currentTimeMillis())).apply();
        refreshAppCards();
    }

    private int ink(int r,int g,int b) { return android.graphics.Color.rgb(r,g,b); }

    private TextView cardText(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return t;
    }

    private void refreshAppCards() {
        if(appCards==null)return;
        appCards.removeAllViews();
        java.util.LinkedHashSet<String> apps=new java.util.LinkedHashSet<>();
        for(int i=0;i<library.size();i++)apps.add(library.get(i).schema.app);
        forms.setText(apps.size()+" 个应用 · "+library.size()+" / "+FormLibrary.LIMIT+" 份协议");
        if (apps.isEmpty()) {
            TextView empty=label("暂时还没有应用。\n扫描手表上的协议二维码即可添加。",15);
            empty.setTextColor(ink(121,101,104));
            empty.setPadding(dp(18),dp(24),dp(18),dp(24));
            appCards.addView(empty);
        }
        for(String app:apps) {
            FormLibrary.Entry e=preferredForm(app);
            if(e==null)continue;
            boolean configured=!preferences.getString(fingerprintKey(app),"").isEmpty();
            String status=configured?"指纹已配置":"待配置指纹";
            MaterialCardView card = new MaterialCardView(this);
            card.setRadius(dp(22)); card.setCardElevation(dp(1));
            card.setStrokeWidth(dp(1)); card.setStrokeColor(ink(232,216,219));
            card.setCardBackgroundColor(ink(255,252,251));
            card.setRippleColor(ColorStateList.valueOf(0x20805E66));
            LinearLayout.LayoutParams cardParams=new LinearLayout.LayoutParams(-1,-2);
            cardParams.setMargins(0,dp(4),0,dp(14));
            card.setLayoutParams(cardParams);
            LinearLayout body=new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(20),dp(19),dp(20),dp(18));
            TextView title=cardText(displayName(app),23,ink(62,41,48),true);
            title.setMaxLines(2); title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            body.addView(title);
            TextView pkg=cardText(app,14,ink(104,83,90),false);
            pkg.setPadding(0,dp(6),0,0);
            pkg.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            body.addView(pkg);
            TextView recent=cardText(syncLabel(app),14,ink(96,79,84),false);
            recent.setPadding(0,dp(9),0,dp(15));
            body.addView(recent);
            View rule=new View(this); rule.setBackgroundColor(ink(241,226,228));
            body.addView(rule,new LinearLayout.LayoutParams(-1,dp(1)));
            LinearLayout footer=new LinearLayout(this);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            footer.setPadding(0,dp(13),0,0);
            TextView badge=cardText(status,12,configured?ink(44,90,66):ink(110,68,41),true);
            android.graphics.drawable.GradientDrawable pill=new android.graphics.drawable.GradientDrawable();
            pill.setCornerRadius(dp(14));
            pill.setColor(configured?ink(225,242,232):ink(252,235,219));
            badge.setBackground(pill);
            badge.setPadding(dp(10),dp(6),dp(10),dp(6));
            footer.addView(badge);
            TextView next=cardText("打开传输  ›",13,ink(128,94,102),true);
            next.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            footer.addView(next,new LinearLayout.LayoutParams(0,-2,1));
            body.addView(footer);
            card.addView(body);
            card.setClickable(true); card.setFocusable(true);
            card.setContentDescription(displayName(app)+"，"+app+"，"+syncLabel(app)+"，"+status+"，打开传输");
            card.setOnClickListener(v->openSavedApp(app));
            appCards.addView(card);
        }
    }

    private void saveLibrary() {
        SharedPreferences.Editor editor=preferences.edit().putString("catalog", library.save())
                .putInt("selected", library.indexOf(selected));
        if(selected!=null)editor.putString(AppState.selectedKey(selected.schema.app),AppState.formKey(selected.schema));
        editor.apply();
        refreshAppCards();
    }

    private void selectForm(FormLibrary.Entry entry) {
        if (watch != null && (entry == null || !watch.peer.app.equals(entry.schema.app))) {
            stopWatch("表单目标已切换，请连接对应的手表应用");
        }
        if (entry != selected || entry == null) {
            if(session!=null)session.cancelPull("");
            selected = entry;
            schema = entry == null ? null : entry.schema;
            heading.setText(schema == null ? "尚未导入表单" : schema.appName + "\n" + schema.app
                    + "\n手表接收：" + (hasDirection(schema.app, "receive") ? "已配置" : "请扫描接收协议")
                    + "   手表发送：" + (hasDirection(schema.app, "send") ? "已配置" : "请扫描发送协议"));
            output.setText("");
            form.removeAllViews();
            inputs.clear();
            send.setText(AppPresentation.sendAction(schema));
            if (schema != null && schema.direction.equals("receive")) { renderFields(); restoreDraft(); }
            updateBudget();
            if (schema != null) receivedView.setText(preferences.getString("received:" + schema.app, "尚未收到手表数据"));
        }
        removeForm.setEnabled(schema != null);
        preview.setEnabled(schema != null && schema.direction.equals("receive"));
        saveDraftButton.setEnabled(schema!=null && "receive".equals(schema.direction));
        clearDraftButton.setEnabled(schema!=null && "receive".equals(schema.direction));
        refreshAppCards();
        refreshConnectionButtons();
    }

    private boolean hasDirection(String app, String direction) {
        for (int i = 0; i < library.size(); i++) {
            Schema item = library.get(i).schema;
            if (item.app.equals(app) && item.direction.equals(direction)) return true;
        }
        return false;
    }

    private TextView topBudget, bottomBudget;

    private void updateBudget() {
        if (topBudget == null || bottomBudget == null) return;
        if (schema == null || !"receive".equals(schema.direction)) {
            topBudget.setVisibility(View.GONE); bottomBudget.setVisibility(View.GONE); return;
        }
        topBudget.setVisibility(View.VISIBLE); bottomBudget.setVisibility(View.VISIBLE);
        try {
            Map<String,Object> values = collectValues(false);
            long id = Math.max(System.currentTimeMillis(), lastId + 1);
            JSONObject data = new JSONObject();
            for (Map.Entry<String,Object> v : values.entrySet()) data.put(v.getKey(), v.getValue());
            JSONObject body = new JSONObject().put("t",schema.type).put("id",id).put("data",data);
            int used = body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            boolean valid = true;
            try { schema.encode(id,values); } catch (Exception e) { valid=false; }
            String text = "整份消息 · " + used + " / " + schema.maxBodyBytes + " UTF-8 B" +
                (used > schema.maxBodyBytes ? " （已超上限，无法发送）" : valid ? "" : " （填写完成后校验）");
            topBudget.setText(text); bottomBudget.setText(text);
            int color = used > schema.maxBodyBytes ? android.graphics.Color.rgb(171,32,43) : android.graphics.Color.rgb(62,41,48);
            topBudget.setTextColor(color); bottomBudget.setTextColor(color);
        } catch (Exception e) {
            topBudget.setText("整份消息上限 " + schema.maxBodyBytes + " UTF-8 B");
            bottomBudget.setText(topBudget.getText());
        }
    }

    private void watchBudget(android.widget.EditText input) {
        input.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence text,int start,int count,int after) {}
            public void onTextChanged(CharSequence text,int start,int before,int count) { updateBudget(); }
            public void afterTextChanged(android.text.Editable text) {}
        });
    }

    private void renderFields() {
        boolean medical = Schema.MEDICAL_CARD.equals(schema.type);
        form.addView(label(schema.name+" · "+schema.fields.size()+" 项（可上下滑动填写）",18));
        if (medical) {
            form.addView(label("不确定的信息可以留空。所有字段整表发送一次；留空表示该项未填写。", 14));
        }
        send.setText(AppPresentation.sendAction(schema));
        for (Schema.Field field : schema.fields) {
            if ("e".equals(field.kind)) {
                form.addView(label(field.label, 15));
                Spinner input = new Spinner(this);
                ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                        android.R.layout.simple_spinner_item, field.choices);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                input.setAdapter(adapter);
                form.addView(input);
                inputs.put(field.key, input);
                input.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    public void onItemSelected(android.widget.AdapterView<?> parent, View view, int pos,long id) { updateBudget(); }
                    public void onNothingSelected(android.widget.AdapterView<?> parent) { updateBudget(); }
                });
            } else if ("b".equals(field.kind)) {
                MaterialSwitch input = new MaterialSwitch(this);
                input.setText(field.label);
                form.addView(input);
                inputs.put(field.key, input);
                input.setOnCheckedChangeListener((button, checked) -> updateBudget());
            } else {
                TextInputLayout box = new TextInputLayout(this);
                box.setHint(field.label);
                if ("s".equals(field.kind)) {
                    box.setCounterEnabled(true);
                    box.setCounterMaxLength(field.limit);
                    if (medical && "sex".equals(field.key)) box.setHelperText("男 / 女 / 留空");
                    if (medical && "blood".equals(field.key)) box.setHelperText("A+ / A- / B+ / B- / AB+ / AB- / O+ / O- / 不详 / 留空");
                }
                TextInputEditText input = new TextInputEditText(box.getContext());
                input.setInputType("i".equals(field.kind)
                        ? InputType.TYPE_CLASS_NUMBER
                        : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                box.addView(input);
                form.addView(box);
                inputs.put(field.key, input);
                watchBudget(input);
            }
        }
    }

    private String fingerprintKey(String app) { return AppState.fingerprintKey(app); }

    private String draftKey() { return AppState.draftKey(schema, preferences.getString(fingerprintKey(schema.app),"")); }

    private void restoreDraft() {
        if(schema==null)return;
        Map<String,Object> values=AppState.restore(schema,preferences.getString(draftKey(),"{}"));
        if(values.isEmpty()&&selected!=null&&selected.code.equals(preferences.getString(AppState.migratedKey(draftKey()),"")))
            values=AppState.partial(schema,preferences.getString(draftKey(),"{}"));
        applyValues(values);
    }
    private void applyValues(Map<String,Object> values) {
        if(values.isEmpty()||schema==null)return;
        for(Schema.Field field:schema.fields){
            if(!values.containsKey(field.key))continue;
            View view=inputs.get(field.key); Object value=values.get(field.key);
            if(view instanceof Spinner) ((Spinner)view).setSelection(field.choices.indexOf(value));
            else if(view instanceof MaterialSwitch) ((MaterialSwitch)view).setChecked(Boolean.TRUE.equals(value));
            else if(view instanceof TextInputEditText) ((TextInputEditText)view).setText(String.valueOf(value));
        }
        updateBudget();
    }

    private void saveDraft() {
        if(schema==null || !"receive".equals(schema.direction))return;
        try {
            final String key=draftKey();
            final String data=formMessage().getJSONObject("data").toString();
            new MaterialAlertDialogBuilder(this).setTitle("保存表单草稿")
                .setMessage("仅保存在本机此应用与对应签名身份下，不会自动发送。若含个人信息，请谨慎保存。")
                .setNegativeButton("取消",null)
                .setPositiveButton("保存",(d,w)->{preferences.edit().putString(key,data).remove(AppState.migratedKey(key)).apply();output.setText("已保存此表单的本机草稿");}).show();
        }catch(Exception e){output.setText(e.getMessage());}
    }

    private void clearDraft() {
        if(schema==null || !"receive".equals(schema.direction))return;
        final String key=draftKey();
        new MaterialAlertDialogBuilder(this).setTitle("清除此表单草稿？")
            .setMessage("只清除当前应用、签名身份和协议的草稿，不删除指纹或其他应用。")
            .setNegativeButton("取消",null)
            .setPositiveButton("清除",(d,w)->{preferences.edit().remove(key).remove(AppState.migratedKey(key)).apply();output.setText("已清除此草稿");}).show();
    }

    private void setupPeer() {
        if(schema==null)return;
        chooseIdentity(schema.app,false);
    }

    private void chooseIdentity(String app, boolean updating) {
        String[] choices=updating?new String[]{"导入新签名 HAP","手动填写新指纹","沿用当前已配置指纹（仅更新表单）"}:
            new String[]{"导入已签名 HAP（推荐）","手动填写指纹"};
        new MaterialAlertDialogBuilder(this).setTitle(updating?"第一步：确认新应用签名身份":"设置手表应用指纹")
            .setItems(choices,(d,index)->{
                if(index==0){hapTarget=app;hapForUpdate=updating;hapPicker.launch(new String[]{"*/*"});}
                else if(index==1)manualIdentity(app,updating);
                else {
                    String current=preferences.getString(fingerprintKey(app),"");
                    try{new PeerIdentity(app,current);reusedIdentityForUpdate=true;identityChosen(app,current,true);}
                    catch(Exception e){cancelUpdate("尚未配置有效指纹，请先导入 HAP");}
                }
            }).setNegativeButton("取消",(d,w)->{if(updating)cancelUpdate("已取消更新，原配置保留");})
            .setOnCancelListener(d->{if(updating)cancelUpdate("已取消更新，原配置保留");}).show();
    }

    private void manualIdentity(String app,boolean updating) {
        TextInputEditText input=new TextInputEditText(this);
        input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setHint(app+"_…");input.setText(preferences.getString(fingerprintKey(app),""));
        androidx.appcompat.app.AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle("手动填写应用指纹")
            .setMessage("仅填写已安装手表应用的包名_签名公钥，不是开发者 ID 或证书 SHA-256。")
            .setView(input).setNegativeButton("取消",(d,w)->{if(updating)cancelUpdate("已取消更新，原配置保留");})
            .setOnCancelListener(d->{if(updating)cancelUpdate("已取消更新，原配置保留");}).setPositiveButton("确认",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                HapIdentity value=HapIdentity.manual(input.getText().toString());
                if(!value.app.equals(app))throw new IllegalArgumentException("包名与当前应用不一致");
                dialog.dismiss();identityChosen(app,value.fingerprint,updating);
            }catch(Exception e){input.setError(e.getMessage());}
        }));dialog.show();
    }

    private void parseHap(Uri uri,String app,boolean updating) {
        connection.setText("正在本地验证 HAP 签名和包名…");
        new Thread(()->{
            try(java.io.InputStream stream=getContentResolver().openInputStream(uri)){
                if(stream==null)throw new java.io.IOException("无法读取文件");
                HapIdentity identity=HapIdentity.read(stream);
                if(!app.equals(identity.app))throw new java.io.IOException("HAP 实际包名 "+identity.app+" 与当前应用不一致");
                main.post(()->{if(!destroyed)identityChosen(app,identity.fingerprint,updating);});
            }catch(Exception e){main.post(()->{if(destroyed)return;if(updating)cancelUpdate("HAP 无法导入，原配置保留");connection.setText("HAP 导入失败："+e.getMessage());});}
        },"local HAP identity").start();
    }

    private void identityChosen(String app,String value,boolean updating) {
        if(updating){
            if(updateOriginal==null||!updateOriginal.schema.app.equals(app))return;
            stagedFingerprint=value;
            new MaterialAlertDialogBuilder(this).setTitle("第二步：扫描新版协议二维码")
                .setMessage("当前配置仍保留。请扫描这次安装的版本上的全部二维码，完成后确认替换。")
                .setPositiveButton("开始扫描",(d,w)->scanProtocol()).setNegativeButton("取消",(d,w)->cancelUpdate("已取消更新，原配置保留"))
                .setOnCancelListener(d->cancelUpdate("已取消更新，原配置保留")).show();
            return;
        }
        if(schema==null||!schema.app.equals(app))return;
        String former=preferences.getString(fingerprintKey(app),"");
        if(!former.equals(value)&&watch!=null&&watch.peer.app.equals(app))stopWatch("应用身份已修改，请重新连接");
        preferences.edit().putString(fingerprintKey(app),value).apply();
        refreshAppCards();
        if(!former.isEmpty()&&!former.equals(value)&&"receive".equals(schema.direction)){
            form.removeAllViews();inputs.clear();renderFields();restoreDraft();updateBudget();
        }
        connection.setText("已保存当前应用签名身份");
        refreshConnectionButtons();
    }

    private void beginUpdate(){
        if(selected==null)return;
        if(updateOriginal!=null){cancelUpdate("已取消上次更新，原配置保留");}
        updateOriginal=selected;stagedFingerprint=null;reusedIdentityForUpdate=false;updateQr.reset();
        chooseIdentity(selected.schema.app,true);
    }
    private void cancelUpdate(String reason){
        updateOriginal=null;stagedFingerprint=null;updateQr.reset();
        output.setText(reason);importStatus.setText(reason);importStatus.setVisibility(View.VISIBLE);
    }
    private void importUpdateCode(String code){
        FormLibrary.Entry old=updateOriginal;
        if(old==null||stagedFingerprint==null)return;
        try{
            String joined=updateQr.add(code);
            if(joined==null){
                new MaterialAlertDialogBuilder(this).setTitle(updateQr.progress()).setMessage("请继续扫描同一份新版表单的剩余二维码。")
                    .setPositiveButton("继续扫描",(d,w)->scanProtocol()).setNegativeButton("取消",(d,w)->cancelUpdate("已取消更新，原配置保留"))
                    .setOnCancelListener(d->cancelUpdate("已取消更新，原配置保留")).show();return;
            }
            Schema next=Schema.parse(joined);
            boolean renamed=library.nameConflict(next,preferences.getString(AppState.displayNameKey(next.app),""));
            if(renamed && reusedIdentityForUpdate)
                throw new IllegalArgumentException("同包名但应用名称不同，请重新开始更新，导入实际已签名 HAP 或手动核对新指纹；原配置保留。");
            FormLibrary staged=library.replacement(old,joined);
            String fp=stagedFingerprint;
            new MaterialAlertDialogBuilder(this).setTitle("确认更新 "+displayName(old.schema.app))
                .setMessage("新版协议："+next.name+" · "+next.fields.size()+" 项。仅在确认后更新当前配置。"
                    +(renamed
                    ?"\n此二维码应用名称不同，但包名相同；确认后将更改当前卡片，不能创建独立应用。请确保手表已安装正确的 HAP，并重新核对指纹。相同签名下原表单兼容字段仍会保留，发送前请核对。其他协议请核对后更新；不会自动删除其他应用或它们的草稿。"
                    :"同一签名身份下兼容字段会保留；不同身份不会复用旧凭证或草稿。"))
                .setPositiveButton("更新",(d,w)->commitUpdate(old,staged,fp))
                .setNegativeButton("取消",(d,w)->cancelUpdate("已取消更新，原配置保留"))
                .setOnCancelListener(d->cancelUpdate("已取消更新，原配置保留")).show();
        }catch(Exception e){cancelUpdate("更新失败，原配置保留："+e.getMessage());}
    }
    private void commitUpdate(FormLibrary.Entry old,FormLibrary staged,String fp){
        if(old!=updateOriginal||selected!=old||library.indexOf(old)<0){cancelUpdate("当前表单已变化，原配置保留");return;}
        int index=library.indexOf(old);FormLibrary.Entry next=staged.get(index);String app=next.schema.app;
        String previousFp=preferences.getString(fingerprintKey(app),"");
        Map<String,Object> live=new LinkedHashMap<>();
        try{
            SharedPreferences.Editor editor=preferences.edit().putString("catalog",staged.save()).putInt("selected",index)
                .putString(fingerprintKey(app),fp).putString(AppState.selectedKey(app),AppState.formKey(next.schema));
            if(next.schema.hasAppName)editor.putString(AppState.displayNameKey(app),next.schema.appName);
            if(previousFp.equals(fp)){
                String oldKey=AppState.draftKey(old.schema,fp),newKey=AppState.draftKey(next.schema,fp);
                Map<String,Object> oldDraft=AppState.restore(old.schema,preferences.getString(oldKey,"{}"));
                if(oldDraft.isEmpty()&&old.code.equals(preferences.getString(AppState.migratedKey(oldKey),"")))
                    oldDraft=AppState.partial(old.schema,preferences.getString(oldKey,"{}"));
                Map<String,Object> compatible=AppState.compatible(old.schema,next.schema,oldDraft);
                if(!compatible.isEmpty())editor.putString(newKey,new JSONObject(compatible).toString()).putString(AppState.migratedKey(newKey),next.code);
                // If no compatible saved fields, don't misapply the old schema's draft.
                else if(oldKey.equals(newKey))editor.remove(newKey).remove(AppState.migratedKey(newKey));
                if("receive".equals(old.schema.direction)&&"receive".equals(next.schema.direction))
                    live=AppState.compatible(old.schema,next.schema,collectValues(false));
            }
            // Persist catalog + identity + selected protocol + migrated draft together.
            if(!editor.commit()){cancelUpdate("保存更新失败，请重试");return;}
            if(watch!=null)stopWatch("应用配置已更新，请重新连接");
            library=staged;updateOriginal=null;stagedFingerprint=null;updateQr.reset();
            selectForm(next);
            if(!live.isEmpty())applyValues(live);
            saveLibrary();output.setText("更新完成，请重新连接手表");refreshAppCards();dock.setSelectedItemId(3);
        }catch(Exception e){cancelUpdate("更新未完成："+e.getMessage());}
    }

    private void connectOrDisconnect() {
        if (watch != null) {
            stopWatch("已断开手表");
            return;
        }
        if (schema == null) return;
        if (!preferences.contains(fingerprintKey(schema.app))) {
            setupPeer();
            return;
        }
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            chooseDevice();
        }
    }

    private void chooseDevice() {
        if (schema == null || watch != null) return;
        try {
            BluetoothManager manager = getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                connection.setText(adapter == null ? "手机没有蓝牙适配器" : "请先开启手机蓝牙");
                return;
            }
            List<BluetoothDevice> devices = new ArrayList<>(adapter.getBondedDevices());
            if (devices.isEmpty()) {
                connection.setText("请先在系统蓝牙中配对手表");
                return;
            }
            devices.sort(Comparator.comparing(BluetoothDevice::getAddress));
            String[] names = new String[devices.size()];
            for (int i = 0; i < names.length; i++) {
                BluetoothDevice device = devices.get(i);
                String name = device.getName();
                names[i] = (name == null ? "蓝牙设备" : name) + "\n" + device.getAddress();
            }
            new MaterialAlertDialogBuilder(this).setTitle("选择已配对的手表")
                    .setItems(names, (dialog, index) -> startWatch(devices.get(index)))
                    .setNegativeButton("取消", null).show();
        } catch (SecurityException e) {
            connection.setText("需要附近设备权限才能连接手表");
        }
    }

    private void startWatch(BluetoothDevice device) {
        if (schema == null || watch != null) return;
        try {
            PeerIdentity peer = new PeerIdentity(schema.app, preferences.getString(fingerprintKey(schema.app), ""));
            watch = new WatchConnection(peer, device);
            refreshConnectionButtons();
            watch.client.connectBr(device);
        } catch (IllegalArgumentException | SecurityException error) {
            stopWatch("请检查手表应用指纹和蓝牙权限");
        }
    }

    private void stopWatch(String reason) {
        WatchConnection previous = watch;
        watch = null;
        if (previous != null) previous.client.close();
        if (session != null) {main.removeCallbacks(session.timeout);session.cancelPull("");}
        session = null;
        if (transfer != null) transfer.cancel();
        transfer = null;
        if (fileTransfer != null) fileTransfer.cancel();
        fileTransfer = null;
        if (speedCheck != null) speedCheck.cancel();
        speedCheck = null;
        measuredSpeed = 0;
        speedStatus.setText("当前连接尚未测速");
        connectionSpeed.setText("当前连接尚未测速");
        authenticatedPeer = null;
        connection.setText(reason);
        refreshConnectionButtons();
    }

    private boolean hasFileCapability(String app) {
        for (int i = 0; i < library.size(); i++) {
            Schema item = library.get(i).schema;
            if (item.app.equals(app) && item.acceptsFiles) return true;
        }
        return false;
    }

    private void startFile(Uri uri) {
        if (session == null || !session.ready || watch == null || session.pulling()) {
            output.setText("请先连接手表应用");
            return;
        }
        if (!hasFileCapability(watch.peer.app)) {
            output.setText("请扫描该应用的文件接收二维码");
            return;
        }
        if ((transfer != null && transfer.active()) || (speedCheck != null && speedCheck.active())
                || (fileTransfer != null && fileTransfer.active())) {
            output.setText("请等待当前传输或测速完成");
            return;
        }
        String name = "file";
        long length = -1;
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex);
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) length = cursor.getLong(sizeIndex);
            }
        } catch (Exception error) {
            output.setText("无法读取文件信息");
            return;
        }
        if (name == null || name.trim().isEmpty()) name = "file";
        if (name.length() > 80) {
            int end = 80;
            if (Character.isHighSurrogate(name.charAt(end - 1))) end--;
            name = name.substring(0, end);
        }
        final String fileName = name;
        final long fileSize = length;
        if (fileSize > 400L * 1024) {
            new MaterialAlertDialogBuilder(this).setTitle("文件较大")
                    .setMessage("建议使用不超过 400 KiB 的文件，较大文件传输时间较长。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("继续发送", (dialog, which) -> sendFile(uri, fileName, fileSize))
                    .show();
        } else sendFile(uri, fileName, fileSize);
    }

    private void sendFile(Uri uri, String name, long size) {
        if (session == null || !session.ready || watch == null || session.pulling()
                || !hasFileCapability(watch.peer.app)
                || (fileTransfer != null && fileTransfer.active())
                || (transfer != null && transfer.active())
                || (speedCheck != null && speedCheck.active())) return;
        long id = (new java.security.SecureRandom().nextLong() & ((1L << 53) - 1));
        if (id == 0) id = 1;
        final PeerIdentity filePeer = watch.peer;
        fileTransfer = new FileTransfer(session.transport::send,
                () -> getContentResolver().openInputStream(uri),
                (status, active) -> { output.setText(status); updateSendButton(); },
                id, name, size, measuredSpeed, () -> markSynced(filePeer.app, filePeer.fingerprint));
        fileTransfer.start();
        updateSendButton();
    }

    private void refreshConnectionButtons() {
        connect.setText(watch == null ? "连接已配对的手表" : "断开手表");
        connect.setEnabled(watch != null || schema != null);
        peerSetup.setText(AppPresentation.appAction(library.size()));
        peerSetup.setEnabled(watch == null);
        if(selectedAppView!=null)selectedAppView.setText(schema==null?"尚未选择应用":
            AppPresentation.target(displayName(schema.app),schema.app,preferences.contains(fingerprintKey(schema.app))));
        if(configureApp!=null){
            configureApp.setVisibility(schema==null?View.GONE:View.VISIBLE);
            configureApp.setEnabled(schema!=null&&watch==null);
            configureApp.setText(schema!=null&&preferences.contains(fingerprintKey(schema.app))?"查看 / 更改当前应用身份":"配置当前应用身份");
        }
        updateSendButton();
    }

    private final class WatchConnection implements DirectClient.Ui {
        final BluetoothDevice device;
        final PeerIdentity peer;
        final DirectClient client;

        WatchConnection(PeerIdentity peer, BluetoothDevice device) {
            this.peer = peer;
            this.device = device;
            client = new DirectClient(MainActivity.this, peer, this);
        }

        private void current(Runnable task) {
            main.post(() -> { if (watch == this) task.run(); });
        }

        @Override public void log(String message) { }
        @Override public void state(String status) {
            current(() -> { if (session == null) connection.setText(status); });
        }
        @Override public void onChannelReady() {
            current(() -> { if (client.isChannel()) client.probe(); });
        }
        @Override public void onProbeReady() {
            current(() -> { if (client.isChannel()) client.authenticate(); });
        }
        @Override public void onAuthenticated() {
            current(() -> { if (client.isPaired()) client.ping(); });
        }
        @Override public void onPong() {
            current(() -> {
                if (!client.isPaired() || !client.isChannel() || session != null) return;
                session = new AuthenticatedSession(peer.app, peer.fingerprint, client::sendApplication);
                session.start();
            });
        }
        @Override public void onMessage(JSONObject message) {
            current(() -> { if (session != null) session.receive(message); });
        }
        @Override public void onDisconnected() {
            current(() -> stopWatch("连接已断开，请检查手表和蓝牙后重试"));
        }
        @Override public void onSetupFailed(String reason) {
            current(() -> stopWatch(reason));
        }
        @Override public void onAuthRejected() {
            current(() -> {
                stopWatch("身份认证未通过");
                new MaterialAlertDialogBuilder(MainActivity.this).setTitle("身份认证未通过")
                        .setMessage("可清除 Quantum Link 为这块手表保存的本地凭据并重连。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("清除并重连", (dialog, which) -> {
                            if(watch!=null || schema==null || !schema.app.equals(peer.app) ||
                                !peer.fingerprint.equals(preferences.getString(fingerprintKey(peer.app),"")))return;
                            DirectClient.clearLocal(MainActivity.this, device.getAddress(), peer);
                            startWatch(device);
                        }).show();
            });
        }
    }

    private void previewMessage() {
        try {
            org.json.JSONObject message = formMessage();
            output.setText(message.toString(2) + "\n\n"
                    + "传输计划 · " + MessageParts.split(message, schema.maxBodyBytes).size() + " 片");
        } catch (Exception error) {
            output.setText(error.getMessage());
        }
    }

    private Map<String,Object> collectValues(boolean strict) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Schema.Field field : schema.fields) {
            View input = inputs.get(field.key);
            if (input instanceof Spinner) {
                values.put(field.key, ((Spinner) input).getSelectedItem());
            } else if (input instanceof MaterialSwitch) {
                values.put(field.key, ((MaterialSwitch) input).isChecked());
            } else {
                String value = input instanceof TextInputEditText ? ((TextInputEditText) input).getText().toString() : "";
                if ("i".equals(field.kind)) {
                    try { values.put(field.key, Integer.parseInt(value)); }
                    catch (NumberFormatException error) {
                        if (strict) throw new IllegalArgumentException(field.label + "需要整数");
                        values.put(field.key,value);
                    }
                } else values.put(field.key, value);
            }
        }
        return values;
    }

    private org.json.JSONObject formMessage() throws org.json.JSONException {
        Map<String,Object> values = collectValues(true);
        lastId = Math.max(System.currentTimeMillis(), lastId + 1);
        return schema.encode(lastId, values);
    }

    private void fetchForm(){
        if(session==null||!session.ready||schema==null||!"receive".equals(schema.direction)||
            !schema.app.equals(authenticatedPeer)||!idleForForm())return;
        session.fetch(schema);
    }
    private boolean idleForForm(){
        return (transfer!=null&&!transfer.active())&&(fileTransfer==null||!fileTransfer.active())&&
            (speedCheck==null||!speedCheck.active())&&(session==null||!session.pulling());
    }
    private void offerSnapshot(AuthenticatedSession from,FormPull pull,JSONObject data){
        if(data==null||session!=from||schema!=pull.schema)return;
        Map<String,Object> values=new LinkedHashMap<>();
        try{for(Schema.Field field:pull.schema.fields)values.put(field.key,data.get(field.key));}
        catch(Exception e){return;}
        new MaterialAlertDialogBuilder(this).setTitle("已获取手表上的完整表单")
            .setMessage("是否用手表的 "+values.size()+" 项信息填入当前编辑表单？这会替换当前未保存的编辑内容；不会自动保存草稿或发送回手表。")
            .setNegativeButton("保留当前编辑",(d,w)->output.setText("已保留当前编辑"))
            .setPositiveButton("填入表单",(d,w)->{
                if(session!=from||schema!=pull.schema){output.setText("当前应用已切换，未填入");return;}
                applyValues(values);output.setText("已填入手表当前信息，修改后可手动发送");
            }).show();
    }

    private interface MessageTransport {
        void send(JSONObject message, Consumer<Exception> completion);
    }

    private final class AuthenticatedSession {
        private final String peer;
        private final String fingerprint;
        private final MessageTransport transport;
        private final SessionCheck check;
        private boolean ready;
        private final Incoming incoming;
        private FormPull activePull;
        private final java.util.LinkedHashMap<Long,FormPull> pulls=new java.util.LinkedHashMap<>();
        private final Runnable pullTimeout=()->cancelPull("手表没有返回整份表单，旧版应用可能不支持获取信息");
        boolean pulling(){return activePull!=null&&activePull.pending();}
        void cancelPull(String status){
            if(activePull!=null){activePull.cancel();activePull=null;main.removeCallbacks(pullTimeout);if(!status.isEmpty())output.setText(status);updateSendButton();}
        }
        void fetch(Schema target){
            if(pulling())return;
            try{
                lastId=Math.max(System.currentTimeMillis(),lastId+1);
                FormPull pull=new FormPull(target,lastId);
                activePull=pull;pulls.put(pull.id,pull);
                while(pulls.size()>8)pulls.remove(pulls.keySet().iterator().next());
                output.setText("正在从手表读取整份表单…");updateSendButton();
                main.postDelayed(pullTimeout,20000);
                transport.send(pull.request(),error->main.post(()->{
                    if(error!=null&&session==this&&activePull==pull)cancelPull("读取请求发送失败");
                }));
            }catch(Exception e){cancelPull("无法请求表单");}
        }
        private final Runnable timeout = () -> fail("手表应用未回复，请打开表单二维码页后重连");

        private AuthenticatedSession(String peer, String fingerprint, MessageTransport transport) {
            this.peer = peer;
            this.fingerprint = fingerprint;
            this.transport = transport;
            this.check = new SessionCheck(peer);
            this.incoming = new Incoming(library, peer, (app, incomingSchema, message) -> {
                String key = "received:" + app;
                String value = incomingSchema.name + "\n" + message.optJSONObject("data").toString();
                String timeKey = AppState.syncKey(app, fingerprint);
                boolean saved = preferences.edit().putString(key, value)
                        .putLong(timeKey, AppState.syncTime(preferences.getLong(timeKey,0L),System.currentTimeMillis())).commit();
                if (saved) refreshAppCards();
                if (saved && schema != null && schema.app.equals(app)) receivedView.setText(value);
                return saved;
            });
        }

        private void start() {
            connection.setText("设备会话已建立，正在确认手表应用");
            main.postDelayed(timeout, 8000);
            try {
                transport.send(check.request(), error -> {
                    if (error != null) main.post(() -> {
                        if (!ready) fail("无法向手表应用发送确认请求");
                    });
                });
            } catch (Exception error) {
                fail("无法向手表应用发送确认请求");
            }
        }

        private void receive(JSONObject message) {
            if (ready) {
                if (message.optString("t").startsWith("qlf_")) {
                    if (fileTransfer != null) fileTransfer.receive(message);
                } else if ("qls_ack".equals(message.optString("t"))) {
                    if (speedCheck != null) speedCheck.receive(message);
                } else if ("ql_form_error".equals(message.optString("t"))) {
                    if(activePull!=null&&activePull.matches(message))
                        cancelPull("手表暂时无法返回表单："+message.optString("reason"));
                } else if ("ql_part".equals(message.optString("t"))) {
                    FormPull pull=null;
                    for(FormPull candidate:pulls.values())if(candidate.matches(message)){pull=candidate;break;}
                    JSONObject ack = pull==null ? incoming.receive(message, System.currentTimeMillis()) : pull.receive(message,System.currentTimeMillis());
                    if(pull!=null&&pull==activePull&&ack!=null){
                        if(!ack.optBoolean("ok"))cancelPull("返回表单与当前协议不匹配，未修改编辑");
                        else if(!pull.pending()){
                            JSONObject data=pull.take();activePull=null;main.removeCallbacks(pullTimeout);updateSendButton();
                            if(data!=null){markSynced(peer,fingerprint);offerSnapshot(this,pull,data);}
                        }
                    }
                    if (ack != null) transport.send(ack, error -> {
                        if (error != null) main.post(() -> output.setText("接收回执发送失败"));
                    });
                } else transfer.receive(message);
            } else if (check.accepts(message)) {
                main.removeCallbacks(timeout);
                ready = true;
                authenticatedPeer = peer;
                transfer = new Transfer(transport::send, status -> {
                    output.setText(status);
                    updateSendButton();
                }, () -> markSynced(peer, fingerprint));
                connection.setText("手表应用已就绪 · " + peer);
                if (preferences.getBoolean("autoSpeed", false)) {
                    speedStatus.setText("正在测速…");
                    connectionSpeed.setText("正在测速…");
                    speedCheck = new SpeedCheck(transport::send, (rate, status) -> {
                        measuredSpeed = rate;
                        speedStatus.setText(status);
                        connectionSpeed.setText(status);
                        updateSendButton();
                    });
                    speedCheck.start(Math.max(System.currentTimeMillis(), lastId + 1));
                }
                updateSendButton();
            }
        }

        private void fail(String reason) {
            if (session == this) stopWatch(reason);
        }
    }

    @Override protected void onDestroy() {
        destroyed=true;
        stopWatch("手表已断开");
        super.onDestroy();
    }

    private void updateSendButton() {
        boolean pulling=session!=null&&session.pulling();
        boolean idleFile = !pulling&&(fileTransfer == null || !fileTransfer.active());
        boolean idleSpeed = speedCheck == null || !speedCheck.active();
        fileButton.setEnabled(transfer != null && !transfer.active() && idleFile && idleSpeed);
        fileButton.setText(watch != null && !hasFileCapability(watch.peer.app)
                ? "选择文件 · 请先扫描文件接收二维码" : "选择文件发送");
        if(fetchButton!=null)fetchButton.setEnabled(transfer!=null&&idleForForm()&&schema!=null&&"receive".equals(schema.direction)&&schema.app.equals(authenticatedPeer));
        if(updateAppButton!=null)updateAppButton.setEnabled(schema!=null&&!pulling&&(transfer==null||!transfer.active())&&(fileTransfer==null||!fileTransfer.active())&&(speedCheck==null||!speedCheck.active()));
        send.setEnabled(transfer != null && !transfer.active() && idleFile && idleSpeed && schema != null && schema.direction.equals("receive") && schema.app.equals(authenticatedPeer));
    }

    private void sendMessage() {
        if (!idleForForm() || transfer == null || schema == null || !schema.direction.equals("receive") || !schema.app.equals(authenticatedPeer)) return;
        try { transfer.start(formMessage(), schema.maxBodyBytes); }
        catch (Exception error) { output.setText(error.getMessage()); }
    }

    private TextView helper(String text) {
        TextView hint=label(text,12);
        hint.setTextColor(ink(121,101,104));
        hint.setPadding(dp(2),dp(3),dp(2),dp(10));
        return hint;
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setPadding(0, dp(9), 0, dp(9));
        view.setGravity(Gravity.START);
        return view;
    }

    private MaterialButton button(String text, Runnable action) {
        MaterialButton button = new MaterialButton(this);
        button.setText(text);
        button.setCornerRadius(dp(18));
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, dp(52));
        spacing.setMargins(0, dp(5), 0, dp(5));
        button.setLayoutParams(spacing);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
