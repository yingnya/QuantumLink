/* Respond only to valid bounded measurement packets. */
function reply(frame) {
  if (!frame || frame.t !== 'qls_data' || typeof frame.id !== 'number' ||
      frame.id < 1 || frame.id > 9007199254740991 || Math.floor(frame.id) !== frame.id ||
      typeof frame.i !== 'number' || Math.floor(frame.i) !== frame.i ||
      frame.i < 0 || frame.i >= 20 || typeof frame.s !== 'string') return null;
  var ok = frame.s.length === 256;
  for (var i = 0; ok && i < frame.s.length; i++) ok = frame.s.charAt(i) === 'Q';
  return {t:'qls_ack', id:frame.id, i:frame.i, ok:ok};
}
export default {reply:reply};
