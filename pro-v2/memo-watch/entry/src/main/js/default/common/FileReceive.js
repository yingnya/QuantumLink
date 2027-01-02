/* Lite API 6 binary receiver. One writer per page, one packet in flight. */
function integer(value, min, max) {
  return typeof value === 'number' && isFinite(value) &&
    Math.floor(value) === value && value >= min && value <= max;
}
function decode(text) {
  var alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  if (typeof text !== 'string' || !text.length || text.length > 256 || text.length % 4) return null;
  var padding = text.charAt(text.length - 1) === '=' ? 1 : 0;
  if (padding && text.charAt(text.length - 2) === '=') padding++;
  var lastDigit = alphabet.indexOf(text.charAt(text.length - padding - 1));
  if ((padding === 1 && (lastDigit < 0 || (lastDigit & 3) !== 0)) ||
      (padding === 2 && (lastDigit < 0 || (lastDigit & 15) !== 0))) return null;
  var out = [], value = 0, bits = 0, ended = false;
  for (var i = 0; i < text.length; i++) {
    var c = text.charAt(i);
    if (c === '=') { ended = true; continue; }
    if (ended) return null;
    var digit = alphabet.indexOf(c);
    if (digit < 0) return null;
    value = (value << 6) | digit;
    bits += 6;
    if (bits >= 8) { bits -= 8; out.push((value >> bits) & 255); }
  }
  if (!out.length || out.length > 192) return null;
  return new Uint8Array(out);
}
function hashBytes(array, initial) {
  var h = initial >>> 0;
  for (var i = 0; i < array.length; i++) h = ((h * 31) + array[i]) >>> 0;
  return h;
}
function create(file, send, completed, status) {
  var current = null, closed = false, pending = false, timeout = null;
  function ack(t, id, i, ok) {
    var message = {t:t, id:id, ok:ok};
    if (i !== undefined) message.i = i;
    send(message, function () {});
  }
  function fail(a, why) {
    if (current !== a) return;
    a.failed = true;
    pending = false;
    clearTimeout(timeout);
    status(why);
  }
  function beginTimer(a) {
    clearTimeout(timeout);
    timeout = setTimeout(function () { fail(a, '文件存储超时'); }, 8000);
  }
  function later(a, work) {
    setTimeout(function () {
      if (!closed && !a.failed && current === a) work();
    }, 20);
  }
  function receive(frame) {
    if (closed || !frame || typeof frame.t !== 'string' ||
        !integer(frame.id, 1, 9007199254740991)) return false;
    if (frame.t === 'qlf_start') {
      if (typeof frame.name !== 'string' || !frame.name.length || frame.name.length > 80) {
        ack('qlf_ready', frame.id, undefined, false); return true;
      }
      if (current && current.id === frame.id) {
        if (current.name === frame.name && !current.failed)
          ack('qlf_ready', frame.id, undefined, true);
        else ack('qlf_ready', frame.id, undefined, false);
        return true;
      }
      if (pending) { ack('qlf_ready', frame.id, undefined, false); return true; }
      current = {id:frame.id, name:frame.name, uri:'internal://app/qlf_' + frame.id,
        index:0, bytes:0, hash:0, failed:false, done:false, last:''};
      ack('qlf_ready', frame.id, undefined, true);
      status('等待文件数据');
      return true;
    }
    if (frame.t !== 'qlf_data' && frame.t !== 'qlf_end') return false;
    var a = current;
    if (!a || a.id !== frame.id || a.failed) return true;
    if (frame.t === 'qlf_data') {
      if (!integer(frame.i, 0, 9007199254740991) || typeof frame.s !== 'string') return true;
      if (frame.i === a.index - 1) {
        ack('qlf_ack', frame.id, frame.i, a.last === frame.s); return true;
      }
      if (frame.i !== a.index || a.done) {
        ack('qlf_ack', frame.id, frame.i, false); return true;
      }
      if (pending) return true;
      var buffer = decode(frame.s);
      if (!buffer) { ack('qlf_ack', frame.id, frame.i, false); return true; }
      pending = true;
      var writeFinished = false, readFinished = false;
      beginTimer(a);
      try {
        file.writeArrayBuffer({uri:a.uri, buffer:buffer, append:a.index !== 0,
          success:function () {
            if (writeFinished || closed || a.failed || current !== a) return;
            writeFinished = true;
            later(a, function () {
            try {
              file.readArrayBuffer({uri:a.uri, position:a.bytes, length:buffer.length,
                success:function (data) {
                  if (readFinished || closed || a.failed || current !== a) return;
                  readFinished = true;
                  var result = data && data.buffer;
                  var good = !!result && result.length === buffer.length;
                  for (var j = 0; good && j < buffer.length; j++) good = result[j] === buffer[j];
                  if (!good) { fail(a, '文件回读不一致'); ack('qlf_ack', a.id, frame.i, false); return; }
                  clearTimeout(timeout);
                  a.hash = hashBytes(buffer, a.hash);
                  a.bytes += buffer.length;
                  a.last = frame.s;
                  a.index++;
                  pending = false;
                  ack('qlf_ack', a.id, frame.i, true);
                  status('已接收 ' + a.bytes + ' B');
                },
                fail:function () {
                  if (readFinished || closed || a.failed || current !== a) return;
                  readFinished = true;
                  fail(a, '文件回读失败'); ack('qlf_ack', a.id, frame.i, false);
                }
              });
            } catch (error) { fail(a, '文件回读不可用'); ack('qlf_ack', a.id, frame.i, false); }
            });
          },
          fail:function () {
            if (writeFinished || closed || a.failed || current !== a) return;
            writeFinished = true;
            fail(a, '文件写入失败'); ack('qlf_ack', a.id, frame.i, false);
          }
        });
      } catch (error) { fail(a, '文件写入不可用'); ack('qlf_ack', a.id, frame.i, false); }
      return true;
    }
    if (a.done) { ack('qlf_done', a.id, undefined, frame.bytes === a.bytes && frame.hash === a.hash); return true; }
    if (pending) return true;
    if (!integer(frame.bytes, 0, 9007199254740991) || !integer(frame.hash, 0, 4294967295) ||
        frame.bytes !== a.bytes || frame.hash !== a.hash) {
      ack('qlf_done', a.id, undefined, false); return true;
    }
    function commitMetadata() {
      var metadata = JSON.stringify({name:a.name, uri:a.uri, bytes:a.bytes, hash:a.hash});
      pending = true;
      var metadataWritten = false, metadataRead = false;
      beginTimer(a);
      try {
        file.writeText({uri:a.uri + '.json', text:metadata, append:false,
          success:function () {
            if (metadataWritten || closed || a.failed || current !== a) return;
            metadataWritten = true;
            later(a, function () {
            try {
              file.readText({uri:a.uri + '.json', success:function (data) {
                if (metadataRead || closed || a.failed || current !== a) return;
                metadataRead = true;
                if (!data || data.text !== metadata) { fail(a, '文件目录校验失败'); ack('qlf_done', a.id, undefined, false); return; }
                clearTimeout(timeout);
                pending = false;
                try {
                  completed({name:a.name, uri:a.uri, bytes:a.bytes});
                } catch (error) {
                  fail(a, '应用处理文件失败');
                  ack('qlf_done', a.id, undefined, false);
                  return;
                }
                a.done = true;
                ack('qlf_done', a.id, undefined, true);
                status('文件已保存');
              }, fail:function () {
                if (metadataRead || closed || a.failed || current !== a) return;
                metadataRead = true;
                fail(a, '文件目录读取失败'); ack('qlf_done', a.id, undefined, false);
              }});
            } catch (error) { fail(a, '文件目录读取失败'); ack('qlf_done', a.id, undefined, false); }
            });
          },
          fail:function () {
            if (metadataWritten || closed || a.failed || current !== a) return;
            metadataWritten = true;
            fail(a, '文件目录保存失败'); ack('qlf_done', a.id, undefined, false);
          }
        });
      } catch (error) { fail(a, '文件目录保存失败'); ack('qlf_done', a.id, undefined, false); }
    }
    if (a.bytes === 0) {
      pending = true;
      var emptyWritten = false, emptyRead = false;
      beginTimer(a);
      try {
        file.writeText({uri:a.uri, text:'', append:false, success:function () {
          if (emptyWritten || closed || a.failed || current !== a) return;
          emptyWritten = true;
          later(a, function () {
          try {
            file.readText({uri:a.uri, success:function (data) {
              if (emptyRead || closed || a.failed || current !== a) return;
              emptyRead = true;
              if (!data || data.text !== '') {
                fail(a, '空文件回读失败'); ack('qlf_done', a.id, undefined, false); return;
              }
              later(a, commitMetadata);
            }, fail:function () {
              if (emptyRead || closed || a.failed || current !== a) return;
              emptyRead = true;
              fail(a, '空文件回读失败'); ack('qlf_done', a.id, undefined, false);
            }});
          } catch (error) {
            fail(a, '空文件回读失败'); ack('qlf_done', a.id, undefined, false);
          }
          });
        }, fail:function () {
          if (emptyWritten || closed || a.failed || current !== a) return;
          emptyWritten = true;
          fail(a, '空文件写入失败'); ack('qlf_done', a.id, undefined, false);
        }});
      } catch (error) {
        fail(a, '空文件写入失败'); ack('qlf_done', a.id, undefined, false);
      }
    } else commitMetadata();
    return true;
  }
  return {receive:receive, stop:function () { closed = true; clearTimeout(timeout); current = null; }};
}
export default {create:create};
