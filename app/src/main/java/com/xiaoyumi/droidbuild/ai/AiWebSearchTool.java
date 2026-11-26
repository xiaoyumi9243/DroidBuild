package com.xiaoyumi.droidbuild.ai;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

import org.json.JSONObject;

/**
 * Web search as a text-only feed: the model gets titles, links and snippets, never a page.
 * Uses DuckDuckGo's lite endpoint because it needs no API key.
 */
public final class AiWebSearchTool implements AiTool {

    private static final int TIMEOUT_MS = 20000;
    private static final int MAX_RESULTS = 8;

    private static final String BING = "https://cn.bing.com/search?q=";
    private static final String DDG_LITE = "https://lite.duckduckgo.com/lite/?q=";
    private static final String DDG_HTML = "https://html.duckduckgo.com/html/?q=";

    @Override
    public String name() {
        return "web_search";
    }

    @Override
    public String description() {
        return "联网搜索公开信息，返回若干网页的标题、链接和摘要文本，用于获取最新内容。"
                + "只返回搜索结果摘要，不会打开或浏览网页；需要细节时请依据摘要作答，不要臆测网页内容。";
    }

    @Override
    public JSONObject inputSchema() {
        return AiJson.obj(
                "type", "object",
                "properties", AiJson.obj(
                        "query", AiJson.obj(
                                "type", "string",
                                "description", "搜索关键词或一句话问题"),
                        "count", AiJson.obj(
                                "type", "integer",
                                "description", "返回结果条数，最多 8 条，默认 5")
                ),
                "required", AiJson.arr("query")
        );
    }

    @Override
    public AiToolResult execute(JSONObject arguments) {
        String query = arguments.optString("query", "").trim();
        if (query.isEmpty()) return AiToolResult.error("query 不能为空");
        int count = arguments.optInt("count", 5);
        if (count < 1) count = 5;
        if (count > MAX_RESULTS) count = MAX_RESULTS;

        String lastFailure = null;
        String[] engines = {BING, DDG_LITE, DDG_HTML};
        for (String base : engines) {
            try {
                String html = fetch(base + encode(query) + (base == BING ? "&setlang=zh-CN&count=" + count : ""));
                String text = base == BING ? parseBing(html, count) : extract(html, count);
                if (text != null && !text.isEmpty()) {
                    return AiToolResult.ok("搜索：" + query + "\n" + text);
                }
                lastFailure = "没有解析到搜索结果";
            } catch (IOException | RuntimeException ex) {
                lastFailure = ex.getMessage();
            }
        }
        return AiToolResult.error("联网搜索失败：" + (lastFailure == null ? "未知错误" : lastFailure));
    }

    private static String fetch(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36");
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (in == null) throw new IOException("HTTP " + code);
            byte[] body = readAll(in);
            if (code >= 400) throw new IOException("HTTP " + code);
            return new String(body, "UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static String encode(String raw) {
        try {
            return URLEncoder.encode(raw, "UTF-8");
        } catch (java.io.UnsupportedEncodingException ex) {
            return raw;
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        in.close();
        return out.toByteArray();
    }

    /** Bing layout: the result anchor wraps an h2 title, snippet sits in a caption paragraph. */
    private static String parseBing(String html, int limit) {
        StringBuilder out = new StringBuilder();
        int found = 0;
        int cursor = 0;
        while (found < limit) {
            int block = html.indexOf("class=\"b_algo\"", cursor);
            if (block < 0) break;
            int blockEnd = html.indexOf("class=\"b_algo\"", block + 16);
            if (blockEnd < 0) blockEnd = Math.min(html.length(), block + 5000);
            String chunk = html.substring(block, blockEnd);
            cursor = blockEnd;

            int h2 = chunk.indexOf("<h2");
            int h2Close = h2 < 0 ? -1 : chunk.indexOf("</h2>", h2);
            if (h2 < 0 || h2Close < 0) continue;
            int h2TagEnd = chunk.indexOf('>', h2);
            String title = strip(chunk.substring(h2TagEnd + 1, h2Close));

            int anchor = chunk.lastIndexOf("<a", h2);
            String href = anchor < 0 ? null : attribute(chunk.substring(anchor, chunk.indexOf('>', anchor)), "href");

            String snippet = "";
            int p = chunk.indexOf("class=\"b_lineclamp");
            if (p >= 0) {
                int open = chunk.lastIndexOf('<', p);
                int tagEnd = chunk.indexOf('>', p);
                int close = chunk.indexOf("</p>", tagEnd);
                if (open >= 0 && tagEnd > 0 && close > tagEnd) {
                    snippet = strip(chunk.substring(tagEnd + 1, close));
                }
            }

            if (href != null && title != null && !title.isEmpty()) {
                found++;
                out.append(found).append(". ").append(title).append('\n');
                out.append("   ").append(href).append('\n');
                if (!snippet.isEmpty()) out.append("   ").append(snippet).append('\n');
            }
        }
        return out.toString().trim();
    }

    /** Pulls result links and their snippet text out of the plain-HTML result page. */
    private static String extract(String html, int limit) {
        StringBuilder out = new StringBuilder();
        int found = 0;
        int cursor = 0;
        while (found < limit) {
            int linkStart = html.indexOf("result-link", cursor);
            int anchorAlt = html.indexOf("result__a", cursor);
            if (linkStart < 0 && anchorAlt < 0) break;
            int marker = linkStart < 0 ? anchorAlt : anchorAlt < 0 ? linkStart : Math.min(linkStart, anchorAlt);

            int tagStart = html.lastIndexOf("<a", marker);
            if (tagStart < 0) break;
            int tagEnd = html.indexOf('>', marker);
            if (tagEnd < 0) break;
            String tag = html.substring(tagStart, tagEnd);
            int close = html.indexOf("</a>", tagEnd);
            if (close < 0) break;
            String title = strip(html.substring(tagEnd + 1, close));
            String href = attribute(tag, "href");

            int snippetStart = html.indexOf("result-snippet", close);
            int snippetAlt = html.indexOf("result__snippet", close);
            if (snippetStart < 0) snippetStart = snippetAlt;
            else if (snippetAlt >= 0) snippetStart = Math.min(snippetStart, snippetAlt);
            String snippet = "";
            if (snippetStart >= 0) {
                int snTagEnd = html.indexOf('>', snippetStart);
                int snClose = html.indexOf("</", snTagEnd);
                if (snTagEnd > 0 && snClose > snTagEnd) {
                    snippet = strip(html.substring(snTagEnd + 1, snClose));
                } else {
                    snippet = strip(html.substring(snippetStart, Math.min(html.length(), snippetStart + 400)));
                }
            }

            if (href != null && !href.isEmpty() && !title.isEmpty()) {
                if (href.startsWith("//duckduckgo.com/l/?uddg=")) {
                    String encoded = href.substring(href.indexOf("uddg=") + 5);
                    int amp = encoded.indexOf('&');
                    if (amp >= 0) encoded = encoded.substring(0, amp);
                    try {
                        href = java.net.URLDecoder.decode(encoded, "UTF-8");
                    } catch (Exception ignored) {
                        // keep the raw link
                    }
                }
                found++;
                out.append(found).append(". ").append(title).append('\n');
                out.append("   ").append(href).append('\n');
                if (!snippet.isEmpty()) out.append("   ").append(snippet).append('\n');
            }
            cursor = Math.max(close, snippetStart >= 0 ? snippetStart : close) + 1;
        }
        return out.toString().trim();
    }

    private static String attribute(String tag, String name) {
        int at = tag.indexOf(name + "=");
        if (at < 0) return null;
        int i = at + name.length() + 1;
        if (i >= tag.length()) return null;
        char quote = tag.charAt(i);
        int end;
        if (quote == '"' || quote == '\'') {
            end = tag.indexOf(quote, i + 1);
            if (end < 0) return null;
            return tag.substring(i + 1, end);
        }
        end = tag.indexOf(' ', i);
        if (end < 0) end = tag.length();
        return tag.substring(i, end);
    }

    /** Drops tags and decodes the handful of entities search pages actually emit. */
    private static String strip(String html) {
        if (html == null) return "";
        StringBuilder out = new StringBuilder(html.length());
        boolean inTag = false;
        for (int i = 0; i < html.length(); i++) {
            char ch = html.charAt(i);
            if (ch == '<') inTag = true;
            else if (ch == '>') inTag = false;
            else if (!inTag) out.append(ch);
        }
        String text = out.toString()
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#x27;", "'")
                .replace("&#39;", "'");
        return text.replaceAll("\\s+", " ").trim();
    }
}
