package com.quantstrato.quantumlink;

import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;

/** Stable preference keys scoped to saved app and protocol; different signatures never share drafts. */
final class AppState {
    static String fingerprintKey(String app) { return "peer:" + app; } // existing storage key
    static String displayNameKey(String app) { return "appName:" + app; }
    static String displayName(FormLibrary library, String app, String saved) {
        if (saved != null && !saved.trim().isEmpty()) return saved;
        String legacy = null;
        for (int i=library.size()-1; i>=0; i--) {
            Schema s=library.get(i).schema;
            if (!library.get(i).profile.equals(app)) continue;
            if (s.hasAppName) return s.appName;
            if (legacy == null) legacy=s.appName;
        }
        return legacy == null || legacy.trim().isEmpty() ? library.bundle(app) : legacy;
    }
    static String syncKey(String app, String fingerprint) { return "lastSyncV1:" + app + "|" + fingerprint; }
    static long syncTime(long prior, long confirmedAt) { return Math.max(prior, confirmedAt); }
    static String selectedKey(String app) { return "lastForm:" + app; }
    static String formKey(Schema schema) { return schema.app+"|"+schema.type+"|"+schema.direction; }
    static String draftKey(Schema schema,String fingerprint) {
        return draftKey(schema.app,schema,fingerprint);
    }
    static String draftKey(String profile,Schema schema,String fingerprint) {
        return "draftV2:" + profile+"|"+schema.type+"|"+schema.direction + ":" + (fingerprint.isEmpty() ? "unconfigured" : fingerprint);
    }
    static String tokenKey(String address,String fingerprint) { return "token_v2_" + fingerprint + "_" + address; }
    static FormLibrary.Entry preferred(FormLibrary library,String app,String savedKey) {
        FormLibrary.Entry first=null, receive=null;
        for(int i=0;i<library.size();i++){
            FormLibrary.Entry e=library.get(i);
            if(!app.equals(e.profile))continue;
            if(formKey(e.schema).equals(savedKey))return e;
            if(first==null)first=e;
            if(receive==null&&"receive".equals(e.schema.direction))receive=e;
        }
        return receive!=null?receive:first;
    }
    static String migratedKey(String draftKey){return "migrated:"+draftKey;}
    static Map<String,Object> compatible(Schema old,Schema next,Map<String,Object> values) {
        Map<String,Object> result=new LinkedHashMap<>();
        for(Schema.Field field:next.fields){
            Schema.Field previous=null;
            for(Schema.Field f:old.fields)if(f.key.equals(field.key)&&f.kind.equals(field.kind))previous=f;
            if(previous==null)continue;
            Object v=values.get(field.key);
            if(usable(next,field,v))result.put(field.key,v);
        }
        return result;
    }
    static Map<String,Object> partial(Schema next,String saved) {
        Map<String,Object> result=new LinkedHashMap<>();
        try {
            JSONObject obj=new JSONObject(saved);
            for(Schema.Field f:next.fields)if(usable(next,f,obj.opt(f.key)))result.put(f.key,obj.opt(f.key));
        }catch(Exception ignored){}
        return result;
    }
    private static boolean usable(Schema schema,Schema.Field f,Object v) {
        if("s".equals(f.kind)){
            if(!(v instanceof String)||((String)v).length()>f.limit)return false;
            String t=(String)v;
            if(!Schema.MEDICAL_CARD.equals(schema.type))return !t.trim().isEmpty();
            if(t.trim().isEmpty())return true;
            if("sex".equals(f.key))return "男".equals(t)||"女".equals(t);
            if("blood".equals(f.key))return java.util.Arrays.asList("A+","A-","B+","B-","AB+","AB-","O+","O-","不详").contains(t);
            return true;
        }
        if("b".equals(f.kind))return v instanceof Boolean;
        if("e".equals(f.kind))return v instanceof String&&f.choices.contains(v);
        if("i".equals(f.kind))return v instanceof Number&&((Number)v).doubleValue()==Math.floor(((Number)v).doubleValue())&&((Number)v).doubleValue()>=0&&((Number)v).doubleValue()<=f.limit;
        return false;
    }
    static Map<String,Object> restore(Schema schema,String saved) {
        Map<String,Object> data=new LinkedHashMap<>();
        try{
            JSONObject raw=new JSONObject(saved);
            if(raw.length()!=schema.fields.size())return data;
            for(Schema.Field field:schema.fields)data.put(field.key,raw.get(field.key));
            schema.encode(1,data); // rejects mismatching or malformed old drafts
            return data;
        } catch(Exception ignored){ return new LinkedHashMap<>(); }
    }
}
