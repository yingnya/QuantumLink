const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const path = 'watch/entry/src/main/js/default/common/';
const load = name => vm.runInNewContext(fs.readFileSync(path + name, 'utf8')
  .replace('export default', 'result ='), {result:null});
const shown = [];
const receive = load('Receive.js').create(load('Protocols.js'), m => shown.push(m), () => 1000);
function frame(id, choice) {
  return {t:'ql_part',id,i:0,n:1,
    s:JSON.stringify({t:'choice.select',id,data:{title:'事项',state:choice}})};
}
assert.equal(receive(frame(101, '进行中')).ok, true);
assert.equal(receive(frame(102, '不存在')).ok, false);
assert.equal(shown.length, 1);
console.log('PASS: watch single-choice field accepts declared values and rejects others');
