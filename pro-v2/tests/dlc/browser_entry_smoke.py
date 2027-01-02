#!/usr/bin/env python3
"""Runs the actual openGithubLink method with host Android-intent stubs. Not a real device test."""
import pathlib,re,subprocess,tempfile,sys
r=pathlib.Path(__file__).resolve().parents[2]; a=r/'android/app/src/main/java/com/quantstrato/quantumlink';s=(a/'MainActivity.java').read_text()
assert s.count('openGithubLink(GithubUpdate.REPO)')==2
assert 'setPositiveButton("浏览器下载",(d,w)->openGithubLink(result.apkUrl))' in s
assert 'browser.resolveActivity(' not in s
m=re.search(r'    private void openGithubLink\([^\n]+\) \{',s);assert m
start=m.start();i=m.end();depth=1
while depth:
 if s[i]=='{':depth+=1
 elif s[i]=='}':depth-=1
 i+=1
method=s[start:i]
assert 'ClipboardManager clipboard=' in s and 'setPrimaryClip(ClipData.newPlainText("GitHub 链接",address))' in s and '无法打开浏览器' in s
java='package com.quantstrato.quantumlink;\npublic final class BrowserEntryHost {\n static final class Uri {final String value;Uri(String v){value=v;}static Uri parse(String s){return new Uri(s);}}\n static final class Intent {static final String ACTION_VIEW="view",CATEGORY_BROWSABLE="browsable";final String action;final Uri uri;String category;Intent(String a,Uri u){action=a;uri=u;}void addCategory(String c){category=c;}}\n static final class ActivityNotFoundException extends RuntimeException {}\n static final class MaterialAlertDialogBuilder {BrowserEntryHost host;MaterialAlertDialogBuilder(BrowserEntryHost h){host=h;}MaterialAlertDialogBuilder setTitle(String t){return this;}MaterialAlertDialogBuilder setMessage(String m){return this;}MaterialAlertDialogBuilder setPositiveButton(String t,Object x){return this;}void show(){host.invalid++;}}\n int launches,empty,invalid,mode;Intent attempted;\n void startActivity(Intent i){launches++;attempted=i;if(mode==1)throw new ActivityNotFoundException();if(mode==2)throw new SecurityException();}\n void showBrowserFallback(String address){if(!BrowserLinks.allowed(address))throw new AssertionError();empty++;}\n' +method+'\n public static void main(String[] args){\n  BrowserEntryHost h=new BrowserEntryHost();String repo=GithubUpdate.REPO;\n  h.openGithubLink(repo);if(h.launches!=1||h.empty!=0||h.invalid!=0||!"view".equals(h.attempted.action)||!"browsable".equals(h.attempted.category))throw new AssertionError("direct web launch");\n  h.mode=1;h.openGithubLink(repo+"/releases/download/v2.0.2/QuantumLink-Pro-Android-v2.0.2.apk");if(h.launches!=2||h.empty!=1)throw new AssertionError("no browser fallback");\n  h.mode=2;h.openGithubLink(repo);if(h.launches!=3||h.empty!=2)throw new AssertionError("restricted fallback");\n  h.openGithubLink("https://github.com.evil/yingnya/QuantumLink");if(h.launches!=3||h.invalid!=1)throw new AssertionError("unsafe URL");\n  System.out.println("PASS: actual shared browser entry launches ACTION_VIEW/BROWSABLE directly, no handler/restricted fallback, rejects invalid URL");\n }\n}\n'
with tempfile.TemporaryDirectory() as tmp:
 p=pathlib.Path(tmp)/'BrowserEntryHost.java';p.write_text(java);subprocess.run(['javac','-encoding','UTF-8','-cp',sys.argv[1],'-d',tmp,str(p),str(a/'BrowserLinks.java'),str(a/'GithubUpdate.java')],check=True);subprocess.run(['java','-cp',tmp+':'+sys.argv[1],'com.quantstrato.quantumlink.BrowserEntryHost'],check=True)
print("PASS: all three repository/download click listeners use the same launch helper; fallback has explicit copy button")
