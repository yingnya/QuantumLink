package com.quantstrato.quantumlink;
import java.nio.file.*;
import org.json.*;
public final class LayoutSmoke{
 static void reject(JSONObject ui,boolean records)throws Exception{try{DlcLayout.parse(ui,records);throw new AssertionError("invalid accepted");}catch(java.io.IOException|JSONException expected){}}
 public static void main(String[] args)throws Exception{
  JSONObject legacy=new JSONObject(Files.readString(Path.of("dlc/memo/ui.json")));
  if(DlcLayout.parse(legacy,true)!=null)throw new AssertionError("legacy");
  JSONObject sample=new JSONObject(Files.readString(Path.of("dlc/examples/memo-layout/ui.json")));
  DlcLayout layout=DlcLayout.parse(sample,true);
  if(layout.sections.size()!=4||!layout.detailTitle.equals("备忘录详情"))throw new AssertionError("sample");
  JSONObject bad=new JSONObject(sample.toString());bad.getJSONObject("layout").put("script","eval()");reject(bad,true);
  bad=new JSONObject(sample.toString());bad.getJSONObject("layout").getJSONArray("sections").getJSONObject(0).put("kind","webview");reject(bad,true);
  bad=new JSONObject(sample.toString());bad.getJSONObject("layout").getJSONArray("sections").getJSONObject(1).getJSONArray("actions").put(0,"arbitraryCommand");reject(bad,true);
  bad=new JSONObject(sample.toString());bad.getJSONObject("layout").put("color","#FFFFFF");reject(bad,true);
  bad=new JSONObject(sample.toString());bad.getJSONObject("layout").getJSONArray("sections").remove(2);reject(bad,true);
  bad=new JSONObject(sample.toString());bad.getJSONObject("layout").put("v",2);reject(bad,true);
  java.security.KeyPairGenerator generator=java.security.KeyPairGenerator.getInstance("EC");
  generator.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"));java.security.KeyPair k=generator.generateKeyPair();
  java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
  try(java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(bytes)){
    for(String filename:new String[]{"manifest.json","ui.json","model.json","flow.json"}){
      z.putNextEntry(new java.util.zip.ZipEntry(filename));z.write(Files.readAllBytes(Path.of("dlc/examples/memo-layout",filename)));z.closeEntry();
    }
  }
  byte[] pkg=bytes.toByteArray();DlcPackage signed=DlcPackage.verify(pkg,PackageSmoke.digest(pkg),PackageSmoke.sign(pkg,k),k.getPublic(),"1.3.0","1.0.0");
  if(signed.layout==null||signed.records==null||signed.layout.sections.size()!=4)throw new AssertionError("signed layout manifest");
  System.out.println("PASS legacy package default layout, sample custom sections, unsafe fields/controls/actions/colors, missing list and unknown version rejected");
 }
}
