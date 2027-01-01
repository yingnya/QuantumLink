package com.quantstrato.quantumlink;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;

final class FormLibrary {
    static final int LIMIT = 64;
    private final List<Entry> entries = new ArrayList<>();
    // Keep unknown newer descriptors verbatim. The stable app never interprets
    // them, renders them, routes them, or discards them on a later save.
    private final List<Object> unknown = new ArrayList<>();
    private String unreadableCatalog;

    static final class Entry {
        final String code;
        final Schema schema;

        Entry(String code, Schema schema) {
            this.code = code;
            this.schema = schema;
        }
    }

    FormLibrary(String saved) {
        try {
            JSONArray codes = new JSONArray(saved);
            for (int i = 0; i < codes.length(); i++) {
                Object raw = codes.opt(i);
                try {
                    if (!(raw instanceof String)) throw new JSONException("未知协议");
                    importParsed((String)raw, Schema.parse((String)raw));
                } catch (JSONException ignored) {
                    unknown.add(raw);
                }
            }
        } catch (JSONException ignored) { unreadableCatalog = saved; }
    }

    Entry importCode(String code) throws JSONException {
        return importCode(code, null);
    }

    Entry importCode(String code, String savedName) throws JSONException {
        Schema schema = Schema.parse(code);
        if(unreadableCatalog != null) throw new JSONException("目录格式未知，已保留原数据");
        if (schema.hasAppName && nameConflict(schema, savedName)) {
            throw new JSONException("该包名已属于另一应用："+canonicalName(schema.app,savedName)
                +"。同一手表不能同时安装两个相同包名的应用。原应用和指纹已保留。"
                +"如确实更换应用，请从原应用进入「更新应用 / 更新表单」并确认；否则请使用不同包名的安装包。");
        }
        return importParsed(code, schema);
    }

    String canonicalName(String app, String savedName) {
        String name = null;
        for(int i=entries.size()-1;i>=0;i--){
            Schema s=entries.get(i).schema;
            if(app.equals(s.app)&&s.hasAppName){name=s.appName;break;}
        }
        return name != null && savedName != null && !savedName.trim().isEmpty() ? savedName : name;
    }

    boolean nameConflict(Schema schema,String savedName) {
        String name=canonicalName(schema.app,savedName);
        return schema.hasAppName && name!=null && !name.equals(schema.appName);
    }

    private Entry importParsed(String code, Schema schema) throws JSONException {
        for (int i = 0; i < entries.size(); i++) {
            Entry old = entries.get(i);
            if (old.code.equals(code)) return old;
            if (old.schema.app.equals(schema.app) && old.schema.type.equals(schema.type)
                    && old.schema.direction.equals(schema.direction)) {
                Entry updated = new Entry(code, schema);
                entries.set(i, updated);
                return updated;
            }
        }
        if (entries.size() >= LIMIT) throw new JSONException("最多保存 "+LIMIT+" 份协议，请先删除一份");
        Entry entry = new Entry(code, schema);
        entries.add(entry);
        return entry;
    }

    // Staging never mutates the currently saved library.
    FormLibrary replacement(Entry previous, String code) throws JSONException {
        if(unreadableCatalog!=null)throw new JSONException("目录格式未知，已保留原数据");
        if(indexOf(previous)<0)throw new JSONException("原表单已变更，请重新开始更新");
        Schema next=Schema.parse(code);
        if(!next.app.equals(previous.schema.app))throw new JSONException("新二维码包名与当前应用不一致，请另行添加");
        FormLibrary staged=new FormLibrary(save());
        int index=indexOf(previous);
        staged.entries.remove(index);
        for(Entry e:staged.entries)if(e.schema.app.equals(next.app)&&e.schema.type.equals(next.type)&&e.schema.direction.equals(next.direction))
            throw new JSONException("目标协议已存在，请先选择要更新的协议");
        staged.entries.add(index,new Entry(code,next));
        return staged;
    }

    int size() { return entries.size(); }
    Entry get(int index) { return entries.get(index); }
    int indexOf(Entry entry) { return entries.indexOf(entry); }
    void remove(Entry entry) { entries.remove(entry); }

    String save() {
        if (unreadableCatalog != null) return unreadableCatalog;
        JSONArray result = new JSONArray();
        for (Entry entry : entries) result.put(entry.code);
        for (Object raw : unknown) result.put(raw);
        return result.toString();
    }
}
