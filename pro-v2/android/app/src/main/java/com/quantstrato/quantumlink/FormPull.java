package com.quantstrato.quantumlink;

import org.json.JSONObject;
import org.json.JSONException;

/** An explicitly requested read-only snapshot, isolated by session+request id. */
final class FormPull {
    final Schema schema;
    final long id;
    private final Incoming receiver;
    final MemoQuery memo;
    private JSONObject data;
    private boolean pending=true;
    FormPull(Schema schema,long id) {
        this(schema, id, null);
    }
    FormPull(Schema schema,long id,MemoQuery memo) {
        if(!"receive".equals(schema.direction)||id<=0||id>9007199254740991L)
            throw new IllegalArgumentException("需要有效的接收表单");
        this.schema=schema;this.id=id;this.memo=memo;
        receiver=new Incoming(null,schema.app,(app,s,message)->{
            if(!pending)return false;
            data=message.optJSONObject("data");
            pending=false;
            return data!=null;
        },schema,id);
    }
    JSONObject request() throws JSONException {
        JSONObject request = new JSONObject().put("t","ql_form_get").put("id",id).put("app",schema.app).put("type",schema.type);
        if (memo != null) memo.writeRequest(request);
        return request;
    }
    boolean matches(JSONObject frame) {
        Object value=frame.opt("id");return value instanceof Number && ((Number)value).doubleValue()==id;
    }
    JSONObject receive(JSONObject frame,long time) { return receiver.receive(frame,time); }
    boolean pending(){return pending;}
    JSONObject take(){JSONObject result=data;data=null;return result;}
    void cancel(){pending=false;data=null;}
}
