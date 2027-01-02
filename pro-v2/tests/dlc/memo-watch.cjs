const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const os=require('node:os');
const path=require('node:path');
const root='memo-watch/entry/src/main/js/default/common/';
const directory=fs.mkdtempSync(path.join(os.tmpdir(),'ql-memo-'));
const events=[];
let seq=0;
const timers=new Map();
const sandbox={result:null,
  setTimeout(fn,delay){const id=++seq;if(delay===20)events.push(fn);else timers.set(id,fn);return id;},
  clearTimeout(id){timers.delete(id);}
};
const load=(file,extra)=>vm.runInNewContext(fs.readFileSync(root+file,'utf8')
  .replace(/^import Store .*;$/m,'').replace('export default','result ='),
  {...sandbox,...extra});
const Store=load('RecordStore.js');
const Records=load('Records.js',{Store});
const file={
 readText(o){
   try{o.success({text:fs.readFileSync(path.join(directory,o.uri.split('/').at(-1)),'utf8')});}
   catch(e){o.fail(null,e.code==='ENOENT'?301:-1);}
 },
 writeText(o){fs.writeFileSync(path.join(directory,o.uri.split('/').at(-1)),o.text);o.success();}
};
function drain(){for(let i=0;events.length;i++){if(i>500)throw Error('callback loop');events.shift()();}}
const protocol='memo.records.v1';
const id='1'.repeat(32), revision='2'.repeat(32), out=[];
const handler=()=>Records.create(Store.create(file),m=>out.push(m),()=>{});
const message=(t,i,extra={},request=55)=>({t,i,p:protocol,id:request,a:id,r:revision,...extra});
let target=handler();
try {
  target.load(ok=>assert(ok));drain();
  const row={id,phone:1,watch:0,deleted:false,data:{title:'备忘录📦',body:'旧内容'}};
  const data=JSON.stringify(row), split=data.indexOf('📦');
  const parts=[data.slice(0,split),data.slice(split)];
  target.receive(message('qld_batch_begin',-1,{n:parts.length,h:Store.hash(data)}));drain();
  assert.equal(out.at(-1).next,0);
  target.receive(message('qld_batch_part',0,{s:Buffer.from(parts[0]).toString('base64'),h:Store.hash(parts[0])}));drain();
  assert.equal(out.at(-1).ok,true);
  target.close();target=handler();target.load(ok=>assert(ok));drain();
  target.receive(message('qld_batch_begin',-1,{n:parts.length,h:Store.hash(data)},56));drain();
  assert.equal(out.at(-1).next,1);
  target.receive(message('qld_batch_part',1,{s:Buffer.from(parts[1]).toString('base64'),h:Store.hash(parts[1])},56));drain();
  target.receive(message('qld_batch_end',-2,{},56));drain();
  assert.equal(out.at(-1).ok,true);

  let saved;
  target.read(id,slot=>{saved=slot.row;});drain();
  assert.equal(saved.data.body,'旧内容');
  target.edit(saved,saved.data.title,'手表修改',false,ok=>assert(ok));drain();

  const conflicting=JSON.stringify({...row,phone:2,data:{title:'手机修改',body:'手机正文'}});
  target.receive({...message('qld_batch_begin',-1,{n:1,h:Store.hash(conflicting)},57),r:'3'.repeat(32)});drain();
  target.receive({...message('qld_batch_part',0,{s:Buffer.from(conflicting).toString('base64'),h:Store.hash(conflicting)},57),r:'3'.repeat(32)});drain();
  target.receive({...message('qld_batch_end',-2,{},57),r:'3'.repeat(32)});drain();
  assert.equal(out.at(-1).ok,false);
  target.read(id,slot=>assert.equal(slot.row.data.body,'手表修改'));drain();

  target.receive({t:'qld_batch_pull',p:protocol,id:100});drain();
  const begin=out.at(-1);
  assert.equal(begin.t,'qld_batch_begin');
  const ack=(frame,extra={})=>target.receive({...frame,...extra,t:'qld_batch_ack',ok:true});
  ack(begin,{next:0});
  const received=[];
  while(out.at(-1).t==='qld_batch_part'){
    const part=out.at(-1);received.push(Buffer.from(part.s,'base64').toString());ack(part);
  }
  assert.equal(JSON.parse(received.join('')).data.body,'手表修改');
  assert.equal(out.at(-1).t,'qld_batch_end');ack(out.at(-1));drain();
  assert.equal(out.at(-1).count,1);assert.equal(out.at(-1).ok,true);
  console.log('PASS: disk-backed watch adapter, fragment restart, durable write, conflict preservation and pull');
} finally {target.close();fs.rmSync(directory,{recursive:true,force:true});}
