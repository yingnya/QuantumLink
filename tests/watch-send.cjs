const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const source = fs.readFileSync('watch/entry/src/main/js/default/common/Send.js', 'utf8');
const timers = new Map();
let timer = 0;
const moduleApi = vm.runInNewContext(source.replace('export default', 'result ='), {
  result:null,
  setTimeout(fn) { timers.set(++timer, fn); return timer; },
  clearTimeout(id) { timers.delete(id); }
});
const sent = [], status = [];
const sender = moduleApi.create((frame, done) => { sent.push(frame); done(null); }, s => status.push(s));
sender.start({t:'memo.share', id:123, data:{title:'测试', body:'内容😀'.repeat(30)}});
let i = 0;
while (i < sent.length) {
  const part = sent[i++];
  sender.receive({t:'ql_part_ack', id:part.id, i:part.i, ok:true});
}
assert(sent.length > 1);
assert.equal(status.at(-1), '手机已收到');
assert.equal(timers.size, 0);
console.log('PASS: watch sender waits for matched acknowledgements');
sender.start({t:'memo.share', id:124, data:{title:'重试', body:'测试'}});
const retryFrame = sent.at(-1);
const expire = () => {
  const [id, fn] = timers.entries().next().value;
  timers.delete(id);
  fn();
};
expire();
expire();
assert.equal(sent.at(-1).id, retryFrame.id);
expire();
assert.equal(status.at(-1), '手机回执超时');
assert.equal(timers.size, 0);
sender.start({t:'memo.share', id:125, data:{title:'拒绝', body:'测试'}});
sender.receive({t:'ql_part_ack', id:125, i:0, ok:false});
assert.equal(status.at(-1), '手机拒绝，请检查发送协议');
console.log('PASS: watch sender retries twice and reports timeout or rejection');
