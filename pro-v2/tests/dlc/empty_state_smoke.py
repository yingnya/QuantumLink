#!/usr/bin/env python3
"""Source-driven check of extension center entry/render/import wiring, not a physical Android UI test."""
from pathlib import Path
import re,subprocess,tempfile
r=Path(__file__).resolve().parents[2]
s=(r/'android/app/src/main/java/com/quantstrato/quantumlink/DlcCenter.java').read_text()
def extract(name):
 m=re.search(r'^    (?:private )?[^\n]+ '+name+r'\([^\n]*\) (?:throws [^\n]+ )?\{',s,re.M);assert m,name
 i=m.end();depth=1
 while depth:
  if s[i]=='{':depth+=1
  elif s[i]=='}':depth-=1
  i+=1
 return s[m.start():i]
show=extract('show');draw=extract('drawCards');empty=extract('showEmptyExtensions');prepare=extract('prepare');local=extract('importLocal');resolve=extract('resolveNext');choices=extract('choices')
assert 'browseCatalog = false' in show and 'refresh(' not in show and '请先导入' in show
assert 'testEntries' not in choices
assert 'packs.keySet()' in draw and 'if (browseCatalog) ids.addAll(available.keySet())' in draw and 'if (empty) showEmptyExtensions()' in draw
assert 'DlcPackage pack = packs.get(id)' in draw and 'manage(pack, entry)' in draw
assert '暂无扩展' in empty and '导入扩展' in empty and 'pickPackage.run()' in empty and '备忘录' not in empty
assert 'asset(entry.asset' not in prepare and 'entry.tag.isEmpty()' in prepare and 'prepare(found' not in resolve
assert 'DlcCatalog.matchLocal(bytes, testEntries)' in local and 'validateInstall(entry, bytes, false, true' in local
assert 'setPositiveButton("确认", (d, w) -> install.run())' in s
assert not list((r/'android/app/src/main/assets').rglob('*.qldlc'))
# Exercise actual choices() rather than a duplicated model: test catalog is deliberately populated but never appears.
java='import java.util.*;\npublic final class DlcChoicesHost {\n static class DlcPackage {static int compareVersions(String l,String r){return l.compareTo(r);}}\n static class DlcCatalog {static class Entry {String id,version; boolean valid; Entry(String i,String v,boolean b){id=i;version=v;valid=b;} boolean compatible(){return valid;}}}\n final List<DlcCatalog.Entry> official=new ArrayList<>(),testEntries=new ArrayList<>();\n' +choices+'\n public static void main(String[] a)throws Exception{\n  DlcChoicesHost h=new DlcChoicesHost();h.testEntries.add(new DlcCatalog.Entry("quantstrato.memo","1.0.0",true));\n  if(!h.choices().isEmpty())throw new AssertionError("test trust entry exposed as card");\n  h.official.add(new DlcCatalog.Entry("official.sample","1.0.0",true));\n  if(h.choices().size()!=1||h.choices().containsKey("quantstrato.memo"))throw new AssertionError("directory separation");\n  h.official.add(new DlcCatalog.Entry("official.sample","2.0.0",true));\n  if(!h.choices().get("official.sample").version.equals("2.0.0"))throw new AssertionError("official updates");\n  System.out.println("PASS: actual catalog choice method excludes local test proof, explicit official directory remains available");\n }\n}\n'
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp)/'DlcChoicesHost.java';p.write_text(java);subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(p)],check=True);subprocess.run(['java','-cp',tmp,'DlcChoicesHost'],check=True)
print("PASS: extension entry fresh empty state, real installed cards, manual picker/confirmation; no APK bundled QLDLC or auto download")
