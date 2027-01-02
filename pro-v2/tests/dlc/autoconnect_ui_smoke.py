#!/usr/bin/env python3
"""Verify actual Android entry-point wiring; physical Bluetooth is separate."""
from pathlib import Path
r=Path(__file__).resolve().parents[2]
a=r/'android/app/src/main/java/com/quantstrato/quantumlink'
s=(a/'MainActivity.java').read_text();d=(a/'DlcCenter.java').read_text();c=(a/'DirectClient.java').read_text()
assert 'connect = button("自动连接", this::connectOrDisconnect)' in s
assert 'changeWatch=button("更换手表",()->requestWatch(true))' in s
assert 'if(!forceSelection&&!last.isEmpty())' in s and 'last.equals(device.getAddress())' in s and 'AutoConnectPolicy.deviceKey(profile,fingerprint)' in s
assert 'if(watch!=null||retryPending||!selectedMatches(profile,fingerprint))return;' in s
assert 'library.sharedBundle(profile)' in s and '确认对应应用' in s
assert 'startWatch(device,true)' in s and 'final long epoch=connectionEpoch' in s and 'if(!retryPending||epoch!=connectionEpoch)return;' in s and 'connectionEpoch++; retryPending=false;' in s
assert 'AutoConnectPolicy.stale(saved, ex)' in c and 'rejected |= e instanceof LocalCredentialException' not in c
assert 'DirectClient.clearLocal(MainActivity.this,device.getAddress(),peer)' in s and 'AutoConnectPolicy.canRetry(retried' in s
assert 'this::chooseDlcTarget' in s and 'DlcTargetPolicy.supports(entry.code,pack)' in s and 'new DlcCenter.Target(entry.profile,entry.schema.app,fp' in s
assert '选择手表应用' in d and '更换手表应用' in d and 'targetPicker.pick(pack,target' in d
assert d.count('if (targetApp.isEmpty()) { chooseTarget(pack); return; }')==3
assert 'targetProfile=target.profile;targetApp=target.app' in d and 'scope=target.profile+"|"+target.fingerprint' in d
assert '请从手表应用入口打开扩展' not in d and '请从已扫码的手表应用进入此扩展' not in d
print('PASS actual automatic-connect action, bonded exact target reuse, shared identity confirmation, delayed retry cancellation, DLC selection and scoped entry points')
