package com.quantstrato.quantumlink;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

public final class DescriptorSmoke {
    public static void main(String[] args) throws Exception {
        QrParts parts = new QrParts();
        Schema schema = null;
        if (args.length < 1 || args.length > 5) throw new AssertionError("QR count");
        for (int i = args.length - 1; i >= 0; i--) {
            String code = new String(Files.readAllBytes(Paths.get(args[i])), StandardCharsets.UTF_8).trim();
            String joined = parts.add(code);
            if (joined != null) schema = Schema.parse(joined);
        }
        if (schema == null || !schema.acceptsFiles || !"receive".equals(schema.direction))
            throw new AssertionError("file capability");
        System.out.println("PASS: scanned v3 file capability and assembled QR parts");
    }
}
