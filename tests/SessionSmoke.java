package com.quantstrato.quantumlink;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import org.json.JSONObject;

public final class SessionSmoke {
    public static void main(String[] args) throws Exception {
        SessionCheck check = new SessionCheck("com.quantstrato.linkschemademo");
        Process watch = new ProcessBuilder("node", "tests/watch-session.cjs")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            watch.getOutputStream().write((check.request().toString() + "\n").getBytes("UTF-8"));
            watch.getOutputStream().close();
            String line = new BufferedReader(new InputStreamReader(watch.getInputStream(), "UTF-8")).readLine();
            if (line == null) throw new AssertionError("Missing watch reply");
            JSONObject ack = new JSONObject(line);
            if (!check.accepts(ack)) throw new AssertionError("Matching watch reply rejected");
            if (check.accepts(new JSONObject(ack.toString()).put("app", "com.example.other"))
                    || check.accepts(new JSONObject(ack.toString()).put("id", check.id - 1))
                    || check.accepts(new JSONObject(ack.toString()).put("id", Long.toString(check.id)))
                    || check.accepts(new JSONObject(ack.toString()).put("v", 2))) {
                throw new AssertionError("Mismatched reply accepted");
            }
            if (watch.waitFor() != 0) throw new AssertionError("Watch script failed");
            System.out.println("PASS: native app confirm and rejection of mismatched replies");
        } finally {
            watch.destroy();
        }
    }
}
