import file from '@system.file';
import brightness from '@system.brightness';
import Link from '../../common/QuantumLink.js';
import Session from '../../common/SessionCheck.js';
import Speed from '../../common/Speed.js';
import FileReceive from '../../common/FileReceive.js';
import Store from '../../common/RecordStore.js';
import Records from '../../common/Records.js';
import Qr from '../../common/MemoQr.js';
import Identity from './identity.js';

var records, files, ready=false, live=false, hello=0, position=0, row=null;
var frames=0, lines=[], reading=0, editing='', editBody='', editTitle='', wheel=0, readingList=0;
var alphabet='abcdefghijklmnopqrstuvwxyz0123456789 .,!?' ;

function keep(on) {
  try { brightness.setKeepScreenOn({keepScreenOn:on,fail:function(){}}); } catch(e) {}
}
function screen(vm, name) {
  vm.listPage=name==='list';vm.readPage=name==='read';vm.editPage=name==='edit';vm.syncPage=name==='sync';
  keep(vm.syncPage);
}
function list(vm) {
  var ids=records.ids(),token=++readingList;
  row=null;vm.item='暂无备忘录';vm.hasItem=false;
  if(!ids.length)return;
  position=position%ids.length;
  function next(attempt) {
    if(attempt>=ids.length||!live||token!==readingList)return;
    records.read(ids[position],function(slot){
      if(!live||token!==readingList||!vm.listPage)return;
      if(!slot||slot.row.deleted){position=(position+1)%ids.length;next(attempt+1);return;}
      row=slot.row;vm.item=row.data.title||'未命名备忘录';vm.hasItem=true;
    });
  }
  next(0);
}
function read(vm) {
  var offset=reading*4;
  vm.row1=lines[offset]||'';vm.row2=lines[offset+1]||'';vm.row3=lines[offset+2]||'';vm.row4=lines[offset+3]||'';
  vm.pageNum=(reading+1)+'/'+Math.max(1,Math.ceil(lines.length/4));
}
function wrap(text) {
  var out=[],line='';
  for(var i=0;i<text.length;i++){
    var char=text.charAt(i),n=text.charCodeAt(i);
    if(n>=55296&&n<=56319&&i+1<text.length)char+=text.charAt(++i);
    if(char==='\n'||line.length>=12){out.push(line);line='';}
    if(char!=='\n')line+=char;
  }
  out.push(line);return out;
}
function updateEditor(vm){
  vm.field=editing==='title'?'标题':'正文';
  vm.editValue=(editing==='title'?editTitle:editBody).slice(-28);
  vm.character=alphabet.charAt(wheel)===' '?'空格':alphabet.charAt(wheel);
}
export default {
  data:{listPage:true,readPage:false,editPage:false,syncPage:false,hasItem:false,item:'正在读取',
    status:'等待连接',qr:'',qrNum:'',row1:'',row2:'',row3:'',row4:'',pageNum:'',
    field:'',editValue:'',character:'',confirmDelete:false,showDelete:true},
  onInit:function(){
    var vm=this;live=true;ready=false;hello=0;position=0;
    records=Records.create(Store.create(file),Link.send,function(status){if(live)vm.status=status;});
    files=FileReceive.create(file,Link.send,function(item){if(live)vm.status='已保存 '+item.name;},function(message){if(live)vm.status=message;});
    records.load(function(ok){if(!live)return;ready=ok;if(ok)list(vm);else vm.item='本地存储读取失败';});
    Link.start(Identity,{onMessage:function(m){
      if(!live||!vm.syncPage)return;
      var helloAck=Session.reply(m,[{schema:{app:'com.quantstrato.memodlc'}}]);
      if(helloAck){hello=m.id;Link.send(helloAck);return;}
      if(!hello)return;
      var speed=Speed.reply(m);if(speed){Link.send(speed);return;}
      if(m.t.indexOf('qlf_')===0&&hello)files.receive(m);
      else if(m.t.indexOf('qld_batch_')===0&&hello&&ready)records.receive(m);
    },onError:function(){if(live)vm.status='连接异常';}});
  },
  showList:function(){this.confirmDelete=false;this.showDelete=true;screen(this,'list');list(this);},
  showSync:function(){screen(this,'sync');hello=0;frames=0;this.qr=Qr[0];this.qrNum='1/'+Qr.length;},
  nextQr:function(){frames=(frames+1)%Qr.length;this.qr=Qr[frames];this.qrNum=(frames+1)+'/'+Qr.length;},
  nextItem:function(){position++;list(this);},
  openNote:function(){if(!row)return;screen(this,'read');lines=wrap(row.data.title+'\n'+row.data.body);reading=0;read(this);},
  nextPage:function(){reading=(reading+1)%Math.max(1,Math.ceil(lines.length/4));read(this);},
  startEdit:function(){if(!ready)return;editing='title';editTitle=row?row.data.title:'';editBody=row?row.data.body:'';
    wheel=0;screen(this,'edit');updateEditor(this);},
  newNote:function(){row=null;this.startEdit();},
  switchField:function(){editing=editing==='title'?'body':'title';updateEditor(this);},
  prevChar:function(){wheel=(wheel+alphabet.length-1)%alphabet.length;updateEditor(this);},
  nextChar:function(){wheel=(wheel+1)%alphabet.length;updateEditor(this);},
  addChar:function(){if(editing==='title')editTitle+=alphabet.charAt(wheel);else editBody+=alphabet.charAt(wheel);updateEditor(this);},
  erase:function(){
    var s=editing==='title'?editTitle:editBody;var n=s.charCodeAt(s.length-1);
    s=s.slice(0,n>=56320&&n<=57343?-2:-1);
    if(editing==='title')editTitle=s;else editBody=s;updateEditor(this);
  },
  save:function(){var vm=this;records.edit(row,editTitle,editBody,false,function(ok){if(!live)return;
    if(ok)vm.showList();else vm.editValue='保存失败或内容超限';});},
  askDelete:function(){this.confirmDelete=true;this.showDelete=false;},
  eraseNote:function(){var vm=this;if(!row)return;records.edit(row,'','',true,function(ok){
    if(!live)return;if(ok)vm.showList();else vm.row1='删除失败';});},
  onShow:function(){if(this.syncPage)keep(true);},
  onHide:function(){keep(false);},
  onDestroy:function(){live=false;keep(false);if(records)records.close();if(files)files.stop();Link.stop();}
};
