const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '../watch/entry/src/main/js/default');
const read = file => fs.readFileSync(path.join(root, file), 'utf8').replace('export default', 'result =');
const identity = vm.runInNewContext(read('pages/index/identity.js'), {result:null});

function exercise(version) {
  const operations = [];
  const timers = new Map();
  let nextTimer = 0;
  function api(name) {
    return {
      subscribeMsg(callbacks) {
        this.callbacks = callbacks;
        operations.push(name + ':subscribe');
      },
      sendMsg(options) {
        assert.equal(options.bundleName, identity.phone);
        operations.push(name + ':' + JSON.parse(options.message).t);
        options.success();
      },
      unsubscribeMsg() { operations.push(name + ':unsubscribe'); }
    };
  }
  const fa = api('FA');
  const we = Object.assign(api('WE'), {
    getWearEngineVersion(options) { options.complete('3.0.' + version); },
    setPackageName(options) {
      assert.equal(options.appName, identity.phone);
      operations.push('package');
    },
    setFingerprint(options) {
      assert.equal(options.appCert, identity.phoneFingerprint);
      operations.push('fingerprint');
    }
  });
  const link = vm.runInNewContext(read('common/QuantumLink.js'), {
    result:null,
    FeatureAbility:fa,
    requireModule:() => we,
    setTimeout(fn, delay) {
      assert.equal(delay, 100);
      timers.set(++nextTimer, fn);
      return nextTimer;
    },
    clearTimeout(id) { timers.delete(id); }
  });
  const received = [];
  const callbacks = {
    onReady:() => operations.push('ready'),
    onMessage:frame => received.push(frame.t),
    onError:error => assert.fail(error)
  };
  function runTimer() {
    const [id, fn] = timers.entries().next().value;
    timers.delete(id);
    fn();
  }
  link.start(identity, callbacks);
  runTimer();
  runTimer();
  const chosen = version >= 401 ? we : fa;
  chosen.callbacks.success({message:'{"t":"ping","id":1001}'});
  chosen.callbacks.success({isRegister:true});
  chosen.callbacks.success({message:'{"t":"ql_hello","id":1002,"v":1}'});
  link.stop();
  chosen.callbacks.success({message:'{"t":"ql_hello","id":1003,"v":1}'});
  const prefix = version >= 401 ? 'WE:' : 'FA:';
  assert.deepEqual(operations, ['package', 'fingerprint', prefix + 'subscribe', 'ready',
    prefix + 'pong', prefix + 'unsubscribe']);
  assert.deepEqual(received, ['ql_hello']);
  link.start(identity, callbacks);
  link.stop();
  assert.equal(timers.size, 0);
}

exercise(400);
exercise(401);
console.log('PASS: Reader API selection, ping replies and watch subscription lifecycle');
