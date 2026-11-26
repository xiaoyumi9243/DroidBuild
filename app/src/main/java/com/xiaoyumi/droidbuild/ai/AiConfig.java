package com.xiaoyumi.droidbuild.ai;

/**
 * Connection settings of the OpenAI-compatible chat endpoint used by the AI module.
 * Ported from the desktop module's AgentConfig, stripped of host-only fields.
 */
public final class AiConfig {

    public static final String PUBLIC_BASE_URL = "https://api.deepseek.com";
    public static final String DEFAULT_MODEL = "deepseek-chat";
    /** Models offered in the model menu. */
    public static final String[] AVAILABLE_MODELS = {"deepseek-chat", "deepseek-reasoner"};
    /** Reasoning levels offered in the menu: off | low | high | max. */
    public static final String[] REASONING_LEVELS = {"off", "low", "high", "max"};

    public String apiKey = "";
    public String baseUrl = PUBLIC_BASE_URL;
    public String model = DEFAULT_MODEL;
    public long maxTokens = 8192;
    /** null means "let the server decide". */
    public Double temperature = null;
    /** Extra system instructions appended for every conversation. */
    public String systemPrompt = "";
    /** Thinking blocks requested from the model. */
    public boolean thinkingEnabled = true;
    /** off | low | high | max — shown in the UI. */
    public String reasoningLevel = "high";
    /** Wire-level effort sent as reasoning_effort when thinking is enabled. */
    public String reasoningEffort = "high";

    /** Adds the text-only web search tool to the request's tool set. */
    public boolean webSearch = false;

    /** Per-tool switches from the skill manager; absent means enabled. */
    public final java.util.Map<String, Boolean> tools = new java.util.HashMap<>();

    public boolean toolEnabled(String name) {
        Boolean value = tools.get(name);
        return value == null || value;
    }

    public void setToolEnabled(String name, boolean on) {
        tools.put(name, on);
    }

    public void setReasoningLevel(String level) {
        String value = level == null || level.trim().isEmpty() ? "high" : level.trim().toLowerCase();
        boolean known = false;
        for (String candidate : REASONING_LEVELS) if (candidate.equals(value)) known = true;
        if (!known) value = "high";
        reasoningLevel = value;
        if ("off".equals(value)) {
            thinkingEnabled = false;
        } else {
            thinkingEnabled = true;
            reasoningEffort = value;
        }
    }

    public boolean hasKey() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }

    /** Resolve /chat/completions without duplicating a /v1 segment. */
    public String endpoint() {
        String base = (baseUrl == null ? PUBLIC_BASE_URL : baseUrl).trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String path = "";
        try {
            java.net.URI uri = java.net.URI.create(base);
            path = uri.getPath() == null ? "" : uri.getPath();
        } catch (IllegalArgumentException ignored) {
            // treat as a bare host
        }
        if (path.endsWith("/chat/completions")) return base;
        if (path.endsWith("/v1")) return base + "/chat/completions";
        return base + "/v1/chat/completions";
    }
}
