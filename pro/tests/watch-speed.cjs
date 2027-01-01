const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const api = vm.runInNewContext(fs.readFileSync('watch/entry/src/main/js/default/common/Speed.js', 'utf8')
  .replace('export default', 'result ='), {result:null});
assert.equal(api.reply({t:'qls_data',id:1,i:0,s:'Q'.repeat(256)}).ok, true);
assert.equal(api.reply({t:'qls_data',id:1,i:0,s:'Q'.repeat(255)}).ok, false);
assert.equal(api.reply({t:'qls_data',id:1,i:20,s:'Q'.repeat(256)}), null);
console.log('PASS: speed packets validate bounded payload and sequence');
