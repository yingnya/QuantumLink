package com.quantstrato.quantumlink;
import org.json.*;
/** Only bind a user-saved QR profile explicitly declaring the installed extension and protocol version. */
final class DlcTargetPolicy {
    static boolean supports(String code,DlcPackage pack){
        try{
            JSONArray deps=DlcDeclaration.dependencies(code);
            for(int i=0;i<deps.length();i++){
                DlcDeclaration d=DlcDeclaration.item(deps,i);
                if(pack.id.equals(d.id)&&DlcPackage.compareVersions(pack.version,d.version)>=0&&
                    (d.protocolVersion.isEmpty()||d.protocolVersion.equals(pack.manifest.optString("protocolVersion"))))return true;
            }
        }catch(Exception ignored){}
        return false;
    }
}
