package com.quantstrato.quantumlink;
import java.net.URI;
/** Only the project's verified HTTPS GitHub links may be handed to Android's web resolver. */
final class BrowserLinks {
    static boolean allowed(String address) {
        if(address==null||address.length()>2048||!address.startsWith(GithubUpdate.REPO))return false;
        try {
            URI u=new URI(address);
            if(!"https".equals(u.getScheme())||!"github.com".equals(u.getHost())||u.getUserInfo()!=null||u.getPort()!=-1||u.getQuery()!=null||u.getFragment()!=null)return false;
            String path=u.getRawPath();
            if(!path.equals(u.normalize().getRawPath())||path.indexOf('%')>=0)return false;
            return address.equals(GithubUpdate.REPO)||address.startsWith(GithubUpdate.REPO+"/");
        } catch(Exception invalid){return false;}
    }
}
