package com.xiaoyumi.droidbuild.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Streaming client for the OpenAI-compatible Chat Completions API.
 * Ported from the desktop module's DeepSeekClient: {@code java.net.http} does not exist on
 * Android, so this build uses {@link HttpURLConnection} and parses the same SSE frames.
 */
public final class AiClient {

    private static final int CONNECT_TIMEOUT_MS = 20_000;
    private static final int READ_TIMEOUT_MS = 300_000;

    /** One model turn: text, optional thinking and any tool calls it asked for. */
    public static final class Reply {
        public final AiMessage message;
        public final String finishReason;
        public final org.json.JSONObject usage;

        Reply(AiMessage message, String finishReason, org.json.JSONObject usage) {
            this.message = message;
            this.finishReason = finishReason;
            this.usage = usage;
        }

        public boolean wantsTools() {
            return "tool_calls".equals(finishReason) || !message.toolCalls.isEmpty();
        }
    }

    private final AiConfig config;

    public AiClient(AiConfig config) {
        this.config = config;
    }

    public Reply stream(List<AiMessage> history, AiToolRegistry registry,
                        AiCallbacks callbacks, AtomicBoolean cancelled) throws IOException {
        if (!config.hasKey()) {
            throw new IOException("未配置 API Key");
        }
        String body = buildRequestBody(history, registry).toString();

        HttpURLConnection conn = (HttpURLConnection) new URL(config.endpoint()).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("Accept", "text/event-stream");
        conn.setRequestProperty("Authorization", "Bearer " + config.apiKey.trim());

        try (OutputStream out = conn.getOutputStream()) {
            out.write(body.getBytes(StandardCharsets.UTF_8));
            out.flush();
        }

        int status = conn.getResponseCode();
        if (status < 200 || status >= 300) {
            String error = readAllSafe(conn.getErrorStream());
            String message = parseErrorMessage(error);
            conn.disconnect();
            throw new IOException("HTTP " + status + "：" + (message == null ? error : message));
        }

        InputStream in = conn.getInputStream();
        Reply reply;
        try {
            reply = consumeSse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)),
                    callbacks, cancelled);
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // stream already dead
            }
            conn.disconnect();
        }
        return reply;
    }

    private JSONObject buildRequestBody(List<AiMessage> history, AiToolRegistry registry) {
        JSONArray messages = new JSONArray();
        for (AiMessage m : history) messages.put(wireMessage(m));

        JSONObject body = AiJson.obj(
                "model", config.model,
                "messages", messages,
                "stream", true,
                "stream_options", AiJson.obj("include_usage", true),
                "max_tokens", config.maxTokens,
                "temperature", config.temperature
        );
        // Thinking is requested exactly like the desktop client: a type flag plus an effort.
        AiJson.put(body, "thinking",
                AiJson.obj("type", config.thinkingEnabled ? "enabled" : "disabled"));
        if (config.thinkingEnabled) {
            AiJson.put(body, "reasoning_effort", config.reasoningEffort);
        }
        if (registry != null && !registry.isEmpty()) {
            AiJson.put(body, "tools", registry.wireTools());
            AiJson.put(body, "tool_choice", "auto");
        }
        return body;
    }

    private JSONObject wireMessage(AiMessage m) {
        JSONObject wire = new JSONObject();
        switch (m.role) {
            case AiMessage.SYSTEM:
                AiJson.put(wire, "role", "system");
                AiJson.put(wire, "content", m.text);
                break;
            case AiMessage.USER:
                AiJson.put(wire, "role", "user");
                AiJson.put(wire, "content", m.text);
                break;
            case AiMessage.TOOL:
                AiJson.put(wire, "role", "tool");
                AiJson.put(wire, "tool_call_id", m.toolCallId);
                AiJson.put(wire, "content", m.toolResult);
                break;
            default:
                AiJson.put(wire, "role", "assistant");
                AiJson.put(wire, "content", m.text == null ? "" : m.text);
                if (!m.toolCalls.isEmpty()) {
                    JSONArray calls = new JSONArray();
                    for (AiMessage.ToolCall c : m.toolCalls) {
                        calls.put(AiJson.obj(
                                "id", c.id,
                                "type", "function",
                                "function", AiJson.obj("name", c.name, "arguments", c.arguments)
                        ));
                    }
                    AiJson.put(wire, "tool_calls", calls);
                }
                break;
        }
        return wire;
    }

    // ------------------------------------------------------------------
    // SSE
    // ------------------------------------------------------------------

    private static final class ToolAcc {
        String id;
        String name;
        boolean callbackFired;
        final StringBuilder arguments = new StringBuilder();
    }

    private Reply consumeSse(BufferedReader reader, AiCallbacks callbacks,
                             AtomicBoolean cancelled) throws IOException {
        AiMessage assistant = AiMessage.assistant();
        TreeMap<Integer, ToolAcc> tools = new TreeMap<>();
        String finish = null;
        org.json.JSONObject usage = null;
        boolean sawChunk = false;

        String line;
        while ((line = reader.readLine()) != null) {
            if (cancelled.get()) throw new IOException("已取消");
            String trimmed = line.trim();
            if (!trimmed.startsWith("data:")) continue;
            String data = trimmed.substring(5).trim();
            if (data.isEmpty()) continue;
            if ("[DONE]".equals(data)) break;

            JSONObject chunk;
            try {
                chunk = new JSONObject(data);
            } catch (JSONException ex) {
                throw new IOException("SSE 返回了无法解析的内容");
            }
            sawChunk = true;
            if (chunk.optJSONObject("usage") != null) usage = chunk.optJSONObject("usage");

            JSONObject topError = chunk.optJSONObject("error");
            if (topError != null) {
                throw new IOException(topError.optString("message", "服务端返回错误"));
            }

            JSONArray choices = chunk.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject choice = choices.optJSONObject(0);
                if (choice != null) {
                    JSONObject delta = choice.optJSONObject("delta");
                    if (delta != null) {
                        // Android's org.json renders JSON null as the text "null"; guard it.
                        String content = delta.isNull("content") ? "" : delta.optString("content", "");
                        if (!content.isEmpty()) {
                            assistant.text += content;
                            callbacks.onText(content);
                        }
                        String reasoning = delta.isNull("reasoning_content")
                                ? "" : delta.optString("reasoning_content", "");
                        if (!reasoning.isEmpty()) {
                            assistant.thinking += reasoning;
                            callbacks.onThinking(reasoning);
                        }
                        JSONArray toolDeltas = delta.optJSONArray("tool_calls");
                        if (toolDeltas != null) {
                            for (int i = 0; i < toolDeltas.length(); i++) {
                                accumulateTool(toolDeltas.optJSONObject(i), tools, callbacks);
                            }
                        }
                    }
                    String fr = choice.optString("finish_reason", "");
                    if (!fr.isEmpty() && !"null".equals(fr)) finish = fr;
                }
            }
        }

        for (ToolAcc acc : tools.values()) {
            assistant.toolCalls.add(new AiMessage.ToolCall(
                    acc.id == null ? "call_" + System.identityHashCode(acc) : acc.id,
                    acc.name == null ? "" : acc.name,
                    acc.arguments.length() == 0 ? "{}" : acc.arguments.toString()));
        }

        if (!sawChunk) throw new IOException("模型没有返回任何内容");
        return new Reply(assistant, finish == null ? "stop" : finish, usage);
    }

    private void accumulateTool(JSONObject td, TreeMap<Integer, ToolAcc> tools,
                                AiCallbacks callbacks) {
        if (td == null) return;
        int index = td.optInt("index", 0);
        ToolAcc acc = tools.get(index);
        if (acc == null) {
            acc = new ToolAcc();
            tools.put(index, acc);
        }
        String id = td.optString("id", "");
        if (!id.isEmpty()) acc.id = id;
        JSONObject fn = td.optJSONObject("function");
        if (fn != null) {
            String name = fn.optString("name", "");
            if (!name.isEmpty()) acc.name = name;
            String args = fn.optString("arguments", "");
            if (!args.isEmpty()) acc.arguments.append(args);
        }
        if (!acc.callbackFired && acc.name != null && !acc.name.isEmpty()) {
            acc.callbackFired = true;
            callbacks.onToolCall(acc.name, acc.id == null ? "" : acc.id);
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private String parseErrorMessage(String text) {
        JSONObject m = AiJson.parseObject(text);
        if (m == null) return null;
        JSONObject err = m.optJSONObject("error");
        if (err == null) return null;
        String message = err.optString("message", "");
        return message.isEmpty() ? null : message;
    }

    private static String readAllSafe(InputStream in) {
        if (in == null) return "";
        try (InputStream input = in) {
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = input.read(buf)) > 0) {
                sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                if (sb.length() > 20_000) break;
            }
            return sb.toString();
        } catch (IOException ex) {
            return "无法读取错误响应";
        }
    }
}
