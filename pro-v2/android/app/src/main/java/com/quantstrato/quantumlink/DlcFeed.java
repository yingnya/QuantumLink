package com.quantstrato.quantumlink;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.xml.parsers.SAXParserFactory;
import org.json.*;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

final class DlcFeed {
    static JSONArray parse(byte[] xml, String url) throws Exception {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        // API 24 SAX implementations differ in supported feature flags. Reject
        // declarations before parsing a UTF-8 character stream and deny all external entities.
        String source = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(xml)).toString();
        if (source.contains("<!DOCTYPE") || source.contains("<!ENTITY"))
            throw new SAXException("订阅 XML 不允许外部实体");
        Parser handler = new Parser(url);
        XMLReader reader = factory.newSAXParser().getXMLReader();
        reader.setContentHandler(handler);
        reader.setEntityResolver((publicId, systemId) -> { throw new SAXException("外部资源被拒绝"); });
        reader.parse(new InputSource(new StringReader(source)));
        if (!handler.feed) throw new IOException("地址未返回 RSS 或 Atom");
        return handler.items;
    }

    private static final class Parser extends DefaultHandler {
        final JSONArray items = new JSONArray();
        final Set<String> seen = new HashSet<>();
        final String url;
        final StringBuilder text = new StringBuilder();
        int depth, itemDepth, fieldDepth;
        boolean feed;
        String field, source = "", link = "";
        Map<String,String> values;
        Parser(String url) { this.url = url; }
        @Override public void startElement(String namespace, String key, String qName, Attributes attrs) throws SAXException {
            if (++depth > 64) throw new SAXException("订阅嵌套过深");
            if (depth == 1) feed = key.equals("rss") || key.equals("feed") || key.equals("RDF");
            if (values == null && (key.equals("item") || key.equals("entry")) && items.length() < 60) {
                values = new HashMap<>(); itemDepth = depth; link = ""; return;
            }
            if (values != null && depth == itemDepth + 1 && key.equals("link")) {
                String href = attrs.getValue("href"), rel = attrs.getValue("rel");
                if (href != null && (rel == null || rel.equals("alternate"))) link = href;
            }
            if (field == null && ((values != null && depth == itemDepth + 1)
                    || (values == null && source.isEmpty() && key.equals("title")))) {
                if (Arrays.asList("title","description","summary","content","encoded","pubDate",
                        "published","updated","guid","id","link","category").contains(key)) {
                    field = key; fieldDepth = depth; text.setLength(0);
                    if (key.equals("category") && attrs.getValue("term") != null)
                        text.append(attrs.getValue("term"));
                }
            }
        }
        @Override public void characters(char[] ch, int start, int length) {
            if (field != null) text.append(ch, start, Math.min(length, Math.max(0, 16000-text.length())));
        }
        @Override public void endElement(String namespace, String key, String qName) throws SAXException {
            if (field != null && depth == fieldDepth) {
                if (values != null) values.putIfAbsent(field, text.toString());
                else source = clip(clean(text.toString()), 96);
                field = null;
            }
            if (values != null && depth == itemDepth) {
                try {
                    String title = clip(clean(values.get("title")), 192);
                    String date = clip(first("published", "pubDate", "updated"), 96);
                    String identity = first("id", "guid", "link");
                    if (identity.isEmpty()) identity = link.isEmpty() ? title + date : link;
                    String id = hash(url + "\n" + identity);
                    if (seen.add(id)) items.put(new JSONObject().put("id", id)
                            .put("title", title.isEmpty() ? "无标题" : title)
                            .put("source", source.isEmpty() ? clip(url, 96) : source)
                            .put("date", date).put("category", clip(clean(values.get("category")), 48))
                            .put("summary", clip(clean(first("summary", "description")), 480))
                            .put("body", clip(clean(first("encoded", "content", "description", "summary")), 3200)));
                } catch (Exception e) { throw new SAXException(e); }
                values = null; field = null;
            }
            depth--;
        }
        String first(String... keys) {
            for (String key : keys) if (values.containsKey(key) && !values.get(key).isEmpty()) return values.get(key);
            return "";
        }
    }

    static String clean(String value) {
        if (value == null) return "";
        return value.replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>", " ")
                .replaceAll("(?s)<[^>]*>", " ").replace("&nbsp;", " ")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&").replaceAll("\\s+", " ").trim();
    }

    static List<String> chunks(String text, int limit) {
        List<String> chunks = new ArrayList<>();
        int start = 0, bytes = 0;
        for (int i = 0; i < text.length();) {
            int point = text.codePointAt(i);
            int size = point < 128 ? 1 : point < 2048 ? 2 : point < 65536 ? 3 : 4;
            if (bytes + size > limit) { chunks.add(text.substring(start, i)); start = i; bytes = 0; }
            bytes += size;
            i += Character.charCount(point);
        }
        if (start < text.length()) chunks.add(text.substring(start));
        return chunks;
    }
    static String clip(String text, int budget) {
        List<String> parts = chunks(text, budget);
        return parts.isEmpty() ? "" : parts.get(0);
    }
    static String hash(String text) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 16; i++) out.append(String.format(Locale.ROOT, "%02x", bytes[i] & 255));
        return out.toString();
    }
    static long checksum(String value) {
        int hash = 0;
        for (int i = 0; i < value.length(); i++) hash = hash * 31 + value.charAt(i);
        return Integer.toUnsignedLong(hash);
    }
}
