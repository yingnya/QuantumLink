import brightness from '@system.brightness';
import storage from '@system.storage';
import Send from '../../common/Send.js';
import Link from '../../common/QuantumLink.js';
import Protocols from '../../common/Protocols.js';
import Receive from '../../common/Receive.js';
import SessionCheck from '../../common/SessionCheck.js';
import Identity from './identity.js';

var active = false, startup = null, protocolIndex = 0, qrIndex = 0;
var resultPages = [], resultIndex = 0, memo = null, sender = null, lastId = 0;

function screenOn(keep) {
  try {
    if (brightness && brightness.setKeepScreenOn) {
      brightness.setKeepScreenOn({keepScreenOn:keep, fail:function () {}});
    }
  } catch (error) {}
}

function showQr(page) {
  var selected = Protocols[protocolIndex];
  page.protocolName = selected.schema.name + (selected.schema.direction === 'send' ? ' · 发送码' : ' · 接收码') + (Protocols.length > 1 ? ' · 切换' : '');
  page.qr = selected.frames[qrIndex];
  page.qrStatus = '二维码 ' + (qrIndex + 1) + '/' + selected.frames.length;
  page.canFlip = selected.frames.length > 1;
}

function showResult(page) {
  var lines = resultPages[resultIndex];
  page.row1 = lines[0] || '';
  page.row2 = lines[1] || '';
  page.row3 = lines[2] || '';
  page.row4 = lines[3] || '';
  page.resultPosition = (resultIndex + 1) + '/' + resultPages.length;
  page.qrVisible = false;
  page.resultVisible = true;
}

function paginate(fields) {
  var rows = [];
  for (var i = 0; i < fields.length; i++) {
    var lines = fields[i].split('\r\n').join('\n').split('\r').join('\n').split('\n');
    for (var j = 0; j < lines.length; j++) {
      var line = lines[j];
      if (!line) rows.push('');
      for (var offset = 0; offset < line.length;) {
        var end = Math.min(line.length, offset + 10);
        var last = line.charCodeAt(end - 1);
        if (end < line.length && last >= 0xD800 && last <= 0xDBFF) end--;
        rows.push(line.slice(offset, end));
        offset = end;
      }
    }
  }
  var pages = [];
  for (var row = 0; row < rows.length; row += 4) pages.push(rows.slice(row, row + 4));
  return pages;
}

export default {
  data: {
    protocolName:'', qr:'', qrStatus:'', canFlip:false, qrVisible:true,
    status:'正在准备连接', resultVisible:false, hasResult:false,
    menuVisible:false, memoAvailable:false, resultName:'', row1:'', row2:'', row3:'', row4:'', resultPosition:'', canFlipResult:false
  },
  onInit: function () {
    var page = this;
    active = true;
    protocolIndex = 0;
    qrIndex = 0;
    resultPages = [];
    memo = null;
    sender = Send.create(Link.send, function (status) { if (active) page.status = status; });
    try {
      storage.get({key:'ql.memo', success:function (value) {
        if (!active || !value) return;
        try {
          var parsed = JSON.parse(value);
          if (parsed && typeof parsed.title === 'string' && typeof parsed.body === 'string') {
            memo = parsed;
            page.memoAvailable = true;
          }
        } catch (error) {}
      }});
    } catch (error) {}
    showQr(page);
    function display(message) {
      if (message.type === 'memo.create') {
        memo = message.data;
        page.memoAvailable = true;
        try { storage.set({key:'ql.memo', value:JSON.stringify(memo), fail:function () {
          if (active) page.status = '备忘录保存失败';
        }}); } catch (error) { page.status = '备忘录保存失败'; }
      }
      resultPages = paginate(message.fields);
      resultIndex = 0;
      page.resultName = message.name;
      page.hasResult = true;
      page.canFlipResult = resultPages.length > 1;
      showResult(page);
    }
    var receive = Receive.create(Protocols, display, Date.now);
    var helloId = 0;
    startup = setTimeout(function () {
      if (!active) return;
      Link.start(Identity, {
        onReady: function () { page.status = '等待手机连接'; },
        onMessage: function (frame) {
          if (!active) return;
          if (frame.t === 'ql_part_ack') { sender.receive(frame); return; }
          var ack = SessionCheck.reply(frame, Protocols);
          if (ack) {
            if (helloId !== frame.id) {
              helloId = frame.id;
              receive = Receive.create(Protocols, display, Date.now);
            }
            page.status = '手机应用已连接';
          } else if (helloId !== 0) ack = receive(frame);
          if (!ack) return;
          Link.send(ack, function (error) {
            if (error && active) page.status = '回执发送失败';
          });
        },
        onError: function () {
          if (active) page.status = '消息通道异常';
        }
      });
    }, 500);
  },
  onShow: function () { screenOn(true); },
  onHide: function () { screenOn(false); },
  nextProtocol: function () {
    protocolIndex = (protocolIndex + 1) % Protocols.length;
    qrIndex = 0;
    showQr(this);
  },
  nextQr: function () {
    qrIndex = (qrIndex + 1) % Protocols[protocolIndex].frames.length;
    showQr(this);
  },
  lastResult: function () { if (this.hasResult) showResult(this); },
  nextResult: function () {
    resultIndex = (resultIndex + 1) % resultPages.length;
    showResult(this);
  },
  openMemo: function () {
    if (!memo) return;
    resultPages = paginate(['标题：' + memo.title, '正文：' + memo.body]);
    resultIndex = 0;
    this.resultName = '备忘录';
    this.canFlipResult = resultPages.length > 1;
    showResult(this);
  },
  memoMenu: function () { if (memo) this.menuVisible = true; },
  closeMenu: function () { this.menuVisible = false; },
  sendMemo: function () {
    this.menuVisible = false;
    if (!memo) return;
    try {
      lastId = Math.max(Date.now(), lastId + 1);
      sender.start({t:'memo.share', id:lastId, data:{title:memo.title, body:memo.body}});
    } catch (error) { this.status = String(error); }
  },
  backToQr: function () { this.resultVisible = false; this.qrVisible = true; },
  onDestroy: function () {
    active = false;
    clearTimeout(startup);
    if (sender) sender.stop();
    Link.stop();
    screenOn(false);
  }
};
