import Store from './RecordStore.js';

var protocol='memo.records.v1';
function hex(n) { return ('00000000'+(n>>>0).toString(16)).slice(-8); }
function revision(row,text) {
  return hex(Store.hash(text))+hex(text.length)+hex(row.phone)+hex(row.watch);
}
function validId(value) {
  if(typeof value!=='string'||value.length!==32)return false;
  for(var i=0;i<32;i++)if('0123456789abcdef'.indexOf(value.charAt(i))<0)return false;
  return true;
}
function bytes(text) { return Store.byteLength(text); }
function integer(n) { return typeof n==='number' && n>=0 && n<=2147483647 && n===Math.floor(n); }
function valid(row) {
  try {
    return validId(row.id) && integer(row.phone) && integer(row.watch) && typeof row.deleted==='boolean'
      && row.data && bytes(JSON.stringify(row))<=3200
      && (row.deleted ? Object.keys(row.data).length===0 : Object.keys(row.data).length===2 &&
        typeof row.data.title==='string' && bytes(row.data.title)<=180 &&
        typeof row.data.body==='string' && bytes(row.data.body)<=1600);
  } catch (e) { return false; }
}
var alphabet='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
function binary(text) {
  var encoded=encodeURIComponent(text),out='';
  for(var i=0;i<encoded.length;i++){
    var c=encoded.charAt(i);
    if(c==='%'){out+=String.fromCharCode(parseInt(encoded.slice(i+1,i+3),16));i+=2;}
    else out+=c;
  }
  return out;
}
function base64(text) {
  var b=binary(text),out='';
  for(var i=0;i<b.length;i+=3){
    var a=b.charCodeAt(i),c=b.charCodeAt(i+1)||0,d=b.charCodeAt(i+2)||0;
    out+=alphabet.charAt(a>>2)+alphabet.charAt(((a&3)<<4)|(c>>4))
      +(i+1<b.length?alphabet.charAt(((c&15)<<2)|(d>>6)):'=')
      +(i+2<b.length?alphabet.charAt(d&63):'=');
  }
  return out;
}
function decode(text) {
  if(typeof text!=='string'||text.length>480||text.length%4!==0) return null;
  var out='',h=0,bits=0;
  for(var i=0;i<text.length;i++){
    if(text.charAt(i)==='=')break;
    var n=alphabet.indexOf(text.charAt(i));if(n<0)return null;
    h=(h<<6)|n;bits+=6;
    if(bits>=8){bits-=8;out+='%'+hex((h>>bits)&255).slice(-2);}
  }
  try{return decodeURIComponent(out);}catch(e){return null;}
}
function split(text) {
  var parts=[],start=0,size=0;
  for(var i=0;i<text.length;){
    var unit=text.charCodeAt(i),next=i+(unit>=55296&&unit<=56319?2:1),count=bytes(text.slice(i,next));
    if(size+count>360){parts.push(text.slice(start,i));start=i;size=0;}
    size+=count;i=next;
  }
  parts.push(text.slice(start));return parts;
}
function create(store,send,status) {
  var ids=null, pending=false, active=null, incoming=null, transfer=null, timer, stopped=false;
  function emit(frame) { if(!stopped)send(frame); }
  function readSlot(id,done) {
    store.read(id,function (text,absent) {
      try { if(text) { var slot=JSON.parse(text);if(valid(slot.row)) { done(slot, false);return; } } }
      catch(e){}
      done(null,absent);
    });
  }
  function load(done) {
    store.read('index',function (text,absent) {
      try { if(text) ids=JSON.parse(text); else if(absent) ids=[]; }catch(e){}
      if(!Array.isArray(ids)||ids.length>96||ids.some(function(id){return !validId(id);}))ids=null;
      done(ids!==null);
    });
  }
  function commit(row, remoteRevision, done) {
    if(!ids||!valid(row)||(ids.indexOf(row.id)<0&&ids.length>=96)){done(false);return;}
    store.write(row.id,JSON.stringify({row:row,r:remoteRevision}),function(ok){
      if(!ok){done(false);return;}
      if(ids.indexOf(row.id)>=0){done(true);return;}
      var next=ids.concat(row.id);
      store.write('index',JSON.stringify(next),function(saved){if(saved)ids=next;done(saved);});
    });
  }
  function edit(row, title, body, removed, done) {
    if(pending||transfer){done(false);return;}
    var updated={id:row?row.id:hex(Date.now())+hex(Math.random()*4294967296)+hex(Math.random()*4294967296)+hex(Math.random()*4294967296),
      phone:row?row.phone:0,watch:row?row.watch+1:1,deleted:removed,data:removed?{}:{title:title,body:body}};
    pending=true;commit(updated,'',function(ok){pending=false;done(ok);});
  }
  function same(a,b) {
    return a.phone===b.phone&&a.watch===b.watch&&a.deleted===b.deleted&&
      (a.deleted||(a.data.title===b.data.title&&a.data.body===b.data.body));
  }
  function ack(m,ok,extra) {
    var reply={t:'qld_batch_ack',p:protocol,id:m.id,a:m.a,r:m.r,i:m.i,ok:ok};
    if(extra){reply.next=extra.next;reply.done=extra.done;}
    emit(reply);
  }
  function stage(cur,i){return 'part_'+cur.a+'_'+cur.r+'_'+i;}
  function begin(m) {
    if(m.i!==-1||!integer(m.n)||m.n<1||m.n>10){ack(m,false);return;}
    if(incoming&&incoming.id===m.id&&incoming.a===m.a&&incoming.r===m.r&&incoming.n===m.n&&incoming.h===m.h) {
      ack(m,true,{next:incoming.parts.length,done:incoming.done});return;
    }
    pending=true;
    var cur={id:m.id,a:m.a,r:m.r,n:m.n,h:m.h,parts:[],done:false};incoming=cur;
    function next() {
      if(stopped)return;
      if(cur.parts.length===cur.n){pending=false;ack(m,true,{next:cur.n,done:false});return;}
      store.read(stage(cur,cur.parts.length),function(s,missing){
        if(s){cur.parts.push(s);next();}
        else {pending=false;ack(m,missing,{next:cur.parts.length,done:false});}
      });
    }
    readSlot(m.a,function(saved){
      if(saved&&saved.r===m.r&&ids.indexOf(m.a)>=0){
        cur.done=true;pending=false;ack(m,true,{next:m.n,done:true});
      }else next();
    });
  }
  function writePart(m,cur) {
    if(!integer(m.i)||m.i>=cur.n||m.i>cur.parts.length){ack(m,false);return;}
    var text=decode(m.s);
    if(!text||bytes(text)>360||Store.hash(text)!==m.h){ack(m,false);return;}
    if(m.i<cur.parts.length){ack(m,cur.parts[m.i]===text);return;}
    pending=true;
    store.write(stage(cur,m.i),text,function(ok){
      if(ok)cur.parts.push(text);
      pending=false;ack(m,ok);
    });
  }
  function accept(m,cur) {
    if(m.i!==-2)return;
    if(cur.done){ack(m,true);return;}
    var text=cur.parts.join(''),row;
    try {if(cur.parts.length!==cur.n||Store.hash(text)!==cur.h)throw Error();row=JSON.parse(text);}
    catch(e){ack(m,false);return;}
    if(!valid(row)||row.id!==cur.a){ack(m,false);return;}
    pending=true;
    readSlot(row.id,function(previous,missing){
      var old=previous&&previous.row;
      if ((!old&&!missing)||(old&&!same(old,row)&&(old.phone>row.phone||old.watch>row.watch
          ||(old.phone===row.phone&&old.watch===row.watch)))) {
        pending=false;status('版本冲突，保留手表内容');ack(m,false);return;
      }
      if(old&&same(old,row)&&ids.indexOf(row.id)>=0){pending=false;cur.done=true;ack(m,true);return;}
      commit(row,cur.r,function(ok){
        pending=false;cur.done=ok;status(ok?'备忘录已提交':'保存失败');ack(m,ok);
      });
    });
  }
  function sendFrame(frame) {
    transfer.frame=frame;transfer.tries=0;retry();
  }
  function retry() {
    if(!transfer||stopped)return;
    if(++transfer.tries>3){finish(false);return;}
    clearTimeout(timer);
    timer=setTimeout(retry,5000);
    emit(transfer.frame);
  }
  function finish(ok) {
    if(!transfer)return;
    var ended=transfer;
    transfer=null;clearTimeout(timer);
    emit({t:'qld_batch_pull_done',id:ended.id,p:protocol,ok:ok,count:ended.index});
    status(ok?'读取完成':'读取中断');
  }
  function sendNext() {
    var task=transfer;
    if(!task||stopped)return;
    if(task.index===task.ids.length){finish(true);return;}
    readSlot(task.ids[task.index],function(slot){
      if(transfer!==task||stopped)return;
      if(!slot){finish(false);return;}
      var row=slot.row,text=JSON.stringify(row);
      task.parts=split(text);task.a=row.id;task.r=revision(row,text);
      sendFrame({t:'qld_batch_begin',p:protocol,id:task.id,a:task.a,r:task.r,i:-1,n:task.parts.length,h:Store.hash(text)});
    });
  }
  function receiveAck(m) {
    var task=transfer,frame=task&&task.frame;
    if(!frame||m.id!==task.id||m.a!==task.a||m.r!==task.r||m.i!==frame.i||typeof m.ok!=='boolean')return;
    clearTimeout(timer);task.frame=null;
    if(!m.ok){finish(false);return;}
    if(frame.i===-2||(frame.i===-1&&m.done)){task.index++;sendNext();return;}
    var next=frame.i===-1?m.next:frame.i+1;
    if(!integer(next)||next>task.parts.length){finish(false);return;}
    var head={t:next===task.parts.length?'qld_batch_end':'qld_batch_part',p:protocol,id:task.id,
      a:task.a,r:task.r,i:next===task.parts.length?-2:next};
    if(head.i>=0){head.s=base64(task.parts[next]);head.h=Store.hash(task.parts[next]);}
    sendFrame(head);
  }
  function receive(m) {
    if(stopped||!m||m.p!==protocol||typeof m.id!=='number'||m.id<1||Math.floor(m.id)!==m.id||!ids)return;
    if(m.t==='qld_batch_ack'){receiveAck(m);return;}
    if(m.t==='qld_batch_cancel'){
      if(transfer&&transfer.id===m.id){transfer=null;clearTimeout(timer);}
      return;
    }
    if(pending||transfer)return;
    if(m.t==='qld_batch_pull'){
      transfer={id:m.id,index:0,ids:ids.slice()};status('正在向手机发送');sendNext();return;
    }
    if(!validId(m.a)||!validId(m.r))return;
    if(m.t==='qld_batch_begin'){begin(m);return;}
    var cur=incoming;
    if(!cur||cur.id!==m.id||cur.a!==m.a||cur.r!==m.r)return;
    if(m.t==='qld_batch_part')writePart(m,cur);
    else if(m.t==='qld_batch_end')accept(m,cur);
  }
  return {load:load,ids:function(){return ids?ids.slice():[];},read:readSlot,edit:edit,
    receive:receive,close:function(){stopped=true;clearTimeout(timer);}};
}
export default {create:create};
