// Copy-on-write slots. Each slot is read back before its generation becomes visible.
function hash(text, seed) {
  var value = seed || 0;
  for (var i=0; i<text.length; i++) value = (value*31 + text.charCodeAt(i)) >>> 0;
  return value;
}
function byteLength(text) {
  var n=0;
  for(var i=0;i<text.length;i++){
    var c=text.charCodeAt(i);
    if(c>=55296&&c<=56319&&i+1<text.length){n+=4;i++;}
    else n+=c<128?1:c<2048?2:3;
  }
  return n;
}
function create(file) {
  function run(method, name, text, done) {
    var settled = false;
    var timer = setTimeout(function () { finish(false, null, null); }, 3200);
    function finish(ok, data, code) {
      if (settled) return;
      settled = true; clearTimeout(timer);
      setTimeout(function () { done(ok, data, code); }, 20);
    }
    var args = {uri:'internal://app/qlmemo_'+name,
      success:function (r) { finish(true,r && r.text); },
      fail:function (d,c) { finish(false,null,c); }};
    if (method === 'writeText') { args.text=text; args.append=false; }
    try { file[method](args); } catch (e) { finish(false,null,null); }
  }
  function slot(name, suffix, done) {
    run('readText', name+suffix, null, function (ok,text,code) {
      var value=null;
      if (ok) try {
        var first=text.indexOf('\n'),second=text.indexOf('\n',first+1);
        var record={v:Number(text.slice(0,first)),h:Number(text.slice(first+1,second)),data:text.slice(second+1)};
        if(first>0&&second>first&&record.v>0&&Math.floor(record.v)===record.v&&hash(record.data)===record.h)value=record;
      } catch (ignored) {}
      done(value,code===301);
    });
  }
  function load(name, done) {
    slot(name,'a',function (a,missingA) {
      slot(name,'b',function (b,missingB) {
        if (a && (!b || a.v>=b.v)) done(a,'a',false);
        else if (b) done(b,'b',false);
        else done(null,'b',missingA&&missingB);
      });
    });
  }
  function read(name, done) {
    load(name, function (row,suffix,absent) { done(row && row.data,absent); });
  }
  function write(name, value, done) {
    load(name,function (row, suffix, absent) {
      if (!row && !absent) { done(false); return; }
      var next=suffix==='a'?'b':'a';
      var envelope=(row?row.v+1:1)+'\n'+hash(value)+'\n'+value;
      if (byteLength(envelope)>4000) { done(false); return; }
      run('writeText',name+next,envelope,function (ok) {
        if (!ok) { done(false); return; }
        run('readText',name+next,null,function (saved,text) { done(saved&&text===envelope); });
      });
    });
  }
  return {read:read,write:write};
}
export default {create:create,hash:hash,byteLength:byteLength};
