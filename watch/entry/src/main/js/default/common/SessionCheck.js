function reply(message, protocols) {
  if (!message || message.t !== 'ql_hello' || message.v !== 1 ||
      typeof message.id !== 'number' || Math.floor(message.id) !== message.id ||
      message.id < 1 || message.id > 9007199254740991 || !protocols.length) return null;
  return {t:'ql_hello_ack', id:message.id, v:1, app:protocols[0].schema.app};
}
export default {reply:reply};
