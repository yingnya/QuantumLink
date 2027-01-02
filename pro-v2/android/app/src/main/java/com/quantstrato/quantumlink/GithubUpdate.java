package com.quantstrato.quantumlink;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Read-only check of this project's public releases. No authentication or local data is transmitted. */
final class GithubUpdate {
  static final String REPO = "https://github.com/yingnya/QuantumLink";
  static final String RELEASES = REPO + "/releases/latest";
  static final String API = "https://api.github.com/repos/yingnya/QuantumLink/releases/latest";
  static final int MAX_BYTES = 512 * 1024;

  enum State { NEWER, CURRENT, NO_RELEASE, UNAVAILABLE }
  static final class Result {
    final State state;
    final String version, apkUrl;
    Result(State state, String version) { this(state, version, ""); }
    Result(State state, String version, String apkUrl) {
      this.state = state; this.version = version; this.apkUrl = apkUrl;
    }
  }

  static Result unavailable() { return new Result(State.UNAVAILABLE, ""); }

  private static long[] stableVersion(String tag) {
    if (tag == null || !tag.matches("v?(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})(\\.(0|[1-9][0-9]{0,8}))?(\\+[0-9A-Za-z-]+(\\.[0-9A-Za-z-]+)*)?")) return null;
    String bare = tag.startsWith("v") ? tag.substring(1) : tag;
    String[] parts = bare.split("\\+", 2)[0].split("\\.");
    return new long[]{Long.parseLong(parts[0]), Long.parseLong(parts[1]), parts.length == 3 ? Long.parseLong(parts[2]) : 0};
  }
  static Result parse(String json, String current) {
    try {
      JSONObject release = new JSONObject(json);
      // GitHub's latest endpoint normally excludes drafts and pre-releases; enforce this too.
      if (!Boolean.FALSE.equals(release.opt("draft")) || !Boolean.FALSE.equals(release.opt("prerelease"))) return unavailable();
      String tag = release.optString("tag_name", "");
      long[] latest = stableVersion(tag), installed = stableVersion(current);
      if (latest == null || installed == null) return unavailable();
      String apk = findApk(release, tag);
      if (apk.isEmpty()) return new Result(State.NO_RELEASE, tag);
      for (int i = 0; i < 3; i++) {
        if (latest[i] > installed[i]) return new Result(State.NEWER, tag, apk);
        if (latest[i] < installed[i]) return new Result(State.CURRENT, tag);
      }
      return new Result(State.CURRENT, tag);
    } catch (Exception e) { return unavailable(); }
  }

  private static String findApk(JSONObject release, String tag) {
    JSONArray assets = release.optJSONArray("assets");
    if (assets == null) return "";
    String version = tag.startsWith("v") ? tag.substring(1) : tag;
    // Only an explicitly listed Android APK at this repository's release path.
    String prefix = REPO + "/releases/download/" + tag + "/";
    String found = "";
    for (int i = 0; i < assets.length(); i++) {
      JSONObject asset = assets.optJSONObject(i);
      if (asset == null) continue;
      String name = asset.optString("name", "");
      if (!name.equals("QuantumLink-Pro-Android-v" + version + "-linkpro.apk") &&
          !name.equals("QuantumLink-Pro-Android-v" + version + ".apk") &&
          !name.equals("QuantumLink-Pro-Android-" + version + ".apk")) continue;
      if (!prefix.concat(name).equals(asset.optString("browser_download_url", ""))) continue;
      if (!found.isEmpty()) return ""; // Ambiguous: fallback to official release page.
      found = prefix + name;
    }
    return found;
  }

  static Result fetch(String version) {
    return fetch(version, () -> (HttpsURLConnection)new URL(API).openConnection());
  }
  interface ConnectionFactory { HttpsURLConnection open() throws IOException; }
  static Result fetch(String version, ConnectionFactory factory) {
    HttpsURLConnection connection = null;
    try {
      connection = factory.open();
      connection.setInstanceFollowRedirects(false);
      connection.setConnectTimeout(8000);
      connection.setReadTimeout(8000);
      connection.setRequestMethod("GET");
      connection.setRequestProperty("Accept", "application/vnd.github+json");
      connection.setRequestProperty("User-Agent", "QuantumLink");
      int status=connection.getResponseCode();
      if(status==404)return new Result(State.NO_RELEASE,"");
      if (status != 200) return unavailable();
      try (InputStream stream = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
        byte[] block = new byte[8192];
        int n;
        while ((n = stream.read(block)) != -1) {
          if (Thread.currentThread().isInterrupted() || out.size() + n > MAX_BYTES) return unavailable();
          out.write(block, 0, n);
        }
        return parse(new String(out.toByteArray(), StandardCharsets.UTF_8), version);
      }
    } catch (Exception e) { return unavailable(); }
    finally { if (connection != null) connection.disconnect(); }
  }
}
