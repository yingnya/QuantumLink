package com.quantstrato.quantumlink;

import java.io.IOException;
import java.util.*;
import org.json.*;

/** Optional bounded declarative UI. No arbitrary code, intents or URLs. */
final class DlcLayout {
    static final Set<String> COLORS=Collections.unmodifiableSet(new HashSet<>(Arrays.asList("rose","blue","green","amber","neutral")));
    static final Set<String> ICONS=Collections.unmodifiableSet(new HashSet<>(Arrays.asList("note","sync","folder","star","grid","info")));
    static final class Section {
        final String kind,title,subtitle,color,icon;
        final List<String> actions;
        Section(String kind,String title,String subtitle,String color,String icon,List<String> actions){
            this.kind=kind;this.title=title;this.subtitle=subtitle;this.color=color;this.icon=icon;
            this.actions=Collections.unmodifiableList(new ArrayList<>(actions));
        }
    }
    final String subtitle,color,icon,empty,detailTitle,editorTitle;
    final List<Section> sections;
    private DlcLayout(String subtitle,String color,String icon,String empty,String detail,String editor,List<Section> sections){
        this.subtitle=subtitle;this.color=color;this.icon=icon;this.empty=empty;this.detailTitle=detail;this.editorTitle=editor;
        this.sections=Collections.unmodifiableList(new ArrayList<>(sections));
    }
    private static void keys(JSONObject obj,String... allowed)throws IOException{
        Set<String> valid=new HashSet<>(Arrays.asList(allowed));
        for(Iterator<String> it=obj.keys();it.hasNext();)if(!valid.contains(it.next()))throw new IOException("布局含不受支持的字段");
    }
    private static String text(JSONObject obj,String name,int max,String fallback)throws IOException{
        if(!obj.has(name))return fallback;
        Object value=obj.opt(name);
        if(!(value instanceof String)||((String)value).length()>max)throw new IOException("布局文字无效 "+name);
        return (String)value;
    }
    private static String token(JSONObject obj,String name,Set<String> allowed,String fallback)throws IOException{
        String v=text(obj,name,20,fallback);
        if(!allowed.contains(v))throw new IOException("布局样式不受支持 "+name);
        return v;
    }
    static DlcLayout parse(JSONObject ui,boolean records)throws Exception{
        if(!ui.has("layout"))return null; // Existing signed DLCs keep their original behavior.
        JSONObject l=ui.getJSONObject("layout");
        keys(l,"v","subtitle","color","icon","emptyText","detailTitle","editorTitle","sections");
        if(!(l.opt("v") instanceof Number)||l.getDouble("v")!=1)throw new IOException("布局版本不受支持");
        String color=token(l,"color",COLORS,"rose"),icon=token(l,"icon",ICONS,records?"note":"grid");
        JSONArray declared=ui.getJSONArray("actions");
        if(declared.length()<1||declared.length()>12)throw new IOException("界面操作数量无效");
        Set<String> names=new HashSet<>();
        for(int i=0;i<declared.length();i++){
            String run=declared.getJSONObject(i).getString("run");
            if(!names.add(run)||!run.matches("[a-zA-Z0-9_.-]{1,64}"))throw new IOException("布局操作 ID 无效或重复");
        }
        JSONArray rows=l.getJSONArray("sections");
        if(rows.length()<1||rows.length()>10)throw new IOException("布局分组数量无效");
        List<Section> sections=new ArrayList<>();Set<String> used=new HashSet<>();
        boolean data=false;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            keys(row,"kind","title","subtitle","color","icon","actions");
            String kind=text(row,"kind",20,"");
            String title=text(row,"title",60,""),sub=text(row,"subtitle",200,"");
            String c=token(row,"color",COLORS,color),ic=token(row,"icon",ICONS,icon);
            List<String> actions=new ArrayList<>();
            if("actions".equals(kind)){
                JSONArray refs=row.getJSONArray("actions");
                if(refs.length()<1||refs.length()>6)throw new IOException("布局操作分组无效");
                for(int n=0;n<refs.length();n++){
                    String ref=refs.getString(n);
                    if(!names.contains(ref)||!used.add(ref))throw new IOException("布局操作不存在或重复");
                    actions.add(ref);
                }
            }else{
                if(row.has("actions"))throw new IOException("此分组不能声明操作");
                if("records".equals(kind)||"articles".equals(kind)){
                    if(data||records!="records".equals(kind))throw new IOException("数据布局与模型不匹配");
                    data=true;
                }else if(!"card".equals(kind))throw new IOException("布局控件不受支持");
            }
            sections.add(new Section(kind,title,sub,c,ic,actions));
        }
        if(!used.equals(names)||records&&!data)throw new IOException("布局遗漏操作或记录列表");
        return new DlcLayout(text(l,"subtitle",200,""),color,icon,text(l,"emptyText",100,"暂无记录"),
                text(l,"detailTitle",60,"记录详情"),text(l,"editorTitle",60,"编辑记录"),sections);
    }
}
