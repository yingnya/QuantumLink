const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.resolve(__dirname, '../watch/entry/src/main/js/default/common');
function load(filename) {
  return vm.runInNewContext(fs.readFileSync(path.join(root, filename), 'utf8')
    .replace('export default', 'result ='), {result: null});
}
const hello = JSON.parse(fs.readFileSync(0, 'utf8'));
console.log(JSON.stringify(load('SessionCheck.js').reply(hello, load('Protocols.js'))));
