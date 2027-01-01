/* One bounded in-flight message. A repeated part is acknowledged without re-applying it. */
function bytes(text) {
  var size = 0;
  for (var i = 0; i < text.length; i++) {
    var c = text.charCodeAt(i);
    if (c < 128) size++;
    else if (c < 2048) size += 2;
    else if (c >= 55296 && c <= 56319 && i + 1 < text.length &&
             text.charCodeAt(i + 1) >= 56320 && text.charCodeAt(i + 1) <= 57343) {
      size += 4;
      i++;
    } else size += 3;
  }
  return size;
}
function integer(value, min, max) {
  return typeof value === 'number' && Math.floor(value) === value && value >= min && value <= max;
}
function create(protocols, show, now) {
  var current = null;
  function validate(body, id) {
    var message = JSON.parse(body);
    if (!message || message.id !== id || !message.data || typeof message.data !== 'object') return null;
    for (var p = 0; p < protocols.length; p++) {
      var schema = protocols[p].schema;
      if (schema.type !== message.t || (schema.direction && schema.direction !== 'receive')) continue;
      if (Object.keys(message.data).length !== schema.fields.length) return null;
      var result = [];
      for (var i = 0; i < schema.fields.length; i++) {
        var field = schema.fields[i];
        if (!Object.prototype.hasOwnProperty.call(message.data, field[0])) return null;
        var value = message.data[field[0]];
        if (field[2] === 's' && (typeof value !== 'string' || !value.trim() || value.length > field[3])) return null;
        if (field[2] === 'i' && !integer(value, 0, field[3])) return null;
        if (field[2] === 'b' && typeof value !== 'boolean') return null;
        result.push(field[1] + '：' + (typeof value === 'boolean' ? (value ? '是' : '否') : value));
      }
      return {name:schema.name, fields:result, type:message.t, data:message.data};
    }
    return null;
  }
  return function (frame) {
    if (!frame || frame.t !== 'ql_part' || !integer(frame.id, 1, 9007199254740991) ||
        !integer(frame.n, 1, 8) || !integer(frame.i, 0, frame.n - 1) ||
        typeof frame.s !== 'string' || !frame.s || bytes(frame.s) > 128) return null;
    var time = now();
    if (current && time - current.time > 15000) current = null;
    if (!current || (current.id !== frame.id && frame.i === 0)) {
      if (frame.i === 0) current = {id:frame.id, n:frame.n, parts:[], time:time, done:false, ok:true};
    }
    var ack = {t:'ql_part_ack', id:frame.id, i:frame.i, ok:false};
    if (!current || current.id !== frame.id || current.n !== frame.n) return ack;
    if (frame.i < current.parts.length) {
      ack.ok = current.parts[frame.i] === frame.s && (frame.i !== current.n - 1 || current.ok);
      return ack;
    }
    if (frame.i !== current.parts.length) return ack;
    current.time = time;
    current.parts.push(frame.s);
    ack.ok = true;
    if (current.parts.length === current.n) {
      var body = current.parts.join('');
      var decoded = null;
      try { if (bytes(body) <= 900) decoded = validate(body, frame.id); } catch (error) {}
      current.done = true;
      current.ok = !!decoded;
      ack.ok = current.ok;
      if (decoded) show(decoded);
    }
    return ack;
  };
}
export default {create:create};
