package com.quantstrato.quantumlink;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;

final class FormLibrary {
    static final int LIMIT = 5;
    private final List<Entry> entries = new ArrayList<>();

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
            for (int i = 0; i < codes.length() && i < LIMIT; i++) {
                try {
                    importCode(codes.getString(i));
                } catch (JSONException ignored) {
                    // A stale descriptor should not hide other saved forms.
                }
            }
        } catch (JSONException ignored) { }
    }

    Entry importCode(String code) throws JSONException {
        Schema schema = Schema.parse(code);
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
        if (entries.size() >= LIMIT) throw new JSONException("最多保存 5 份表单，请先删除一份");
        Entry entry = new Entry(code, schema);
        entries.add(entry);
        return entry;
    }

    // Staging never mutates the currently saved library.
    FormLibrary replacement(Entry previous, String code) throws JSONException {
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
        JSONArray result = new JSONArray();
        for (Entry entry : entries) result.put(entry.code);
        return result.toString();
    }
}
