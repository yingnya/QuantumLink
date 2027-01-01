package com.quantstrato.quantumlink;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

public final class FileTransferSmoke {
    public static void main(String[] args) throws Exception {
        check(new byte[0]);
        byte[] large = new byte[401 * 1024 + 7];
        for (int i = 0; i < large.length; i++) large[i] = (byte) i;
        check(large);
        System.out.println("PASS: Android stream sends empty and 401 KiB files with matched commit receipts");
    }

    private static void check(byte[] input) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> result = new AtomicReference<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        FileTransfer[] transfer = new FileTransfer[1];
        transfer[0] = new FileTransfer((frame, completion) -> {
            try {
                String type = frame.getString("t");
                JSONObject ack = new JSONObject().put("id", frame.getLong("id")).put("ok", true);
                if ("qlf_start".equals(type)) ack.put("t", "qlf_ready");
                else if ("qlf_data".equals(type)) {
                    byte[] bytes = java.util.Base64.getDecoder().decode(frame.getString("s"));
                    if (bytes.length > 192) throw new AssertionError("oversized chunk");
                    output.write(bytes);
                    ack.put("t", "qlf_ack").put("i", frame.getLong("i"));
                } else {
                    if (frame.getLong("bytes") != input.length) throw new AssertionError("bad length");
                    ack.put("t", "qlf_done");
                }
                completion.accept(null);
                transfer[0].receive(ack);
            } catch (Exception e) { throw new RuntimeException(e); }
        }, () -> new ByteArrayInputStream(input), (status, active) -> {
            if (!active) { result.set(status); done.countDown(); }
        }, 123, "test.bin", input.length, 0);
        transfer[0].start();
        if (!done.await(15, TimeUnit.SECONDS)) throw new AssertionError("timed out");
        if (!"文件已在手表保存".equals(result.get())) throw new AssertionError(result.get());
        if (!java.util.Arrays.equals(input, output.toByteArray())) throw new AssertionError("bad bytes");
    }
}
