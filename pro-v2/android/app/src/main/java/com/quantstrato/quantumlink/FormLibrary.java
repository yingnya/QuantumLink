package com.quantstrato.quantumlink;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.*;

/** Persistent local app cards; profile keys never become on-wire package names. */
final class FormLibrary {
    static final int LIMIT = 64;
    private static final int PROFILE_LIMIT = 512;
    private final List<Entry> entries = new ArrayList<>();
    private final List<Object> unknown=new ArrayList<>();
    private String unreadableCatalog;
    // Keep names reserved across deletion so an unrelated app cannot inherit old local data.
    private final Map<String,Identity> identities = new LinkedHashMap<>();
    private static final class Identity {
        final String app, name;
        Identity(String app,String name){this.app=app;this.name=name;}
    }
    static final class Entry {
        final String code, profile;
        final Schema schema;
        Entry(String code, Schema schema, String profile) {
            this.code=code;this.schema=schema;this.profile=profile;
        }
    }
    FormLibrary(String saved){this(saved,app->"");}
    FormLibrary(String saved,java.util.function.Function<String,String> savedName) {
        try {
            if(saved.trim().startsWith("{")){
                JSONObject state=new JSONObject(saved);
                if(state.optInt("version")!=2)throw new JSONException("未知目录版本");
                JSONArray profiles=state.getJSONArray("profiles"), forms=state.getJSONArray("entries");
                if(profiles.length()>PROFILE_LIMIT)throw new JSONException("目录身份超限");
                JSONArray opaque=state.optJSONArray("opaque");
                if(opaque!=null)for(int i=0;i<opaque.length();i++)unknown.add(opaque.opt(i));
                for(int i=0;i<profiles.length()&&i<PROFILE_LIMIT;i++){
                    JSONObject p=profiles.getJSONObject(i);
                    String key=p.getString("key"), app=p.getString("app"), name=p.getString("name");
                    if(validProfile(key,app)&&name.length()<=30) identities.put(key,new Identity(app,name));
                }
                for(int i=0;i<forms.length();i++)try{
                    if(entries.size()>=LIMIT)throw new JSONException("目录超限");
                    JSONObject row=forms.getJSONObject(i);
                    String code=row.getString("code"),profile=row.getString("profile");
                    Schema schema=DlcDeclaration.parse(code);Identity identity=identities.get(profile);
                    if(identity==null||!identity.app.equals(schema.app)||
                        (schema.hasAppName&&!identity.name.equals(schema.appName)))throw new JSONException("未知身份");
                    add(code,schema,profile);
                }catch(JSONException ignored){unknown.add(forms.opt(i));}
            }else{
                // v1–test.2 used arrays of bare codes. Retain raw bundle preference keys
                // for the first local identity so existing fingerprints/drafts are preserved.
                JSONArray codes=new JSONArray(saved);
                Map<String,List<Schema>> candidates=new LinkedHashMap<>();
                for(int i=0;i<codes.length();i++)try{
                    Object raw=codes.opt(i);if(!(raw instanceof String))continue;
                    Schema schema=DlcDeclaration.parse((String)raw);
                    if(!candidates.containsKey(schema.app))candidates.put(schema.app,new ArrayList<>());
                    if(schema.hasAppName)candidates.get(schema.app).add(schema);
                }catch(JSONException ignored){}
                for(Map.Entry<String,List<Schema>> item:candidates.entrySet()){
                    if(identities.size()>=PROFILE_LIMIT)break;
                    String app=item.getKey(),name=item.getValue().isEmpty()?"":item.getValue().get(0).appName;
                    String former=savedName.apply(app);
                    for(Schema schema:item.getValue())if(schema.appName.equals(former)){name=former;break;}
                    identities.put(app,new Identity(app,name));
                }
                for(int i=0;i<codes.length();i++)try{
                    Object raw=codes.opt(i);if(!(raw instanceof String))throw new JSONException("未知协议");
                    importCode((String)raw);
                }catch(JSONException ignored){unknown.add(codes.opt(i));}
            }
        } catch (JSONException ignored) {unreadableCatalog=saved;entries.clear();identities.clear();unknown.clear();}
    }
    private static boolean validProfile(String key,String app){
        return app.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+") &&
                (key.equals(app)||key.matches(java.util.regex.Pattern.quote(app)+"#[0-9a-f]{24}"));
    }
    private static String hashed(String app,String name)throws JSONException{
        try{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest((app+"\n"+name).getBytes(StandardCharsets.UTF_8));
            StringBuilder s=new StringBuilder(app+"#");
            for(int i=0;i<12;i++)s.append(String.format(Locale.ROOT,"%02x",hash[i]&255));
            return s.toString();
        }catch(Exception e){throw new JSONException("无法建立独立应用身份");}
    }
    private String resolve(Schema schema) throws JSONException {
        List<String> matches=new ArrayList<>();
        for(Map.Entry<String,Identity> item:identities.entrySet()){
            Identity i=item.getValue();
            if(!schema.app.equals(i.app))continue;
            matches.add(item.getKey());
            if(schema.hasAppName && schema.appName.equals(i.name))return item.getKey();
        }
        if(!schema.hasAppName&&matches.size()>1)
            throw new JSONException("多个应用使用相同包名，旧版二维码缺少应用名称；请扫描带 appName 的新版协议");
        if(!schema.hasAppName&&matches.size()==1)return matches.get(0);
        // A legacy singleton may adopt its first explicit application name.
        if(schema.hasAppName&&matches.size()==1&&identities.get(matches.get(0)).name.isEmpty())return matches.get(0);
        return matches.isEmpty()?schema.app:hashed(schema.app,schema.appName);
    }
    Entry importCode(String code) throws JSONException {
        if(unreadableCatalog!=null)throw new JSONException("目录格式未知，原数据已保留");
        Schema schema = DlcDeclaration.parse(code);
        for(Entry old:entries)if(old.code.equals(code))return old;
        String profile=resolve(schema);
        boolean newProfile=!identities.containsKey(profile);
        if(newProfile&&identities.size()>=PROFILE_LIMIT)throw new JSONException("本机应用身份记录过多");
        Identity prior=identities.get(profile);
        if(prior!=null&&(!prior.app.equals(schema.app)||schema.hasAppName&&!prior.name.isEmpty()&&!prior.name.equals(schema.appName)))
            throw new JSONException("应用身份冲突，请检查新版协议");
        Entry entry=add(code,schema,profile);
        if(newProfile||prior.name.isEmpty()&&schema.hasAppName)
            identities.put(profile,new Identity(schema.app,schema.hasAppName?schema.appName:""));
        return entry;
    }
    private Entry add(String code,Schema schema,String profile)throws JSONException {
        for (int i=0;i<entries.size();i++) {
            Entry old=entries.get(i);
            if(old.profile.equals(profile)&&old.schema.type.equals(schema.type)&&old.schema.direction.equals(schema.direction)){
                Entry updated=new Entry(code,schema,profile);entries.set(i,updated);return updated;
            }
        }
        if(entries.size()>=LIMIT)throw new JSONException("最多保存 "+LIMIT+" 份协议，请先删除一份");
        Entry entry=new Entry(code,schema,profile);entries.add(entry);return entry;
    }
    FormLibrary replacement(Entry previous,String code)throws JSONException {
        if(unreadableCatalog!=null)throw new JSONException("目录格式未知，原数据已保留");
        if(indexOf(previous)<0)throw new JSONException("原表单已变更，请重新开始更新");
        Schema next=DlcDeclaration.parse(code);
        if(!next.app.equals(previous.schema.app))throw new JSONException("新二维码包名与当前应用不一致，请另行添加");
        Identity identity=identities.get(previous.profile);
        if(next.hasAppName&&!identity.name.isEmpty()&&!next.appName.equals(identity.name))
            throw new JSONException("新二维码属于另一应用，请用＋单独添加，不会覆盖原应用");
        if(!next.hasAppName&&sharedBundle(previous.profile))
            throw new JSONException("旧二维码无法区分同包名应用，请使用带应用名称的新版");
        FormLibrary staged=new FormLibrary(save());int index=indexOf(previous);
        staged.entries.remove(index);
        for(Entry e:staged.entries)if(e.profile.equals(previous.profile)&&e.schema.type.equals(next.type)&&e.schema.direction.equals(next.direction))
            throw new JSONException("目标协议已存在，请先选择要更新的协议");
        if(identity.name.isEmpty()&&next.hasAppName)staged.identities.put(previous.profile,new Identity(next.app,next.appName));
        staged.entries.add(index,new Entry(code,next,previous.profile));return staged;
    }
    List<String> profiles(){
        Set<String> keys=new LinkedHashSet<>();for(Entry e:entries)keys.add(e.profile);return new ArrayList<>(keys);
    }
    String bundle(String profile){Identity i=identities.get(profile);return i==null?profile:i.app;}
    boolean sharedBundle(String profile){
        String bundle=bundle(profile);int count=0;
        for(String key:profiles())if(bundle.equals(bundle(key))&&++count>1)return true;return false;
    }
    String identityName(String profile){Identity i=identities.get(profile);return i==null?"":i.name;}
    FormLibrary forProfile(String profile){
        FormLibrary subset=new FormLibrary("[]");
        if(identities.containsKey(profile))subset.identities.put(profile,identities.get(profile));
        for(Entry e:entries)if(e.profile.equals(profile))subset.entries.add(e);return subset;
    }
    int size(){return entries.size();}
    Entry get(int i){return entries.get(i);}
    int indexOf(Entry e){return entries.indexOf(e);}
    void remove(Entry e){entries.remove(e);}
    String save(){
        if(unreadableCatalog!=null)return unreadableCatalog;
        try{
            JSONArray forms=new JSONArray(),profiles=new JSONArray();
            for(Map.Entry<String,Identity> item:identities.entrySet())
                profiles.put(new JSONObject().put("key",item.getKey()).put("app",item.getValue().app).put("name",item.getValue().name));
            for(Entry e:entries)forms.put(new JSONObject().put("code",e.code).put("profile",e.profile));
            return new JSONObject().put("version",2).put("profiles",profiles).put("entries",forms).put("opaque",new JSONArray(unknown)).toString();
        }catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
}
