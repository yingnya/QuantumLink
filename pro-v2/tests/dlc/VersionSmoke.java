package com.quantstrato.quantumlink;
import org.json.*;
/** Release-display version 2.0 is internally normalized to the three-part DLC host version. */
public final class VersionSmoke {
 static JSONObject release(String version)throws Exception{
  String tag="v"+version;String name="QuantumLink-Pro-Android-v"+version+".apk";
  return new JSONObject().put("tag_name",tag).put("draft",false).put("prerelease",false)
   .put("assets",new JSONArray().put(new JSONObject().put("name",name).put("browser_download_url",GithubUpdate.REPO+"/releases/download/"+tag+"/"+name)));
 }
 static void check(boolean x,String msg){if(!x)throw new AssertionError(msg);System.out.println("PASS "+msg);}
 public static void main(String[] a)throws Exception{
  check(DlcCatalog.HOST.equals("2.0.1")&&DlcCatalog.ENGINE.equals("1.0.0"),"semantic host2.0.1, engine unchanged");
  check(GithubUpdate.parse(release("1.1.6").toString(),DlcCatalog.HOST).state==GithubUpdate.State.CURRENT,"public older release cannot downgrade private 2.0");
  check(GithubUpdate.parse(release("2.0").toString(),"2.0.0").state==GithubUpdate.State.CURRENT,"two-part release equals 2.0.0");
  check(GithubUpdate.parse(release("2.0.0").toString(),"2.0").state==GithubUpdate.State.CURRENT,"display version 2.0 normalized");
  check(GithubUpdate.parse(release("2.0.1").toString(),"2.0").state==GithubUpdate.State.NEWER,"higher patch recognized");
  check(GithubUpdate.parse(release("2.1").toString(),"2.0").state==GithubUpdate.State.NEWER,"higher minor recognized");
  check(GithubUpdate.parse(release("2.1-beta").toString(),"2.0").state==GithubUpdate.State.UNAVAILABLE,"prerelease tags still rejected");
  check(GithubUpdate.parse(release("2.01").toString(),"2.0").state==GithubUpdate.State.UNAVAILABLE,"invalid version still rejected");
 }
}
