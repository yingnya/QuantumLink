package com.quantstrato.quantumlink;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.widget.Toast;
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
    private LinearLayout form, appsPage, devicePage, dataPage, settingsPage, appCards, dlcPage;
    private LinearLayout contentColumn, transferMore, transferFormPane, transferFilePane, transferRecordPane, transferFooter;
    private MaterialButton transferMoreButton, transferDeviceButton, transferFormTab, transferFileTab, transferRecordTab, transferStatusDetails, transferCancelFile;
    private TextView transferProtocol, transferConnection, transferFileHint;
    private DashboardUi transferUi;
    private int transferMode=0;
    private BottomNavigationView dock;
    private com.google.android.material.floatingactionbutton.FloatingActionButton addAppFab;
    private ScrollView contentScroll;
    private DlcCenter dlcCenter;
    private boolean selectingDlc;
    private DlcSync dlcSync;
    private DlcPull dlcPull;
    private Consumer<Uri> pendingDlcDocument;
    private Consumer<Uri> pendingDlcFile;
    private final ActivityResultLauncher<String[]> dlcDocument = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(), this::deliverDlcDocument);
    private final ActivityResultLauncher<String> dlcExport = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"), this::deliverDlcDocument);
    private final ActivityResultLauncher<String[]> dlcFilePicker = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(), uri -> {
                Consumer<Uri> callback = pendingDlcFile; pendingDlcFile = null;
                if (callback != null) callback.accept(uri);
            });
    private MaterialButton saveDraftButton, clearDraftButton, fetchButton, updateAppButton;
    private TextInputLayout memoIdBox;
    private TextInputEditText memoIdInput;
    private TextView githubStatus;
    private MaterialButton githubCheck;
    private boolean checkingUpdate, destroyed;
    private long lastUpdateCheck;
    private FormLibrary.Entry updateOriginal;
    private String stagedFingerprint;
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
    private MaterialButton preview, send, connect, peerSetup, removeForm, changeWatch;
    private TextView forms, selectedAppView;
    private MaterialButton configureApp;
    private boolean addingFromDevice;
    private SharedPreferences preferences;
    private FormLibrary library;
    private FormLibrary.Entry selected;
    private WatchConnection watch;
    private boolean retryPending, permissionForceSelection;
    private long connectionEpoch;
    private String permissionProfile="", permissionFingerprint="";
    private final ActivityResultLauncher<String> bluetoothPermission = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) { if(selectedMatches(permissionProfile,permissionFingerprint))chooseDevice(permissionForceSelection); }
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
    private final ActivityResultLauncher<String[]> dlcPicker = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            uri -> { if (uri != null && dlcCenter != null) dlcCenter.importLocal(uri); });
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
        library = new FormLibrary(preferences.getString("catalog", "[]"), app -> preferences.getString(AppState.displayNameKey(app), ""));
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
            openGithubLink(GithubUpdate.REPO);
            return true;
        });
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));

        ScrollView scroll = new ScrollView(this);
        contentScroll = scroll;
        scroll.setFillViewport(true);
        android.widget.FrameLayout scrollFrame = new android.widget.FrameLayout(this);
        root.addView(scrollFrame, new LinearLayout.LayoutParams(-1, 0, 1));
        scrollFrame.addView(scroll, new android.widget.FrameLayout.LayoutParams(-1,-1));
        addAppFab=new com.google.android.material.floatingactionbutton.FloatingActionButton(this);
        addAppFab.setImageResource(android.R.drawable.ic_input_add);
        addAppFab.setContentDescription("添加应用");
        addAppFab.setOnClickListener(v -> addAppMenu());
        android.widget.FrameLayout.LayoutParams floating=new android.widget.FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
        floating.setMargins(dp(16),dp(16),dp(20),dp(20));
        scrollFrame.addView(addAppFab,floating);
        LinearLayout content = new LinearLayout(this);
        contentColumn=content;
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(96));
        scroll.addView(content);

        appsPage = page(content);
        devicePage = page(content);
        dataPage = page(content);
        settingsPage = page(content);
        dlcPage = page(content);
        appsPage.addView(sectionTitle("我的应用", "选择应用继续上次使用的协议。"));
        try {
            dlcCenter = new DlcCenter(this, dlcPage, () -> { dock.setSelectedItemId(1); showPage(1); }, this::syncDlc, () -> dlcPicker.launch(new String[]{
                    "application/vnd.quantumlink.qldlc", "application/octet-stream", "application/zip", "application/x-zip-compressed"}),
                    this::pullDlc, this::pickDlcDocument, this::sendDlcFile, this::cancelDlc, ()->dock.setSelectedItemId(2), this::chooseDlcTarget);
        } catch (Exception error) {
            dlcPage.addView(label("无法打开 DLC 扩展中心", 15));
            dlcPage.addView(button("返回应用", () -> showPage(1)));
        }
        forms = label("已保存应用", 13);
        forms.setTextColor(android.graphics.Color.rgb(121,101,104));
        appsPage.addView(forms);
        appCards = new LinearLayout(this); appCards.setOrientation(LinearLayout.VERTICAL); appsPage.addView(appCards);
        appsPage.addView(helper("点右下角 ＋ 添加应用，选择卡片进入对应同步页面。"));
        importStatus = label("", 14);
        importStatus.setVisibility(View.GONE);
        appsPage.addView(importStatus);
        
        devicePage.addView(sectionTitle("连接手表", "先选择要连接的应用，再选择已配对的手表。"));
        selectedAppView=label("尚未选择应用",16);
        devicePage.addView(selectedAppView);
        peerSetup = button("选择应用", this::chooseApp);
        devicePage.addView(peerSetup);
        configureApp=button("配置当前应用身份",this::setupPeer);
        devicePage.addView(configureApp);
        connect = button("自动连接", this::connectOrDisconnect);
        devicePage.addView(connect);
        changeWatch=button("更换手表",()->requestWatch(true)); devicePage.addView(changeWatch);
        devicePage.addView(helper("首次选择已配对手表；以后自动连接此应用上次成功连接的手表。"));
        devicePage.addView(helper("连接时请打开手表应用的同步页面，并保持该页面常亮显示。"));
        connection = label("手表未连接", 14);
        devicePage.addView(connection);
        connectionSpeed = label("当前连接尚未测速", 14);
        devicePage.addView(connectionSpeed);
        buildTransferDashboard();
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
        settingsPage.addView(sectionTitle("关于 QuantumLink Pro", "面向手表应用的开放互联工具。当前版本 2.0.2"));
        githubStatus=label("尚未检查更新",14);settingsPage.addView(githubStatus);
        githubCheck=button("检查 GitHub 更新",()->checkGithub(true));settingsPage.addView(githubCheck);
        settingsPage.addView(button("DLC 管理", () -> openDlc("", new org.json.JSONArray())));
        settingsPage.addView(button("使用前必读！！！",()->showGuide(false)));
        MaterialButton githubProject=button("GitHub 开源项目", () -> {
            openGithubLink(GithubUpdate.REPO);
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
        dock.getMenu().add(0, 5, 3, "扩展").setIcon(R.drawable.ic_dlc_grid);
        dock.getMenu().add(0, 4, 4, "设置").setIcon(R.drawable.ic_settings_gear);
        dock.setOnItemSelectedListener(item -> {
            onDockSelection(item.getItemId());
            return true;
        });
        dock.setOnItemReselectedListener(item -> onDockSelection(item.getItemId()));
        // The two primary transfer actions remain above the dock while the form scrolls.
        root.addView(transferFooter,new LinearLayout.LayoutParams(-1,-2));
        root.addView(dock);
        setContentView(root);
        dock.setSelectedItemId(1);
        int index = preferences.getInt("selected", 0);
        selectForm(library.size() == 0 ? null : library.get(Math.max(0, Math.min(index, library.size() - 1))));
        if(!preferences.getBoolean("importantGuide113",false))showGuide(true);
        if(System.currentTimeMillis()-preferences.getLong("githubCheck113",0L)>24L*60*60*1000)checkGithub(false);
    }

    /** Transfer page uses the existing controls/callbacks with a compact native layout. */
    private void buildTransferDashboard() {
        transferUi=new DashboardUi(this);
        LinearLayout head=transferUi.card(dataPage,DashboardUi.ROSE);
        LinearLayout titleRow=transferUi.row();head.addView(titleRow);
        LinearLayout titles=transferUi.column();titleRow.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        titles.addView(transferUi.text("传输中心",12,true,DashboardUi.ACCENT));
        heading=transferUi.text("尚未选择应用",23,true,DashboardUi.INK);
        heading.setMaxLines(2);heading.setEllipsize(android.text.TextUtils.TruncateAt.END);titles.addView(heading);
        transferDeviceButton=transferUi.compact("设备",R.drawable.ql_link,()->dock.setSelectedItemId(2));
        titleRow.addView(transferDeviceButton,new LinearLayout.LayoutParams(dp(88),-2));
        transferProtocol=transferUi.text("选择已导入的应用与协议",12,false,DashboardUi.MUTED);
        transferProtocol.setTextIsSelectable(true);head.addView(transferProtocol);
        transferConnection=transferUi.text("●  手表未连接",13,true,DashboardUi.MUTED);
        transferConnection.setMaxLines(2);head.addView(transferConnection);
        connection.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){refreshTransferHeader();}
            public void afterTextChanged(android.text.Editable text){}
        });

        LinearLayout primary=transferUi.card(dataPage,DashboardUi.SURFACE);
        LinearLayout actionHeader=transferUi.row();primary.addView(actionHeader);
        actionHeader.addView(transferUi.text("协议与工具",17,true,DashboardUi.INK),new LinearLayout.LayoutParams(0,-2,1));
        transferMoreButton=transferUi.compact("更多",R.drawable.ql_more,()->toggleTransferMore());actionHeader.addView(transferMoreButton,new LinearLayout.LayoutParams(dp(90),-2));

        memoIdBox=new TextInputLayout(this);memoIdBox.setHint("四位 ID · 留空获取目录");
        memoIdBox.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        memoIdInput=new TextInputEditText(memoIdBox.getContext());
        memoIdInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        memoIdInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        memoIdBox.addView(memoIdInput);memoIdBox.setVisibility(View.GONE);primary.addView(memoIdBox);
        send=transferUi.action("发送表单",R.drawable.ql_send,true,this::sendMessage);send.setEnabled(false);
        fetchButton=transferUi.action("读取手表",R.drawable.ql_read,false,this::fetchForm);fetchButton.setEnabled(false);
        transferFooter=transferUi.column();transferFooter.setPadding(dp(18),dp(5),dp(18),dp(5));
        transferFooter.setBackgroundColor(0xfffff8f7);transferFooter.setElevation(dp(5));
        transferFooter.setVisibility(View.GONE);
        transferUi.pair(transferFooter,send,fetchButton);

        transferMore=transferUi.column();primary.addView(transferMore);transferMore.setVisibility(View.GONE);
        removeForm=transferUi.compact("删除协议",R.drawable.ql_trash,this::removeSelected);
        MaterialButton choose=transferUi.compact("选择协议",R.drawable.ql_list,this::chooseForm);
        updateAppButton=transferUi.compact("更新应用",R.drawable.ql_refresh,this::beginUpdate);
        transferUi.pair(transferMore,choose,updateAppButton);
        saveDraftButton=transferUi.compact("保存草稿",R.drawable.ql_save,this::saveDraft);
        clearDraftButton=transferUi.compact("清除草稿",R.drawable.ql_trash,this::clearDraft);
        transferUi.pair(transferMore,saveDraftButton,clearDraftButton);
        preview=transferUi.compact("预览消息",R.drawable.ql_eye,this::previewMessage);preview.setEnabled(false);
        transferUi.pair(transferMore,preview,removeForm);

        LinearLayout status=transferUi.card(dataPage,DashboardUi.SURFACE);
        LinearLayout statusHead=transferUi.row();status.addView(statusHead);
        statusHead.addView(transferUi.text("传输动态",15,true,DashboardUi.INK),new LinearLayout.LayoutParams(0,-2,1));
        output=transferUi.text("",13,false,DashboardUi.MUTED);
        output.setHint("等待操作");output.setMaxLines(3);output.setEllipsize(android.text.TextUtils.TruncateAt.END);
        output.setTextIsSelectable(true);
        transferStatusDetails=transferUi.compact("详情",R.drawable.ql_eye,()->showTransferText("传输详情",output.getText()));
        transferStatusDetails.setEnabled(false);statusHead.addView(transferStatusDetails,new LinearLayout.LayoutParams(dp(82),-2));
        transferCancelFile=transferUi.compact("取消",R.drawable.ql_stop,()->{if(fileTransfer!=null)fileTransfer.cancel();});
        transferCancelFile.setVisibility(View.GONE);statusHead.addView(transferCancelFile,new LinearLayout.LayoutParams(dp(82),-2));
        status.addView(output);
        output.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){transferStatusDetails.setEnabled(s.length()>0);}
            public void afterTextChanged(android.text.Editable text){}
        });

        LinearLayout tabs=transferUi.row();dataPage.addView(tabs);
        transferFormTab=transferUi.compact("表单",R.drawable.ql_note,()->showTransferMode(0));
        transferFileTab=transferUi.compact("文件",R.drawable.ql_file,()->showTransferMode(1));
        transferRecordTab=transferUi.compact("记录",R.drawable.ql_history,()->showTransferMode(2));
        tabs.addView(transferFormTab,transferUi.cell());tabs.addView(transferFileTab,transferUi.cell());tabs.addView(transferRecordTab,transferUi.cell());

        transferFormPane=transferUi.column();dataPage.addView(transferFormPane);
        LinearLayout fields=transferUi.card(transferFormPane,DashboardUi.SURFACE);
        fields.addView(transferUi.text("表单内容",18,true,DashboardUi.INK));
        topBudget=transferUi.text("",12,false,DashboardUi.MUTED);fields.addView(topBudget);
        form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);fields.addView(form);
        bottomBudget=transferUi.text("",12,false,DashboardUi.MUTED);fields.addView(bottomBudget);
        bottomBudget.setVisibility(View.GONE); // one byte-budget readout is sufficient

        transferFilePane=transferUi.column();dataPage.addView(transferFilePane);
        LinearLayout files=transferUi.card(transferFilePane,DashboardUi.SURFACE);
        files.addView(transferUi.text("文件传输",18,true,DashboardUi.INK));
        transferFileHint=transferUi.text("连接支持文件的手表应用后选择文件",13,false,DashboardUi.MUTED);files.addView(transferFileHint);
        fileButton=transferUi.action("选择文件",R.drawable.ql_file,true,()->{
            if (watch == null || !hasFileCapability(watch.profile)) {
                output.setText("请扫描该应用的文件接收二维码");return;
            }
            pickFile.launch(new String[]{"*/*"});
        });
        MaterialButton stopFile=transferUi.compact("取消传输",R.drawable.ql_stop,()->{
            if (fileTransfer != null) fileTransfer.cancel();
        });
        transferUi.pair(files,fileButton,stopFile);

        transferRecordPane=transferUi.column();dataPage.addView(transferRecordPane);
        LinearLayout records=transferUi.card(transferRecordPane,DashboardUi.SURFACE);
        LinearLayout recordHeader=transferUi.row();records.addView(recordHeader);
        recordHeader.addView(transferUi.text("收到的数据",18,true,DashboardUi.INK),new LinearLayout.LayoutParams(0,-2,1));
        receivedView=transferUi.text("尚未收到手表数据",14,false,DashboardUi.MUTED);
        receivedView.setTextIsSelectable(true);receivedView.setMaxLines(12);receivedView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        recordHeader.addView(transferUi.compact("查看",R.drawable.ql_eye,()->showTransferText("收到的数据",receivedView.getText())),new LinearLayout.LayoutParams(dp(90),-2));
        records.addView(receivedView);
        showTransferMode(0);
    }

    private void toggleTransferMore(){
        boolean expand=transferMore.getVisibility()!=View.VISIBLE;
        transferMore.setVisibility(expand?View.VISIBLE:View.GONE);
        transferMoreButton.setText(expand?"收起":"更多");
    }

    private void showTransferMode(int requested){
        if(transferFormPane==null)return;
        boolean memo=MemoQuery.supports(schema);
        transferMode=memo&&requested==1?0:Math.max(0,Math.min(2,requested));
        transferFormPane.setVisibility(transferMode==0?View.VISIBLE:View.GONE);
        transferFilePane.setVisibility(transferMode==1?View.VISIBLE:View.GONE);
        transferRecordPane.setVisibility(transferMode==2?View.VISIBLE:View.GONE);
        transferFileTab.setVisibility(memo?View.GONE:View.VISIBLE);
        transferUi.selectSegment(transferFormTab,transferMode==0);
        transferUi.selectSegment(transferFileTab,transferMode==1);
        transferUi.selectSegment(transferRecordTab,transferMode==2);
    }

    private void showTransferText(String title,CharSequence text){
        ScrollView sc=new ScrollView(this);TextView body=label(text==null?"":text.toString(),15);
        body.setTextIsSelectable(true);body.setPadding(dp(22),dp(12),dp(22),dp(16));sc.addView(body);
        new MaterialAlertDialogBuilder(this).setTitle(title).setView(sc).setPositiveButton("关闭",null).show();
    }

    private void refreshTransferHeader(){
        if(transferConnection==null)return;
        boolean connected=session!=null&&session.ready&&selected!=null&&selected.profile.equals(authenticatedPeer);
        String summary=connection==null?"手表未连接":connection.getText().toString();
        transferConnection.setText((connected?"●  ":"○  ")+summary);
        transferConnection.setTextColor(connected?ink(44,90,66):DashboardUi.MUTED);
        transferDeviceButton.setText(connected?"设备":"连接");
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

    private void openGithubLink(String address) {
        if (!BrowserLinks.allowed(address)) {
            new MaterialAlertDialogBuilder(this).setTitle("链接无法打开")
                .setMessage("无法验证该 GitHub 链接，请重新检查更新。")
                .setPositiveButton("确定",null).show();
            return;
        }
        Intent browser=new Intent(Intent.ACTION_VIEW,Uri.parse(address));
        browser.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            // Android 11+ package visibility can hide web handlers from resolveActivity.
            // Launch the implicit intent directly; Android handles the default browser/resolver.
            startActivity(browser);
        } catch (ActivityNotFoundException | SecurityException e) {
            showBrowserFallback(address);
        }
    }

    private void showBrowserFallback(String address) {
        new MaterialAlertDialogBuilder(this).setTitle("无法打开浏览器")
            .setMessage("没有可用的网页打开方式，或系统限制了启动。请检查默认浏览器，或复制链接后在浏览器中打开：\n\n"+address)
            .setNegativeButton("关闭",null).setPositiveButton("复制链接",(d,w)->{
                try {
                    ClipboardManager clipboard=getSystemService(ClipboardManager.class);
                    if(clipboard==null)throw new IllegalStateException("Clipboard unavailable");
                    clipboard.setPrimaryClip(ClipData.newPlainText("GitHub 链接",address));
                    Toast.makeText(this,"链接已复制",Toast.LENGTH_SHORT).show();
                } catch (RuntimeException e) {
                    new MaterialAlertDialogBuilder(this).setTitle("无法复制链接").setMessage(address)
                        .setPositiveButton("确定",null).show();
                }
            }).show();
    }

    private void checkGithub(boolean manual) {
        if(checkingUpdate)return;
        long now=System.currentTimeMillis();
        if(now-lastUpdateCheck<30000L){githubStatus.setText("请稍后再检查更新");return;}
        checkingUpdate=true;lastUpdateCheck=now;githubCheck.setEnabled(false);
        githubStatus.setText("正在检查 GitHub 发布版本…");
        new Thread(()->{
            GithubUpdate.Result result=GithubUpdate.fetch(DlcCatalog.HOST);
            main.post(()->{
                if(destroyed)return;
                checkingUpdate=false;githubCheck.setEnabled(true);
                if(result.state!=GithubUpdate.State.UNAVAILABLE) preferences.edit().putLong("githubCheck113",System.currentTimeMillis()).apply();
                String info=result.state==GithubUpdate.State.NO_RELEASE?"官方仓库暂无可下载的 QuantumLink Pro APK":result.state==GithubUpdate.State.UNAVAILABLE?"暂时无法访问 GitHub 或识别最新发布，请稍后重试":result.state==GithubUpdate.State.CURRENT?"当前版本无需更新（GitHub："+result.version+"）":"发现官方新版 "+result.version;
                githubStatus.setText(info);
                if(manual && result.state==GithubUpdate.State.NEWER)
                    new MaterialAlertDialogBuilder(this).setTitle(info).setMessage("在浏览器中打开 GitHub 发布的 APK 下载链接，不会自动安装。")
                    .setNegativeButton("稍后",null).setPositiveButton("浏览器下载",(d,w)->openGithubLink(result.apkUrl)).show();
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
        dlcPage.setVisibility(id == 5 ? View.VISIBLE : View.GONE);
        if(addAppFab!=null)addAppFab.setVisibility(id==1?View.VISIBLE:View.GONE);
        if(transferFooter!=null)transferFooter.setVisibility(id==3?View.VISIBLE:View.GONE);
        if(contentColumn!=null)contentColumn.setPadding(dp(20),dp(12),dp(20),dp(id==1?96:24));
        if(id==3)refreshTransferHeader();
    }

    private void addAppMenu() {
        addingFromDevice=false;
        new MaterialAlertDialogBuilder(this).setTitle("添加应用")
            .setItems(new String[]{"扫描协议二维码","粘贴协议文本","清空扫码拼接"},(d,index)->{
                if(index==0)scanProtocol();
                else if(index==1)pasteCode();
                else {qrParts.reset();importStatus.setVisibility(View.VISIBLE);importStatus.setText("已清空待拼接的二维码");}
            }).setNegativeButton("取消",null).show();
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
            FormLibrary.Entry previous=selected;
            String before=library.save();
            FormLibrary.Entry imported = library.importCode(joined);
            if(watch!=null&&watch.profile.equals(imported.profile)&&!before.equals(library.save()))
                stopWatch("当前应用协议已变更，请重新连接");
            if(watch!=null&&library.sharedBundle(imported.profile)&&!watch.profile.equals(imported.profile)&&watch.peer.app.equals(imported.schema.app))
                stopWatch("检测到共用测试包名的新应用，请确认当前手表应用后重新连接");
            if (imported.schema.hasAppName) preferences.edit()
                    .putString(AppState.displayNameKey(imported.profile), imported.schema.appName).apply();
            // Adding a card is not the same as changing the currently connected app.
            if(addingFromDevice||previous==null||library.indexOf(previous)<0)selectForm(imported);
            saveLibrary();
            importStatus.setText("已添加 "+displayName(imported.profile)+(library.sharedBundle(imported.profile)
                    ?" · 同包名测试应用独立保存，连接时请确认手表打开对应应用":""));
            if(addingFromDevice){
                addingFromDevice=false;
                dock.setSelectedItemId(2);
                if(!preferences.contains(fingerprintKey(imported.profile)))setupPeer();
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
            if (!apps.containsKey(entry.profile)) apps.put(entry.profile, preferredForm(entry.profile));
        }
        List<FormLibrary.Entry> entries = new ArrayList<>(apps.values());
        if(entries.isEmpty()){addDeviceApp();return;}
        String[] names = new String[entries.size()+1];
        for (int i = 0; i < entries.size(); i++) {
            FormLibrary.Entry e=entries.get(i);
            names[i] = displayName(e.profile) + "\n" + e.schema.app
                + (preferences.contains(fingerprintKey(e.profile))?" · 已配置":" · 待配置")
                + (selected!=null&&selected.profile.equals(e.profile)?" · 当前":"")
                + (library.sharedBundle(e.profile)?" · 共用测试包名":"");
        }
        names[entries.size()]="＋ 添加应用（扫描协议二维码）";
        new MaterialAlertDialogBuilder(this).setTitle("选择应用")
                .setItems(names, (dialog, index) -> {
                    if(index==entries.size()){addDeviceApp();return;}
                    FormLibrary.Entry entry=entries.get(index);
                    selectForm(entry);saveLibrary();
                    dock.setSelectedItemId(2);
                    if(!preferences.contains(fingerprintKey(entry.profile)))setupPeer();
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
            if (selected!=null&&entry.profile.equals(selected.profile)) entries.add(entry);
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
        try {
            org.json.JSONArray dependencies = DlcDeclaration.dependencies(e.code);
            if (dependencies.length() > 0) { openDlc(e.profile, dependencies); return; }
        } catch (org.json.JSONException ignored) { }
        dock.setSelectedItemId(3);
    }

    private void onDockSelection(int id) {
        // MaterialNavigationView invokes this listener BEFORE committing selectedItemId.
        // Never call setSelectedItemId from the listener itself.
        if (id == 5) {
            if (!selectingDlc) showDlcPage("", new org.json.JSONArray());
        } else {
            showPage(id);
            contentScroll.smoothScrollTo(0, 0);
        }
    }

    private void openDlc(String app, org.json.JSONArray dependencies) {
        // Protocol/Settings deeplinks may need to select the dock tab. Do not render
        // the generic DLC page during that callback; render the requested target once.
        if (dock.getSelectedItemId() != 5) {
            selectingDlc = true;
            try { dock.setSelectedItemId(5); }
            finally { selectingDlc = false; }
        }
        showDlcPage(app, dependencies);
    }

    private void showDlcPage(String app, org.json.JSONArray dependencies) {
        showPage(5);
        contentScroll.scrollTo(0, 0);
        if (dlcCenter != null)
            dlcCenter.show(app, library.bundle(app), preferences.getString(fingerprintKey(app), ""), dependencies);
    }

    private void chooseDlcTarget(DlcPackage pack,Consumer<DlcCenter.Target> result){
        if(dlcSync!=null||dlcPull!=null||(transfer!=null&&transfer.active())||(fileTransfer!=null&&fileTransfer.active())||(speedCheck!=null&&speedCheck.active())||(session!=null&&session.pulling())){
            new MaterialAlertDialogBuilder(this).setMessage("请先等待当前同步结束").setPositiveButton("确定",null).show();return;
        }
        Map<String,FormLibrary.Entry> compatible=new LinkedHashMap<>();
        for(int i=0;i<library.size();i++){
            FormLibrary.Entry entry=library.get(i);
            if(DlcTargetPolicy.supports(entry.code,pack))compatible.putIfAbsent(entry.profile,entry);
        }
        List<FormLibrary.Entry> options=new ArrayList<>(compatible.values());
        if(options.isEmpty()){
            new MaterialAlertDialogBuilder(this).setTitle("没有匹配的手表应用").setMessage("请扫描该扩展对应手表应用的协议二维码。").setPositiveButton("扫描二维码",(d,w)->addDeviceApp()).setNegativeButton("取消",null).show();return;
        }
        String[] labels=new String[options.size()];
        for(int i=0;i<labels.length;i++){FormLibrary.Entry e=options.get(i);labels[i]=displayName(e.profile)+"\n"+e.schema.app+(preferences.contains(fingerprintKey(e.profile))?" · 已配置":" · 待配置");}
        new MaterialAlertDialogBuilder(this).setTitle("选择手表应用").setItems(labels,(d,index)->{
            FormLibrary.Entry entry=options.get(index);if(library.indexOf(entry)<0||!DlcTargetPolicy.supports(entry.code,pack))return;
            selectForm(entry);saveLibrary();String fp=preferences.getString(fingerprintKey(entry.profile),"");
            try{new PeerIdentity(entry.schema.app,fp);}catch(Exception invalid){dock.setSelectedItemId(2);setupPeer();return;}
            result.accept(new DlcCenter.Target(entry.profile,entry.schema.app,fp,displayName(entry.profile)));
        }).setNegativeButton("取消",null).show();
    }

    private void syncDlc(String profile, String app, String fingerprint, String protocol, org.json.JSONArray articles, Consumer<String> progress, Consumer<String> complete) {
        AuthenticatedSession current = session;
        if (current == null || !current.ready || !profile.equals(current.profile) || !app.equals(current.peer) || !fingerprint.equals(current.fingerprint) || !idleForForm()) {
            complete.accept("请先在设备页连接对应手表应用，并等待其他任务结束");
            return;
        }
        lastId = Math.max(lastId + 1, System.currentTimeMillis());
        dlcSync = new DlcSync(main, current.transport::send, result -> {
            dlcSync = null;
            updateSendButton();
            if (result.startsWith("同步完成") && session == current) markSynced(current.profile, current.fingerprint);
            complete.accept(result);
        }, articles, lastId, protocol);
        dlcSync.onProgress(progress);
        updateSendButton();
        dlcSync.start();
    }

    private void pullDlc(String profile, String app, String fingerprint, String protocol, DlcPull.Save save, Consumer<String> complete) {
        AuthenticatedSession current = session;
        if (current == null || !current.ready || !profile.equals(current.profile) || !app.equals(current.peer)
                || !fingerprint.equals(current.fingerprint) || !idleForForm()) {
            complete.accept("请连接扩展绑定的手表应用并等待其他任务结束");
            return;
        }
        lastId = Math.max(lastId + 1, System.currentTimeMillis());
        dlcPull = new DlcPull(main,current.transport::send,protocol,lastId,save,result -> {
            dlcPull=null; updateSendButton(); complete.accept(result);
        });
        updateSendButton();
        try { dlcPull.start(); } catch (org.json.JSONException e) { dlcPull.cancel(); }
    }

    private void cancelDlc() {
        if (dlcSync!=null) dlcSync.cancel();
        if (dlcPull!=null) dlcPull.cancel();
    }

    private void pickDlcDocument(boolean export, Consumer<Uri> callback) {
        pendingDlcDocument=callback;
        if (export) dlcExport.launch("records.json");
        else dlcDocument.launch(new String[]{"application/json","application/octet-stream"});
    }

    private void deliverDlcDocument(Uri uri) {
        Consumer<Uri> callback=pendingDlcDocument;pendingDlcDocument=null;
        if (callback!=null) callback.accept(uri);
    }

    private void sendDlcFile(String profile,String app,String fingerprint,FileTransfer.Listener status) {
        AuthenticatedSession current=session;
        if (current==null || !profile.equals(current.profile) || !app.equals(current.peer) || !fingerprint.equals(current.fingerprint)
                || !hasFileCapability(profile) || !idleForForm()) {
            status.status("请连接支持文件传输的目标应用，并等待其他任务结束",false);return;
        }
        pendingDlcFile=uri -> {
            if (uri==null) { status.status("已取消文件选择",false);return; }
            if (session!=current || !idleForForm()) { status.status("连接或传输状态已变化",false);return; }
            startFile(uri, status);
        };
        dlcFilePicker.launch(new String[]{"*/*"});
    }

    private String displayName(String app) {
        String identity=library.identityName(app);
        return identity.isEmpty()?AppState.displayName(library, app, preferences.getString(AppState.displayNameKey(app), "")):identity;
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
        List<String> apps=library.profiles();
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
            TextView pkg=cardText(e.schema.app,14,ink(104,83,90),false);
            pkg.setPadding(0,dp(6),0,0);
            pkg.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            body.addView(pkg);
            if(library.sharedBundle(app)){
                TextView shared=cardText("共用测试包名 · 独立本机资料",12,ink(110,68,41),false);
                body.addView(shared);
            }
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
            card.setContentDescription(displayName(app)+"，"+e.schema.app+"，"+syncLabel(app)+"，"+status+"，打开传输");
            card.setOnClickListener(v->openSavedApp(app));
            appCards.addView(card);
        }
    }

    private void saveLibrary() {
        SharedPreferences.Editor editor=preferences.edit().putString("catalog", library.save())
                .putInt("selected", library.indexOf(selected));
        if(selected!=null)editor.putString(AppState.selectedKey(selected.profile),AppState.formKey(selected.schema));
        editor.apply();
        refreshAppCards();
    }

    private void selectForm(FormLibrary.Entry entry) {
        if (retryPending && (entry == null || selected == null || !selected.profile.equals(entry.profile))) stopWatch("已取消旧应用重连");
        if (watch != null && (entry == null || !watch.profile.equals(entry.profile))) {
            stopWatch("表单目标已切换，请连接对应的手表应用");
        }
        if (entry != selected || entry == null) {
            if(session!=null)session.cancelPull("");
            selected = entry;
            schema = entry == null ? null : entry.schema;
            heading.setText(schema==null?"尚未选择应用":displayName(entry.profile));
            transferProtocol.setText(schema==null?"请先添加应用与协议":
                schema.name+"  ·  "+(schema.direction.equals("receive")?"手表接收":"手表发送")+"\n"+schema.app);
            transferProtocol.setContentDescription(schema==null?"尚未选择协议":schema.app+"，"+schema.name
                    +"，手表接收："+(hasDirection(entry.profile,"receive")?"已配置":"未配置")
                    +"，手表发送："+(hasDirection(entry.profile,"send")?"已配置":"未配置"));
            output.setText("");
            form.removeAllViews();
            inputs.clear();
            send.setText("发送表单");
            send.setContentDescription(AppPresentation.sendAction(schema));
            boolean memo = MemoQuery.supports(schema);
            memoIdBox.setVisibility(memo ? View.VISIBLE : View.GONE);
            memoIdInput.setText("");
            for (View view : new View[]{saveDraftButton, clearDraftButton, preview, send, fileButton})
                view.setVisibility(memo ? View.GONE : View.VISIBLE);
            form.setVisibility(View.VISIBLE);
            if(memo)form.addView(helper("上方填写四位 ID 读取对应备忘录；留空获取目录。"));
            fetchButton.setText(memo ? "读取备忘录" : "读取手表");
            if (schema != null && schema.direction.equals("receive") && !memo) { renderFields(); restoreDraft(); }
            else if(!memo)form.addView(helper(schema==null?"先选择已添加的应用。":"当前协议由手表发送，请在记录页查看收到的数据。"));
            updateBudget();
            if (schema != null) receivedView.setText(preferences.getString("received:" + entry.profile, "尚未收到手表数据"));
            else receivedView.setText("尚未收到手表数据");
            showTransferMode(0);
            if(transferMore.getVisibility()==View.VISIBLE)toggleTransferMore();
        }
        removeForm.setEnabled(schema != null);
        preview.setEnabled(schema != null && schema.direction.equals("receive") && !MemoQuery.supports(schema));
        saveDraftButton.setEnabled(schema!=null && "receive".equals(schema.direction) && !MemoQuery.supports(schema));
        clearDraftButton.setEnabled(schema!=null && "receive".equals(schema.direction) && !MemoQuery.supports(schema));
        refreshAppCards();
        refreshConnectionButtons();
    }

    private boolean hasDirection(String app, String direction) {
        for (int i = 0; i < library.size(); i++) {
            Schema item = library.get(i).schema;
            if (library.get(i).profile.equals(app) && item.direction.equals(direction)) return true;
        }
        return false;
    }

    private TextView topBudget, bottomBudget;

    private void updateBudget() {
        if (topBudget == null || bottomBudget == null) return;
        if (schema == null || !"receive".equals(schema.direction) || MemoQuery.supports(schema)) {
            topBudget.setVisibility(View.GONE); bottomBudget.setVisibility(View.GONE); return;
        }
        topBudget.setVisibility(View.VISIBLE); bottomBudget.setVisibility(View.GONE);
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
        send.setText("发送表单");send.setContentDescription(AppPresentation.sendAction(schema));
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

    private String draftKey() { return AppState.draftKey(selected.profile,schema, preferences.getString(fingerprintKey(selected.profile),"")); }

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
        chooseIdentity(selected.profile,false);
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
                    try{new PeerIdentity(library.bundle(app),current);identityChosen(app,current,true);}
                    catch(Exception e){cancelUpdate("尚未配置有效指纹，请先导入 HAP");}
                }
            }).setNegativeButton("取消",(d,w)->{if(updating)cancelUpdate("已取消更新，原配置保留");})
            .setOnCancelListener(d->{if(updating)cancelUpdate("已取消更新，原配置保留");}).show();
    }

    private void manualIdentity(String app,boolean updating) {
        TextInputEditText input=new TextInputEditText(this);
        input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setHint(library.bundle(app)+"_…");input.setText(preferences.getString(fingerprintKey(app),""));
        androidx.appcompat.app.AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle("手动填写应用指纹")
            .setMessage("仅填写已安装手表应用的包名_签名公钥，不是开发者 ID 或证书 SHA-256。")
            .setView(input).setNegativeButton("取消",(d,w)->{if(updating)cancelUpdate("已取消更新，原配置保留");})
            .setOnCancelListener(d->{if(updating)cancelUpdate("已取消更新，原配置保留");}).setPositiveButton("确认",null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                HapIdentity value=HapIdentity.manual(input.getText().toString());
                if(!value.app.equals(library.bundle(app)))throw new IllegalArgumentException("包名与当前应用不一致");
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
                if(!library.bundle(app).equals(identity.app))throw new java.io.IOException("HAP 实际包名 "+identity.app+" 与当前应用不一致");
                main.post(()->{if(!destroyed)identityChosen(app,identity.fingerprint,updating);});
            }catch(Exception e){main.post(()->{if(destroyed)return;if(updating)cancelUpdate("HAP 无法导入，原配置保留");connection.setText("HAP 导入失败："+e.getMessage());});}
        },"local HAP identity").start();
    }

    private void identityChosen(String app,String value,boolean updating) {
        if(updating){
            if(updateOriginal==null||!updateOriginal.profile.equals(app))return;
            stagedFingerprint=value;
            new MaterialAlertDialogBuilder(this).setTitle("第二步：扫描新版协议二维码")
                .setMessage("当前配置仍保留。请扫描这次安装的版本上的全部二维码，完成后确认替换。")
                .setPositiveButton("开始扫描",(d,w)->scanProtocol()).setNegativeButton("取消",(d,w)->cancelUpdate("已取消更新，原配置保留"))
                .setOnCancelListener(d->cancelUpdate("已取消更新，原配置保留")).show();
            return;
        }
        if(selected==null||!selected.profile.equals(app))return;
        String former=preferences.getString(fingerprintKey(app),"");
        if(!former.equals(value)&&(retryPending||watch!=null&&watch.profile.equals(app)))stopWatch("应用身份已修改，请重新连接");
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
        updateOriginal=selected;stagedFingerprint=null;updateQr.reset();
        chooseIdentity(selected.profile,true);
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
            Schema next=DlcDeclaration.parse(joined);
            FormLibrary staged=library.replacement(old,joined);
            String fp=stagedFingerprint;
            new MaterialAlertDialogBuilder(this).setTitle("确认更新 "+displayName(old.profile))
                .setMessage("新版协议："+next.name+" · "+next.fields.size()+" 项。仅在确认后更新当前配置。同一签名身份下兼容字段会保留；不同身份不会复用旧凭证或草稿。")
                .setPositiveButton("更新",(d,w)->commitUpdate(old,staged,fp))
                .setNegativeButton("取消",(d,w)->cancelUpdate("已取消更新，原配置保留"))
                .setOnCancelListener(d->cancelUpdate("已取消更新，原配置保留")).show();
        }catch(Exception e){cancelUpdate("更新失败，原配置保留："+e.getMessage());}
    }
    private void commitUpdate(FormLibrary.Entry old,FormLibrary staged,String fp){
        if(old!=updateOriginal||selected!=old||library.indexOf(old)<0){cancelUpdate("当前表单已变化，原配置保留");return;}
        int index=library.indexOf(old);FormLibrary.Entry next=staged.get(index);String app=next.profile;
        String previousFp=preferences.getString(fingerprintKey(app),"");
        Map<String,Object> live=new LinkedHashMap<>();
        try{
            SharedPreferences.Editor editor=preferences.edit().putString("catalog",staged.save()).putInt("selected",index)
                .putString(fingerprintKey(app),fp).putString(AppState.selectedKey(app),AppState.formKey(next.schema));
            if(next.schema.hasAppName)editor.putString(AppState.displayNameKey(app),next.schema.appName);
            if(previousFp.equals(fp)){
                String oldKey=AppState.draftKey(old.profile,old.schema,fp),newKey=AppState.draftKey(next.profile,next.schema,fp);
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
            if(watch!=null||retryPending)stopWatch("应用配置已更新，请重新连接");
            library=staged;updateOriginal=null;stagedFingerprint=null;updateQr.reset();
            selectForm(next);
            if(!live.isEmpty())applyValues(live);
            saveLibrary();output.setText("更新完成，请重新连接手表");refreshAppCards();dock.setSelectedItemId(3);
        }catch(Exception e){cancelUpdate("更新未完成："+e.getMessage());}
    }

    private boolean selectedMatches(String profile,String fingerprint) {
        return selected!=null && AutoConnectPolicy.matches(profile,fingerprint,selected.profile,
            preferences.getString(fingerprintKey(selected.profile),""));
    }
    private void connectOrDisconnect() {
        if (watch != null || retryPending) { stopWatch("已断开手表"); return; }
        requestWatch(false);
    }
    private void requestWatch(boolean forceSelection) {
        if (schema == null || watch != null || retryPending) return;
        if (!preferences.contains(fingerprintKey(selected.profile))) { setupPeer(); return; }
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            permissionProfile=selected.profile;permissionFingerprint=preferences.getString(fingerprintKey(permissionProfile),"");
            permissionForceSelection=forceSelection;bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT);
        } else chooseDevice(forceSelection);
    }
    private void chooseDevice(boolean forceSelection) {
        if (schema == null || watch != null || retryPending) return;
        final String profile=selected.profile, fingerprint=preferences.getString(fingerprintKey(profile),"");
        try {
            BluetoothManager manager = getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) { connection.setText(adapter == null ? "手机没有蓝牙适配器" : "请先开启手机蓝牙"); return; }
            List<BluetoothDevice> devices = new ArrayList<>(adapter.getBondedDevices());
            if (devices.isEmpty()) { connection.setText("请先在系统蓝牙中配对手表"); return; }
            devices.sort(Comparator.comparing(BluetoothDevice::getAddress));
            String last=preferences.getString(AutoConnectPolicy.deviceKey(profile,fingerprint),"");
            if(!forceSelection&&!last.isEmpty())for(BluetoothDevice device:devices)if(last.equals(device.getAddress())){
                confirmDevice(device,profile,fingerprint);return;
            }
            String[] names = new String[devices.size()];
            for (int i = 0; i < names.length; i++) {
                BluetoothDevice device = devices.get(i);String name = device.getName();
                names[i] = (name == null ? "蓝牙设备" : name) + "\n" + device.getAddress();
            }
            new MaterialAlertDialogBuilder(this).setTitle("选择已配对的手表")
                .setItems(names, (dialog,index)->confirmDevice(devices.get(index),profile,fingerprint))
                .setNegativeButton("取消", null).show();
        } catch (SecurityException e) { connection.setText("需要附近设备权限才能连接手表"); }
    }
    private void confirmDevice(BluetoothDevice device,String profile,String fingerprint){
        if(watch!=null||retryPending||!selectedMatches(profile,fingerprint))return;
        if(library.sharedBundle(profile))new MaterialAlertDialogBuilder(this).setTitle("确认当前手表应用")
            .setMessage("多个本机应用共用 "+selected.schema.app+"。同一包名在手表上同一时间只能安装一个应用；请确认手表打开「"+displayName(profile)+"」同步页。")
            .setNegativeButton("取消",null).setPositiveButton("确认对应应用",(d,w)->{if(selectedMatches(profile,fingerprint))startWatch(device,false);}).show();
        else startWatch(device,false);
    }
    private void startWatch(BluetoothDevice device,boolean retried) {
        if (schema == null || watch != null || destroyed) return;
        retryPending=false;connectionEpoch++;
        try {
            PeerIdentity peer = new PeerIdentity(schema.app, preferences.getString(fingerprintKey(selected.profile), ""));
            watch = new WatchConnection(peer, selected.profile, device,retried);
            refreshConnectionButtons();watch.client.connectBr(device);
        } catch (IllegalArgumentException | SecurityException error) { stopWatch("请检查手表应用指纹和蓝牙权限"); }
    }

    private void stopWatch(String reason) {
        connectionEpoch++; retryPending=false;
        WatchConnection previous = watch;
        watch = null;
        cancelDlc();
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
            if (library.get(i).profile.equals(app) && item.acceptsFiles) return true;
        }
        return false;
    }

    private void startFile(Uri uri) { startFile(uri, (message, active) -> output.setText(message)); }

    private void startFile(Uri uri, FileTransfer.Listener status) {
        if (dlcPull != null || dlcSync != null || session == null || !session.ready || watch == null || session.pulling()) {
            status.status("请先连接手表应用",false);
            return;
        }
        if (!hasFileCapability(watch.profile)) {
            status.status("请扫描该应用的文件接收二维码",false);
            return;
        }
        if ((transfer != null && transfer.active()) || (speedCheck != null && speedCheck.active())
                || (fileTransfer != null && fileTransfer.active())) {
            status.status("请等待当前传输或测速完成",false);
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
            status.status("无法读取文件信息",false);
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
                    .setNegativeButton("取消", (d,w) -> status.status("已取消文件发送",false))
                    .setOnCancelListener(d -> status.status("已取消文件发送",false))
                    .setPositiveButton("继续发送", (dialog, which) -> sendFile(uri, fileName, fileSize, status))
                    .show();
        } else sendFile(uri, fileName, fileSize, status);
    }

    private void sendFile(Uri uri, String name, long size, FileTransfer.Listener status) {
        if (dlcPull != null || dlcSync != null || session == null || !session.ready || watch == null || session.pulling()
                || !hasFileCapability(watch.profile)
                || (fileTransfer != null && fileTransfer.active())
                || (transfer != null && transfer.active())
                || (speedCheck != null && speedCheck.active())) { status.status("连接或传输状态已变化",false); return; }
        long id = (new java.security.SecureRandom().nextLong() & ((1L << 53) - 1));
        if (id == 0) id = 1;
        final PeerIdentity filePeer = watch.peer;
        final String fileProfile=watch.profile;
        fileTransfer = new FileTransfer(session.transport::send,
                () -> getContentResolver().openInputStream(uri),
                (message, active) -> { status.status(message, active); updateSendButton(); },
                id, name, size, measuredSpeed, () -> markSynced(fileProfile, filePeer.fingerprint));
        fileTransfer.start();
        updateSendButton();
    }

    private void refreshConnectionButtons() {
        connect.setText(retryPending ? "取消重连" : watch == null ? "自动连接" : "断开手表");
        if(changeWatch!=null)changeWatch.setEnabled(watch==null&&!retryPending&&schema!=null);
        connect.setEnabled(watch != null || schema != null);
        peerSetup.setText(AppPresentation.appAction(library.size()));
        peerSetup.setEnabled(watch == null&&!retryPending);
        if(selectedAppView!=null)selectedAppView.setText(schema==null?"尚未选择应用":
            AppPresentation.target(displayName(selected.profile),schema.app,preferences.contains(fingerprintKey(selected.profile))));
        if(configureApp!=null){
            configureApp.setVisibility(schema==null?View.GONE:View.VISIBLE);
            configureApp.setEnabled(schema!=null&&watch==null&&!retryPending);
            configureApp.setText(schema!=null&&preferences.contains(fingerprintKey(selected.profile))?"查看 / 更改当前应用身份":"配置当前应用身份");
        }
        updateSendButton();
        refreshTransferHeader();
    }

    private final class WatchConnection implements DirectClient.Ui {
        final BluetoothDevice device;
        final PeerIdentity peer;
        final String profile;
        final DirectClient client;
        final boolean retried;

        WatchConnection(PeerIdentity peer, String profile, BluetoothDevice device,boolean retried) {
            this.retried=retried;
            this.peer = peer;
            this.profile=profile;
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
                session = new AuthenticatedSession(profile, peer.app, peer.fingerprint, client::sendApplication);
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
                boolean allowed=AutoConnectPolicy.canRetry(retried,selectedMatches(profile,peer.fingerprint),destroyed);
                stopWatch(allowed?"旧凭据被明确拒绝，正在重新连接一次…":"身份认证未通过，请手动重试");
                if(!allowed)return;
                try{DirectClient.clearLocal(MainActivity.this,device.getAddress(),peer);}catch(SecurityException e){connection.setText("无法读取蓝牙设备权限");return;}
                retryPending=true;final long epoch=connectionEpoch;refreshConnectionButtons();
                main.postDelayed(()->{
                    if(!retryPending||epoch!=connectionEpoch)return;
                    if(watch!=null||destroyed||!selectedMatches(profile,peer.fingerprint)){stopWatch("自动重连已取消");return;}
                    startWatch(device,true);
                },1200);
            });
        }
    }

    private void previewMessage() {
        try {
            org.json.JSONObject message = formMessage();
            output.setText(message.toString(2) + "\n\n"
                    + "传输计划 · " + MessageParts.split(message, schema.maxBodyBytes).size() + " 片");
            showTransferText("消息预览",output.getText());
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
            (selected==null||!selected.profile.equals(authenticatedPeer))||!idleForForm())return;
        try {
            MemoQuery query = MemoQuery.supports(schema) ?
                    new MemoQuery(memoIdInput.getText() == null ? "" : memoIdInput.getText().toString().trim()) : null;
            session.fetch(schema, query);
        } catch (org.json.JSONException e) { output.setText(e.getMessage()); }
    }
    private boolean idleForForm(){
        return dlcSync==null && dlcPull==null && (transfer!=null&&!transfer.active())&&(fileTransfer==null||!fileTransfer.active())&&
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
        private final String peer,profile;
        private final String fingerprint;
        private final MessageTransport transport;
        private final SessionCheck check;
        private boolean ready;
        private final Incoming incoming;
        private FormPull activePull;
        private final java.util.LinkedHashMap<Long,FormPull> pulls=new java.util.LinkedHashMap<>();
        private final Runnable pullTimeout=()->cancelPull("手表没有返回整份表单，旧版应用可能不支持获取信息");
        boolean pulling(){return activePull!=null;}
        void cancelPull(String status){
            if(activePull!=null){activePull.cancel();activePull=null;main.removeCallbacks(pullTimeout);if(!status.isEmpty())output.setText(status);updateSendButton();}
        }
        void fetch(Schema target, MemoQuery memo){
            if(pulling())return;
            try{
                lastId=Math.max(System.currentTimeMillis(),lastId+1);
                FormPull pull=new FormPull(target,lastId,memo);
                activePull=pull;pulls.put(pull.id,pull);
                while(pulls.size()>8)pulls.remove(pulls.keySet().iterator().next());
                output.setText(memo == null ? "正在从手表读取整份表单…" : "正在读取备忘录…");updateSendButton();
                main.postDelayed(pullTimeout,20000);
                transport.send(pull.request(),error->main.post(()->{
                    if(error!=null&&session==this&&activePull==pull)cancelPull("读取请求发送失败");
                }));
            }catch(Exception e){cancelPull("无法请求表单");}
        }
        private final Runnable timeout = () -> fail("手表应用未回复，请打开表单二维码页后重连");

        private AuthenticatedSession(String profile, String peer, String fingerprint, MessageTransport transport) {
            this.profile=profile;
            this.peer = peer;
            this.fingerprint = fingerprint;
            this.transport = transport;
            this.check = new SessionCheck(peer);
            this.incoming = new Incoming(library.forProfile(profile), peer, (app, incomingSchema, message) -> {
                String key = "received:" + profile;
                String value = incomingSchema.name + "\n" + message.optJSONObject("data").toString();
                String timeKey = AppState.syncKey(profile, fingerprint);
                boolean saved = preferences.edit().putString(key, value)
                        .putLong(timeKey, AppState.syncTime(preferences.getLong(timeKey,0L),System.currentTimeMillis())).commit();
                if (saved) refreshAppCards();
                if (saved && selected != null && selected.profile.equals(profile)) receivedView.setText(value);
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
                if ("qld_batch_ack".equals(message.optString("t"))) {
                    if (dlcSync != null) dlcSync.receive(message);
                } else if (message.optString("t").startsWith("qld_batch_")) {
                    if (dlcPull != null) dlcPull.receive(message);
                } else if (message.optString("t").startsWith("qlf_")) {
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
                        else if(pull.pending()) {
                            main.removeCallbacks(pullTimeout);
                            main.postDelayed(pullTimeout, 20000);
                        }
                    }
                    final FormPull completed = pull == activePull && pull != null && !pull.pending()
                            && ack != null && ack.optBoolean("ok") ? pull : null;
                    if (ack != null) transport.send(ack, error -> main.post(() -> {
                        if (session != this) return;
                        if (error != null) {
                            if (completed != null && activePull == completed) cancelPull("接收回执发送失败");
                            return;
                        }
                        if (completed != null && activePull == completed) finishPull(completed);
                    }));
                } else transfer.receive(message);
            } else if (check.accepts(message)) {
                // Newer peers may optionally identify the displayed app. Older peers
                // only certify the installed bundle; same-bundle profiles require the
                // explicit human confirmation before connection.
                String declared=library.identityName(profile);
                if(message.has("appName")&&!declared.isEmpty()&&!declared.equals(message.optString("appName"))){
                    fail("手表当前应用与所选应用不一致，已拒绝同步");return;
                }
                main.removeCallbacks(timeout);
                ready = true;
                authenticatedPeer = profile;
                if(watch!=null&&profile.equals(watch.profile)&&fingerprint.equals(watch.peer.fingerprint))try{preferences.edit().putString(AutoConnectPolicy.deviceKey(profile,fingerprint),watch.device.getAddress()).apply();}catch(SecurityException ignored){}
                transfer = new Transfer(transport::send, status -> {
                    output.setText(status);
                    updateSendButton();
                }, () -> markSynced(profile, fingerprint));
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

        private void finishPull(FormPull pull) {
            JSONObject data = pull.take();
            activePull = null;
            main.removeCallbacks(pullTimeout);
            if (data == null || schema != pull.schema) { updateSendButton(); return; }
            if (pull.memo == null) {
                markSynced(profile, fingerprint);
                offerSnapshot(this, pull, data);
            } else {
                try {
                    if (pull.memo.accept(data)) { fetch(pull.schema, pull.memo); return; }
                    output.setText(pull.memo.result(data));
                    markSynced(profile, fingerprint);
                } catch (org.json.JSONException e) { output.setText(e.getMessage()); }
            }
            updateSendButton();
        }

        private void fail(String reason) {
            if (session == this) stopWatch(reason);
        }
    }

    @Override protected void onDestroy() {
        destroyed=true;
        if (dlcCenter != null) dlcCenter.close();
        stopWatch("手表已断开");
        super.onDestroy();
    }

    private void updateSendButton() {
        boolean pulling=session!=null&&session.pulling();
        boolean idleFile = dlcPull==null&&dlcSync==null&&!pulling&&(fileTransfer == null || !fileTransfer.active());
        boolean idleSpeed = speedCheck == null || !speedCheck.active();
        fileButton.setEnabled(transfer != null && !transfer.active() && idleFile && idleSpeed);
        fileButton.setText("选择文件");
        if(transferCancelFile!=null)transferCancelFile.setVisibility(fileTransfer!=null&&fileTransfer.active()?View.VISIBLE:View.GONE);
        if(transferFileHint!=null)transferFileHint.setText(watch!=null&&!hasFileCapability(watch.profile)
                ?"当前应用尚未配置文件接收协议，请先扫描对应二维码。":"连接支持文件的手表应用后选择文件");
        if(fetchButton!=null)fetchButton.setEnabled(transfer!=null&&idleForForm()&&schema!=null&&"receive".equals(schema.direction)&&selected!=null&&selected.profile.equals(authenticatedPeer));
        if(updateAppButton!=null)updateAppButton.setEnabled(dlcSync==null&&schema!=null&&!pulling&&(transfer==null||!transfer.active())&&(fileTransfer==null||!fileTransfer.active())&&(speedCheck==null||!speedCheck.active()));
        if (memoIdInput != null) memoIdInput.setEnabled(!pulling);
        send.setEnabled(!MemoQuery.supports(schema) && transfer != null && !transfer.active() && idleFile && idleSpeed && schema != null && schema.direction.equals("receive") && selected!=null&&selected.profile.equals(authenticatedPeer));
    }

    private void sendMessage() {
        if (MemoQuery.supports(schema) || !idleForForm() || transfer == null || schema == null || !schema.direction.equals("receive") || (selected==null||!selected.profile.equals(authenticatedPeer))) return;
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
