const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
let timerId = 0;
const timers = new Map();
const api = vm.runInNewContext(fs.readFileSync('watch/entry/src/main/js/default/common/FileReceive.js', 'utf8')
  .replace('export default', 'result ='), {
    result:null, Uint8Array,
    setTimeout(fn, delay) {
      const id = ++timerId;
      if (delay === 20) { fn(); return id; }
      timers.set(id, fn);
      return id;
    },
    clearTimeout(id) { timers.delete(id); }
  });
const buffers = new Map(), texts = new Map(), replies = [], completed = [];
let writes = 0;
const file = {
  writeArrayBuffer(options) {
    writes++;
    const previous = options.append ? buffers.get(options.uri) : Buffer.alloc(0);
    buffers.set(options.uri, Buffer.concat([previous, Buffer.from(options.buffer)]));
    options.success();
  },
  readArrayBuffer(options) {
    const value = buffers.get(options.uri).subarray(options.position, options.position + options.length);
    options.success({buffer:new Uint8Array(value)});
  },
  writeText(options) { texts.set(options.uri, options.text); options.success(); },
  readText(options) { options.success({text:texts.get(options.uri)}); }
};
const receiver = api.create(file, frame => replies.push(frame), item => completed.push(item), () => {});
const id = 123;
assert(receiver.receive({t:'qlf_start',id,name:'test.bin'}));
assert.equal(replies.at(-1).ok, true);
const input = Buffer.alloc(401 * 1024 + 7);
for (let i = 0; i < input.length; i++) input[i] = i % 256;
let hash = 0, count = 0;
for (let offset = 0; offset < input.length; offset += 192) {
  const part = input.subarray(offset, offset + 192);
  for (const b of part) hash = (hash * 31 + b) >>> 0;
  const frame = {t:'qlf_data',id,i:count++,s:part.toString('base64')};
  receiver.receive(frame);
  assert.equal(replies.at(-1).ok, true);
  if (offset === 0) {
    receiver.receive(frame);
    assert.equal(replies.at(-1).ok, true);
    assert.equal(writes, 1);
  }
}
receiver.receive({t:'qlf_end',id,bytes:input.length,hash});
assert.equal(replies.at(-1).t, 'qlf_done');
assert.equal(replies.at(-1).ok, true);
assert.equal(completed.length, 1);
assert.deepEqual(buffers.get(completed[0].uri), input);
receiver.receive({t:'qlf_end',id,bytes:input.length,hash:0});
assert.equal(replies.at(-1).ok, false);
receiver.stop();
assert.equal(timers.size, 0);

const failures = [], bad = api.create({
  writeArrayBuffer(o) { o.fail(); }
}, frame => failures.push(frame), () => { throw Error('must not commit'); }, () => {});
bad.receive({t:'qlf_start',id:456,name:'bad.bin'});
bad.receive({t:'qlf_data',id:456,i:0,s:'QQ=='});
assert.equal(failures.at(-1).ok, false);
bad.stop();
console.log('PASS: 401 KiB file, read-back, duplicate packet, end verification, write failure');

const pendingCallbacks = [], stagedReplies = [], stagedFiles = new Map();
let lateComplete = 0, stageWrites = 0;
const asyncFile = {
  writeArrayBuffer(o) {
    stageWrites++;
    stagedFiles.set(o.uri, Buffer.from(o.buffer));
    pendingCallbacks.push(o.success);
  },
  readArrayBuffer(o) {
    pendingCallbacks.push(() => o.success({buffer:new Uint8Array(stagedFiles.get(o.uri))}));
  },
  writeText(o) { stagedFiles.set(o.uri, o.text); pendingCallbacks.push(o.success); },
  readText(o) { pendingCallbacks.push(() => o.success({text:stagedFiles.get(o.uri)})); }
};
const asyncReceiver = api.create(asyncFile, frame => stagedReplies.push(frame), () => lateComplete++, () => {});
asyncReceiver.receive({t:'qlf_start',id:789,name:'async'});
const staged = {t:'qlf_data',id:789,i:0,s:'QQ=='};
asyncReceiver.receive(staged);
asyncReceiver.receive(staged);
assert.equal(stageWrites, 1);
assert.equal(stagedReplies.length, 1);
pendingCallbacks.shift()();
pendingCallbacks.shift()();
assert.equal(stagedReplies.at(-1).ok, true);
asyncReceiver.receive({t:'qlf_end',id:789,bytes:1,hash:65});
pendingCallbacks.shift()();
pendingCallbacks.shift()();
assert.equal(stagedReplies.at(-1).ok, true);
assert.equal(lateComplete, 1);
asyncReceiver.stop();

const delayedCallbacks = [], delayedReplies = [];
const delayed = api.create({
  writeArrayBuffer(o) { delayedCallbacks.push(o.success); }
}, frame => delayedReplies.push(frame), () => { throw Error('late commit'); }, () => {});
delayed.receive({t:'qlf_start',id:790,name:'late'});
delayed.receive({t:'qlf_data',id:790,i:0,s:'QQ=='});
const expiry = [...timers.values()][0];
timers.clear();
expiry();
delayedCallbacks[0]();
assert.equal(delayedReplies.length, 1);
delayed.stop();

const emptyReplies = [], emptyFiles = new Map();
const empty = api.create({
  writeText(o) { emptyFiles.set(o.uri,o.text); o.success(); },
  readText(o) { o.success({text:emptyFiles.get(o.uri)}); }
}, frame => emptyReplies.push(frame), () => {}, () => {});
empty.receive({t:'qlf_start',id:791,name:'empty'});
empty.receive({t:'qlf_end',id:791,bytes:0,hash:0});
assert.equal(emptyReplies.at(-1).ok, true);
empty.stop();
console.log('PASS: pending duplicate, timeout and late callback, empty file');
