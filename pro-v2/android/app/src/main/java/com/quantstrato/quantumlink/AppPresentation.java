package com.quantstrato.quantumlink;
/** UI-only labels based on a declared protocol rather than a hardcoded application name. */
final class AppPresentation {
    static String appAction(int savedCount) {return savedCount>0?"选择应用":"添加应用";}
    static String sendAction(Schema schema) {
        String name=schema==null?"":schema.name;
        return "发送"+(name==null||name.trim().isEmpty()?"表单":name)+"到手表";
    }
    static String target(String displayName,String app,boolean configured){
        return "当前应用 · "+displayName+"\n"+app+"\n"+(configured?"身份已配置":"尚未配置应用身份");
    }
}
