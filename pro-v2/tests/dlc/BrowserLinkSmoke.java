package com.quantstrato.quantumlink;
public final class BrowserLinkSmoke {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);System.out.println("PASS "+s);}
 public static void main(String[] args){
  String repo=GithubUpdate.REPO;
  check(BrowserLinks.allowed(repo),"project link");
  check(BrowserLinks.allowed(repo+"/releases/download/v2.0.2/QuantumLink-Pro-Android-v2.0.2.apk"),"official release APK link");
  check(BrowserLinks.allowed(repo+"/releases/latest"),"official releases link");
  for(String url:new String[]{null,"","http://github.com/yingnya/QuantumLink","javascript:alert(1)","https://github.com.evil.example/yingnya/QuantumLink","https://github.com@evil.example/yingnya/QuantumLink",repo+"Evil",repo+"/../other",repo+"/%2e%2e/other",repo+"?unverified=true",repo+"#fragment","https://github.com:443/yingnya/QuantumLink"})
   check(!BrowserLinks.allowed(url),"unsafe link rejected");
 }
}
