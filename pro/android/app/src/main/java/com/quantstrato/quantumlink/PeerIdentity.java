package com.quantstrato.quantumlink;

import android.util.Base64;

final class PeerIdentity {
    static final String PHONE = "com.quantstrato.quantumlink";
    static final String PHONE_FP = "474E3FD39BA42702C94E725C8BEE3F0CDDB89B94ABC1A799875045511C6E79F2";
    final String app;
    final String fingerprint;

    PeerIdentity(String app, String fingerprint) {
        String prefix = app + "_";
        if (!fingerprint.startsWith(prefix)) throw invalid();
        String encoded = fingerprint.substring(prefix.length());
        if (!encoded.matches("[A-Za-z0-9+/]{87}=")) throw invalid();
        byte[] point = Base64.decode(encoded, Base64.NO_WRAP);
        if (point.length != 65 || point[0] != 4
                || !encoded.equals(Base64.encodeToString(point, Base64.NO_WRAP))) throw invalid();
        this.app = app;
        this.fingerprint = fingerprint;
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("请粘贴该手表应用的包名_签名公钥指纹");
    }
}
