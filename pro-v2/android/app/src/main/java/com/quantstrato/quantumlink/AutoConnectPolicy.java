package com.quantstrato.quantumlink;

/** No retry for ordinary link loss, generic error codes, PIN failures or fresh auth. */
final class AutoConnectPolicy {
    static boolean stale(boolean cached, Exception error) {
        if (!cached || error == null || error.getMessage()==null) return false;
        String m=error.getMessage();
        return m.contains("groupErrorMsg") || m.equals("手表令牌 验证失败；已停止") || m.equals("返回 MAC 验证失败；已停止");
    }
    static String deviceKey(String profile,String fingerprint){return "lastDevice:"+profile+"|"+fingerprint;}
    static boolean matches(String profile,String fp,String selected,String currentFp){return profile!=null&&!profile.isEmpty()&&fp!=null&&!fp.isEmpty()&&profile.equals(selected)&&fp.equals(currentFp);}
    static boolean canRetry(boolean used,boolean matches,boolean destroyed){return !used&&matches&&!destroyed;}
}
