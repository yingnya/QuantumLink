#!/usr/bin/env python3
"""Execute MainActivity's actual dock listeners/navigation methods against the
Material 1.12 selection order (listener runs before selected ID is committed).
This is a local JVM regression harness, not an Android UI instrumentation test.
"""
import pathlib, re, subprocess, tempfile, sys

source = pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else pathlib.Path(__file__).resolve().parents[2]/'android/app/src/main/java/com/quantstrato/quantumlink/MainActivity.java'
s = source.read_text()
def method(name):
    found = re.search(r'    private void '+name+r'\([^\n]*\) \{',s)
    if not found:
        return ''
    start=found.start(); i=found.end(); level=1
    while level:
        if s[i]=='{': level+=1
        elif s[i]=='}': level-=1
        i+=1
    return s[start:i]

wiring=s[s.index('        dock.setOnItemSelectedListener('):s.index('        root.addView(transferFooter') if '        root.addView(transferFooter' in s else s.index('        root.addView(dock);')]
methods='\n'.join(method(n) for n in ('onDockSelection','openDlc','showDlcPage'))
assert method('openDlc'), 'navigation method missing'
java = r'''
import java.util.function.*;
public final class NavigationHost {
    static final class Item { int id; Item(int i){id=i;} int getItemId(){return id;} }
    // Actual Material 1.12 setSelectedItemId invokes performItemAction before
    // MenuItem.setChecked(true), so getSelectedItemId still reports the old tab.
    static final class Dock {
        int selected=1, active=0, maxDepth=0, calls=0;
        Predicate<Item> listener; Consumer<Item> reselected;
        void setOnItemSelectedListener(Predicate<Item> f){listener=f;}
        void setOnItemReselectedListener(Consumer<Item> f){reselected=f;}
        int getSelectedItemId(){return selected;}
        void setSelectedItemId(int id){
            active++; maxDepth=Math.max(maxDepth,active); calls++;
            if(active>16) throw new AssertionError("Recursive pre-commit navigation callback");
            try {
                if (id==selected) { if(reselected!=null) reselected.accept(new Item(id)); }
                else if (listener==null||listener.test(new Item(id))) selected=id;
            } finally { active--; }
        }
    }
    static final class Scroll { void scrollTo(int x,int y){} void smoothScrollTo(int x,int y){} }
    static final class Prefs { String getString(String key,String fallback){return key;} }
    static final class Center {
        int renders=0;
        String profile=null,app=null,fp=null;
        org.json.JSONArray deps=null;
        void show(String profile,String target,String fingerprint,org.json.JSONArray requirements){
            renders++;this.profile=profile;app=target;fp=fingerprint;deps=requirements;
        }
    }
    final Dock dock=new Dock(); final Scroll scroll=new Scroll(), contentScroll=scroll;
    final Prefs preferences=new Prefs(); Center dlcCenter=new Center();
    static final class Lib {String bundle(String p){int split=p.indexOf("#");return split<0?p:p.substring(0,split);}} final Lib library=new Lib();
    boolean selectingDlc=false;int page=1;
    String fingerprintKey(String app){return "fingerprint:"+app;}
    void showPage(int id){page=id;}
    NavigationHost(){
''' + wiring + r'''
    }
''' + methods + r'''
    static void check(boolean value,String failure){if(!value)throw new AssertionError(failure);}
    static void expect(NavigationHost h,int count,String app){
        check(h.dock.getSelectedItemId()==5&&h.page==5,"DLC tab and page must match");
        check(h.dlcCenter.renders==count,"DLC should render once per navigation");
        check(app.equals(h.dlcCenter.app),"DLC route lost target app");
        check(h.dock.maxDepth==1,"nested dock callback");
    }
    public static void main(String[] args)throws Exception{
        NavigationHost h=new NavigationHost();
        h.dock.setSelectedItemId(5);expect(h,1,"");
        h.dock.setSelectedItemId(5);expect(h,2,"");
        for(int i=1;i<=4;i++){
            h.dock.setSelectedItemId(i);check(h.page==i,"other tab not shown");
            h.dock.setSelectedItemId(5);expect(h,2+i,"");
        }
        h.dock.setSelectedItemId(4);h.openDlc("",new org.json.JSONArray());expect(h,7,"");
        h.dock.setSelectedItemId(1);
        org.json.JSONArray deps=new org.json.JSONArray().put("memo");
        h.openDlc("com.quantstrato.textprobe",deps);expect(h,8,"com.quantstrato.textprobe");
        check(h.dlcCenter.deps==deps,"lost exact dependency declaration");
        check(h.dlcCenter.fp.equals("fingerprint:com.quantstrato.textprobe"),"lost identity key");
        h.openDlc("com.quantstrato.medicalid",new org.json.JSONArray());expect(h,9,"com.quantstrato.medicalid");
        String profile="com.quantstrato.textprobe#0123456789abcdef";
        h.openDlc(profile,deps);expect(h,10,"com.quantstrato.textprobe");
        check(profile.equals(h.dlcCenter.profile)&&h.dlcCenter.fp.equals("fingerprint:"+profile),"same-bundle extension deep link scoping");
        h.dock.setSelectedItemId(5);expect(h,11,"");
        h.dlcCenter=null;h.dock.setSelectedItemId(1);h.dock.setSelectedItemId(5);
        check(h.page==5,"fallback page not accessible");
        System.out.println("PASS: first DLC tap, reselection, every tab, settings link, app-specific deep-link, dependency/identity retention, fallback; max callback depth 1");
    }
}
'''
with tempfile.TemporaryDirectory() as tmp:
    p=pathlib.Path(tmp)
    (p/'NavigationHost.java').write_text(java)
    (p/'org/json').mkdir(parents=True)
    (p/'org/json/JSONArray.java').write_text('package org.json; public class JSONArray {public JSONArray put(Object o){return this;}}')
    subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(p/'NavigationHost.java'),str(p/'org/json/JSONArray.java')],check=True)
    subprocess.run(['java','-cp',tmp,'NavigationHost'],check=True)
