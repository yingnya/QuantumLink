/* Lite Wearable API 6. Registration and API selection follow Quantum Reader's link page. */
var api = null, started = false, listener = null, phone = '', generation = 0;
var timer = null;

function bytes(s) {
  var n = 0;
  for (var i = 0; i < s.length; i++) {
    var c = s.charCodeAt(i);
    if (c < 128) n++;
    else if (c < 2048) n += 2;
    else if (c >= 0xD800 && c <= 0xDBFF && i + 1 < s.length &&
             s.charCodeAt(i + 1) >= 0xDC00 && s.charCodeAt(i + 1) <= 0xDFFF) { n += 4; i++; }
    else n += 3;
  }
  return n;
}

function report(current, error) {
  if (current === generation && listener && listener.onError) listener.onError(String(error));
}

function send(message, done) {
  done = done || function () {};
  try {
    if (!started) throw new Error('消息通道未就绪');
    var payload = JSON.stringify(message);
    if (bytes(payload) > 900) throw new Error('JSON 超过 900 UTF-8 字节');
    api.sendMsg({
      deviceId:'remote', bundleName:phone, abilityName:'', message:payload,
      success:function () { done(null); },
      fail:function (data, code) { done(String(code || data || '发送失败')); }
    });
  } catch (error) { done(String(error)); }
}

function subscribe(current, we, version) {
  if (current !== generation) return;
  api = version >= 401 && we ? we : (typeof FeatureAbility !== 'undefined' ? FeatureAbility : we);
  if (!api || !api.subscribeMsg || !api.sendMsg) {
    report(current, '消息接口不可用');
    return;
  }
  started = true;
  try {
    api.subscribeMsg({
      success:function (value) {
        if (!started || current !== generation || !value || value.isRegister || value.isFileType) return;
        try {
          var raw = typeof value === 'string' ? value : value.message;
          if (typeof raw !== 'string' || bytes(raw) > 1000) return;
          var message = JSON.parse(raw);
          if (!message || typeof message.t !== 'string') return;
          if (message.t === 'ping') { send({t:'pong', id:message.id}); return; }
          if (listener && listener.onMessage) listener.onMessage(message);
        } catch (error) { report(current, error); }
      },
      fail:function (data, code) {
        if (current !== generation) return;
        started = false;
        report(current, code || data || '订阅失败');
      }
    });
  } catch (error) {
    started = false;
    report(current, error);
  }
  if (started && listener && listener.onReady) listener.onReady();
}

function start(options, callbacks) {
  if (listener) throw new Error('消息通道已启动');
  listener = callbacks;
  phone = options.phone;
  var current = ++generation, we = null, version = 0;
  try {
    if (typeof requireModule === 'function') we = requireModule('@system.wearengine');
    if (we && we.getWearEngineVersion) {
      we.getWearEngineVersion({sdkVersion:'3', complete:function (value) {
        var parts = String(value || '').split('.');
        version = parseInt(parts[parts.length - 1], 10) || 0;
      }});
    }
  } catch (error) {}
  timer = setTimeout(function () {
    if (current !== generation) return;
    try {
      var fail = function (data, code) { report(current, code || data); };
      if (we && we.setPackageName) we.setPackageName({appName:phone, fail:fail});
      if (we && we.setFingerprint) we.setFingerprint({appName:phone, appCert:options.phoneFingerprint, fail:fail});
    } catch (error) { report(current, error); }
    timer = setTimeout(function () { subscribe(current, we, version); }, 100);
  }, 100);
}

function stop() {
  generation++;
  clearTimeout(timer);
  started = false;
  try { if (api && api.unsubscribeMsg) api.unsubscribeMsg(); } catch (error) {}
  api = null;
  listener = null;
}

export default {start:start, stop:stop, send:send};
