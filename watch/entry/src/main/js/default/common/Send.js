/* Stop-and-wait sender for watch-to-phone form messages. */
function bytes(s) {
  var n = 0;
  for (var i = 0; i < s.length; i++) {
    var c = s.charCodeAt(i);
    if (c < 128) n++;
    else if (c < 2048) n += 2;
    else if (c >= 55296 && c <= 56319 && i + 1 < s.length &&
             s.charCodeAt(i + 1) >= 56320 && s.charCodeAt(i + 1) <= 57343) { n += 4; i++; }
    else n += 3;
  }
  return n;
}
function create(send, status) {
  var frames = null, index = 0, attempts = 0, timer = null, token = 0;
  function finish(text) {
    clearTimeout(timer);
    frames = null;
    token++;
    if (text) status(text);
  }
  function transmit() {
    if (!frames) return;
    attempts++;
    var generation = ++token;
    status('发送 ' + (index + 1) + '/' + frames.length);
    timer = setTimeout(function () {
      if (generation !== token || !frames) return;
      if (attempts < 3) transmit();
      else finish('手机回执超时');
    }, 3000);
    send(frames[index], function () {});
  }
  function start(message) {
    if (frames) throw new Error('请等待当前发送完成');
    var body = JSON.stringify(message);
    if (bytes(body) > 900) throw new Error('数据超过 900 字节');
    var chunks = [], part = '', size = 0;
    for (var i = 0; i < body.length; i++) {
      var c = body.charAt(i), unit = body.charCodeAt(i);
      if (unit >= 55296 && unit <= 56319 && i + 1 < body.length) c += body.charAt(++i);
      var width = bytes(c);
      if (size + width > 128) { chunks.push(part); part = ''; size = 0; }
      part += c; size += width;
    }
    if (part) chunks.push(part);
    if (chunks.length > 8) throw new Error('数据分片过多');
    frames = [];
    for (var j = 0; j < chunks.length; j++)
      frames.push({t:'ql_part', id:message.id, i:j, n:chunks.length, s:chunks[j]});
    index = 0; attempts = 0;
    transmit();
  }
  function receive(message) {
    if (!frames || !message || message.t !== 'ql_part_ack' ||
        message.id !== frames[index].id || message.i !== index ||
        typeof message.ok !== 'boolean') return;
    clearTimeout(timer);
    token++;
    if (!message.ok) { finish('手机拒绝，请检查发送协议'); return; }
    index++;
    if (index === frames.length) finish('手机已收到');
    else { attempts = 0; transmit(); }
  }
  return {start:start, receive:receive, stop:function () { finish(''); }};
}
export default {create:create};
