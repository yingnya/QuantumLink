#!/usr/bin/env python3
"""Source-driven JVM interaction smoke; not an Android device screenshot/test."""
import pathlib,re,subprocess,tempfile
base=pathlib.Path(__file__).resolve().parents[2]
src=base/'android/app/src/main/java/com/quantstrato/quantumlink'
s=(src/'MainActivity.java').read_text()
def method(name):
 m=re.search(r'    private void '+name+r'\([^\n]*\)\s*\{',s)
 assert m,name
 i=m.end(); depth=1
 while depth:
  if s[i]=='{':depth+=1
  elif s[i]=='}':depth-=1
  i+=1
 return s[m.start():i]
dashboard=method('buildTransferDashboard')
for label,call in {
 '发送表单':'this::sendMessage','读取手表':'this::fetchForm',
 '选择协议':'this::chooseForm','更新应用':'this::beginUpdate',
 '删除协议':'this::removeSelected','保存草稿':'this::saveDraft',
 '清除草稿':'this::clearDraft','预览消息':'this::previewMessage'
}.items():
 assert label in dashboard and call in dashboard,(label,call)
assert 'transferUi.pair(transferFooter,send,fetchButton)' in dashboard
assert 'root.addView(transferFooter' in s and s.index('root.addView(transferFooter')<s.index('root.addView(dock)')
assert 'pickFile.launch(new String[]{"*/*"})' in dashboard
assert 'fileTransfer.cancel()' in dashboard
assert 'showTransferText("传输详情",output.getText())' in dashboard
assert 'showTransferText("收到的数据",receivedView.getText())' in dashboard
assert all(x in dashboard for x in ('memoIdBox.addView(memoIdInput)','transferMore.setVisibility(View.GONE)','transferUi.pair(transferMore,choose,updateAppButton)','transferUi.pair(transferMore,saveDraftButton,clearDraftButton)','transferUi.pair(transferMore,preview,removeForm)'))
assert 'dataPage.addView(send)' not in s and 'dataPage.addView(fetchButton)' not in s
java=r'''
public final class TransferUiHost{
 static final class View{
  static final int VISIBLE=0,GONE=8;
  int visibility=VISIBLE;
  boolean selected; String text="";
  void setVisibility(int v){visibility=v;} int getVisibility(){return visibility;}
  void setText(String t){text=t;} void setPadding(int a,int b,int c,int d){}
 }
 static final class MemoQuery{static boolean supports(Boolean s){return Boolean.TRUE.equals(s);}}
 static final class Ui{void selectSegment(View b,boolean active){b.selected=active;}}
 final Ui transferUi=new Ui();
 Boolean schema=false;
 int transferMode;
 final View appsPage=new View(),devicePage=new View(),dataPage=new View(),settingsPage=new View(),dlcPage=new View(),addAppFab=new View(),
 transferFooter=new View(),contentColumn=new View(),transferMore=new View(),transferMoreButton=new View(),transferFormPane=new View(),
 transferFilePane=new View(),transferRecordPane=new View(),transferFormTab=new View(),transferFileTab=new View(),transferRecordTab=new View();
 int dp(int i){return i;} void refreshTransferHeader(){}
'''+method('toggleTransferMore')+method('showTransferMode')+method('showPage')+r'''
 static void check(boolean cond,String message){if(!cond)throw new AssertionError(message);}
 void expectMode(int expected){
  check(transferMode==expected,"mode");
  check((transferFormPane.visibility==0)==(expected==0),"form pane");
  check((transferFilePane.visibility==0)==(expected==1),"file pane");
  check((transferRecordPane.visibility==0)==(expected==2),"record pane");
  check(transferFormTab.selected==(expected==0)&&transferFileTab.selected==(expected==1)&&transferRecordTab.selected==(expected==2),"selected tab");
 }
 public static void main(String[] args){
  TransferUiHost h=new TransferUiHost();
  for(int i=0;i<3;i++){h.showTransferMode(i);h.expectMode(i);}
  h.showTransferMode(9);h.expectMode(2);
  h.schema=true;h.showTransferMode(1);h.expectMode(0);check(h.transferFileTab.visibility==View.GONE,"legacy memo file hidden");
  h.showTransferMode(2);h.expectMode(2);
  h.schema=false;h.showTransferMode(1);h.expectMode(1);check(h.transferFileTab.visibility==View.VISIBLE,"file available again");
  h.transferMore.setVisibility(View.GONE);h.toggleTransferMore();check(h.transferMore.visibility==0&&h.transferMoreButton.text.equals("收起"),"expand");
  h.toggleTransferMore();check(h.transferMore.visibility==8&&h.transferMoreButton.text.equals("更多"),"collapse");
  for(int tab=1;tab<=5;tab++){h.showPage(tab);check((h.transferFooter.visibility==0)==(tab==3),"sticky footer scoped to transfer");}
  System.out.println("PASS: real transfer panel methods in JVM simulation: three tabs, legacy memo fallback, collapse, 5 dock destinations");
 }
}
'''
with tempfile.TemporaryDirectory() as tmp:
 p=pathlib.Path(tmp)/'TransferUiHost.java';p.write_text(java)
 subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(p)],check=True)
 subprocess.run(['java','-cp',tmp,'TransferUiHost'],check=True)
d=(src/'DlcCenter.java').read_text()
assert 'if(layout==null)' in d and 'renderDefaultDashboard(pack' in d and 'for(DlcLayout.Section section:layout.sections)' in d
assert all(x in d for x in ('op.equals("create_record")','op.equals("pull_records")','op.equals("batch_sync")','renderActions(pack,extra,secondary)','extra.setVisibility(View.GONE)','detail(pack,row,conflict)','editor(pack, null, null)','document(pack, action.equals("export_records"))','showHistory(pack)','cancelSync'))
assert 'targetProfile,targetApp' in d
print("PASS: entry-point bindings, pinned actions, intact custom section order, memo/default controls and profile-aware sync")
