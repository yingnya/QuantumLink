package com.quantstrato.quantumlink;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.SharedPreferences;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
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
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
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
    private LinearLayout form, appsPage, devicePage, dataPage, settingsPage;
    private TextView receivedView;
    private TextView heading, output, connection, importStatus;
    private MaterialButton preview, send, connect, peerSetup, removeForm, forms;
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
    private final Handler main = new Handler(Looper.getMainLooper());
    private AuthenticatedSession session;

    private String authenticatedPeer;
    private final QrParts qrParts = new QrParts();
    private Schema schema;
    private long lastId;
    private final ActivityResultLauncher<ScanOptions> scan = registerForActivityResult(
            new ScanContract(), result -> {
                if (result.getContents() != null) importCode(result.getContents());
            });

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        preferences = getSharedPreferences("forms", MODE_PRIVATE);
        library = new FormLibrary(preferences.getString("catalog", "[]"));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle("QuantumLink");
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
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(content);

        appsPage = page(content);
        devicePage = page(content);
        dataPage = page(content);
        settingsPage = page(content);
        appsPage.addView(sectionTitle("我的应用", "扫描手表上的二维码，添加应用协议。"));
        forms = button("已保存应用", this::chooseApp);
        appsPage.addView(forms);
        appsPage.addView(button("扫描协议二维码", () -> scan.launch(new ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .addExtra(com.google.zxing.client.android.Intents.Scan.CHARACTER_SET, "UTF-8")
                .setPrompt("对准手表上的协议二维码").setBeepEnabled(false))));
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
        appsPage.addView(heading);
        removeForm = button("删除此表单", this::removeSelected);
        appsPage.addView(removeForm);
        devicePage.addView(sectionTitle("连接手表", "选择已配对的手表，连接对应应用。"));
        peerSetup = button("设置手表应用指纹", this::setupPeer);
        devicePage.addView(peerSetup);
        connect = button("连接已配对的手表", this::connectOrDisconnect);
        devicePage.addView(connect);
        connection = label("手表未连接", 14);
        devicePage.addView(connection);
        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        dataPage.addView(sectionTitle("数据传输", "发送表单，或查看手表发来的内容。"));
        dataPage.addView(button("选择当前应用的协议", this::chooseForm));
        dataPage.addView(form);
        preview = button("预览消息 JSON", this::previewMessage);
        preview.setEnabled(false);
        dataPage.addView(preview);
        output = label("", 15);
        output.setTextIsSelectable(true);
        dataPage.addView(output);
        send = button("发送到手表", this::sendMessage);
        send.setEnabled(false);
        dataPage.addView(send);
        receivedView = label("尚未收到手表数据", 15);
        receivedView.setTextIsSelectable(true);
        dataPage.addView(receivedView);
        settingsPage.addView(sectionTitle("关于 QuantumLink", "面向手表应用的开放互联工具。"));
        settingsPage.addView(button("GitHub 开源项目", () -> {
            Intent browser = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/yingnya/QuantumLink"));
            if (browser.resolveActivity(getPackageManager()) != null) startActivity(browser);
        }));
        BottomNavigationView dock = new BottomNavigationView(this);
        dock.getMenu().add(0, 1, 0, "应用").setIcon(android.R.drawable.ic_menu_agenda);
        dock.getMenu().add(0, 2, 1, "设备").setIcon(android.R.drawable.ic_menu_manage);
        dock.getMenu().add(0, 3, 2, "传输").setIcon(android.R.drawable.ic_menu_send);
        dock.getMenu().add(0, 4, 3, "设置").setIcon(android.R.drawable.ic_menu_preferences);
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
            selectForm(library.importCode(joined));
            saveLibrary();
            importStatus.setText("表单已导入");
        } catch (Exception error) {
            importStatus.setText("二维码未导入\n" + error.getMessage());
        }
    }

    private void chooseApp() {
        Map<String, FormLibrary.Entry> apps = new LinkedHashMap<>();
        for (int i = 0; i < library.size(); i++) {
            FormLibrary.Entry entry = library.get(i);
            if (!apps.containsKey(entry.schema.app)) apps.put(entry.schema.app, entry);
        }
        List<FormLibrary.Entry> entries = new ArrayList<>(apps.values());
        String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            Schema app = entries.get(i).schema;
            names[i] = app.appName + "\n" + app.app;
        }
        new MaterialAlertDialogBuilder(this).setTitle("已保存应用")
                .setItems(names, (dialog, index) -> {
                    selectForm(entries.get(index));
                    saveLibrary();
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

    private void saveLibrary() {
        preferences.edit().putString("catalog", library.save())
                .putInt("selected", library.indexOf(selected)).apply();
    }

    private void selectForm(FormLibrary.Entry entry) {
        forms.setText("已保存应用 · 协议 " + library.size() + "/" + FormLibrary.LIMIT);
        forms.setEnabled(library.size() > 0);
        if (watch != null && (entry == null || !watch.peer.app.equals(entry.schema.app))) {
            stopWatch("表单目标已切换，请连接对应的手表应用");
        }
        if (entry != selected || entry == null) {
            selected = entry;
            schema = entry == null ? null : entry.schema;
            heading.setText(schema == null ? "尚未导入表单" : schema.appName + "\n" + schema.app
                    + "\n手表接收：" + (hasDirection(schema.app, "receive") ? "已配置" : "请扫描接收协议")
                    + "   手表发送：" + (hasDirection(schema.app, "send") ? "已配置" : "请扫描发送协议"));
            output.setText("");
            form.removeAllViews();
            inputs.clear();
            if (schema != null && schema.direction.equals("receive")) renderFields();
            if (schema != null) receivedView.setText(preferences.getString("received:" + schema.app, "尚未收到手表数据"));
        }
        removeForm.setEnabled(schema != null);
        preview.setEnabled(schema != null && schema.direction.equals("receive"));
        refreshConnectionButtons();
    }

    private boolean hasDirection(String app, String direction) {
        for (int i = 0; i < library.size(); i++) {
            Schema item = library.get(i).schema;
            if (item.app.equals(app) && item.direction.equals(direction)) return true;
        }
        return false;
    }

    private void renderFields() {
        for (Schema.Field field : schema.fields) {
            if ("b".equals(field.kind)) {
                MaterialSwitch input = new MaterialSwitch(this);
                input.setText(field.label);
                form.addView(input);
                inputs.put(field.key, input);
            } else {
                TextInputLayout box = new TextInputLayout(this);
                box.setHint(field.label);
                TextInputEditText input = new TextInputEditText(box.getContext());
                input.setInputType("i".equals(field.kind)
                        ? InputType.TYPE_CLASS_NUMBER
                        : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                box.addView(input);
                form.addView(box);
                inputs.put(field.key, input);
            }
        }
    }

    private String fingerprintKey(String app) { return "peer:" + app; }

    private void setupPeer() {
        if (schema == null) return;
        String app = schema.app;
        TextInputEditText input = new TextInputEditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setHint(app + "_…");
        input.setText(preferences.getString(fingerprintKey(app), ""));
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("设置手表应用指纹")
                .setMessage("请从手表应用开发者处获取对应签名版本的公开指纹。")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(button -> {
                    String value = input.getText().toString().trim();
                    try {
                        new PeerIdentity(app, value);
                        preferences.edit().putString(fingerprintKey(app), value).apply();
                        connection.setText("已保存手表应用指纹");
                        dialog.dismiss();
                    } catch (IllegalArgumentException error) {
                        input.setError(error.getMessage());
                    }
                }));
        dialog.show();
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
        if (session != null) main.removeCallbacks(session.timeout);
        session = null;
        if (transfer != null) transfer.cancel();
        transfer = null;
        authenticatedPeer = null;
        connection.setText(reason);
        refreshConnectionButtons();
    }

    private void refreshConnectionButtons() {
        connect.setText(watch == null ? "连接已配对的手表" : "断开手表");
        connect.setEnabled(watch != null || schema != null);
        peerSetup.setEnabled(schema != null && watch == null);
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
                session = new AuthenticatedSession(peer.app, client::sendApplication);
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
                            if (watch != null) return;
                            DirectClient.clearLocal(MainActivity.this, device.getAddress());
                            startWatch(device);
                        }).show();
            });
        }
    }

    private void previewMessage() {
        try {
            org.json.JSONObject message = formMessage();
            output.setText(message.toString(2) + "\n\n"
                    + "传输计划 · " + MessageParts.split(message).size() + " 片");
        } catch (Exception error) {
            output.setText(error.getMessage());
        }
    }

    private org.json.JSONObject formMessage() throws org.json.JSONException {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Schema.Field field : schema.fields) {
            View input = inputs.get(field.key);
            if (input instanceof MaterialSwitch) {
                values.put(field.key, ((MaterialSwitch) input).isChecked());
            } else {
                String value = ((TextInputEditText) input).getText().toString();
                if ("i".equals(field.kind)) {
                    try { values.put(field.key, Integer.parseInt(value)); }
                    catch (NumberFormatException error) {
                        throw new IllegalArgumentException(field.label + "需要整数");
                    }
                } else values.put(field.key, value);
            }
        }
        lastId = Math.max(System.currentTimeMillis(), lastId + 1);
        return schema.encode(lastId, values);
    }

    private interface MessageTransport {
        void send(JSONObject message, Consumer<Exception> completion);
    }

    private final class AuthenticatedSession {
        private final String peer;
        private final MessageTransport transport;
        private final SessionCheck check;
        private boolean ready;
        private final Incoming incoming;
        private final Runnable timeout = () -> fail("手表应用未回复，请打开表单二维码页后重连");

        private AuthenticatedSession(String peer, MessageTransport transport) {
            this.peer = peer;
            this.transport = transport;
            this.check = new SessionCheck(peer);
            this.incoming = new Incoming(library, peer, (app, incomingSchema, message) -> {
                String key = "received:" + app;
                String value = incomingSchema.name + "\n" + message.optJSONObject("data").toString();
                boolean saved = preferences.edit().putString(key, value).commit();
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
                if ("ql_part".equals(message.optString("t"))) {
                    JSONObject ack = incoming.receive(message, System.currentTimeMillis());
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
                });
                connection.setText("手表应用已就绪 · " + peer);
                updateSendButton();
            }
        }

        private void fail(String reason) {
            if (session == this) stopWatch(reason);
        }
    }

    @Override protected void onDestroy() {
        stopWatch("手表已断开");
        super.onDestroy();
    }

    private void updateSendButton() {
        send.setEnabled(transfer != null && !transfer.active() && schema != null && schema.direction.equals("receive") && schema.app.equals(authenticatedPeer));
    }

    private void sendMessage() {
        if (transfer == null || schema == null || !schema.direction.equals("receive") || !schema.app.equals(authenticatedPeer)) return;
        try { transfer.start(formMessage()); }
        catch (Exception error) { output.setText(error.getMessage()); }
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
