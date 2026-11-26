package com.xiaoyumi.droidbuild.ai;

import android.content.Context;
import android.content.SharedPreferences;

/** Persists {@link AiConfig} in SharedPreferences (replaces the desktop JSON config file). */
public final class AiConfigStore {

    private static final String FILE = "droidbuild_ai";

    private final SharedPreferences sp;

    public AiConfigStore(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public AiConfig load() {
        AiConfig c = new AiConfig();
        c.apiKey = sp.getString("api_key", "");
        c.baseUrl = sp.getString("base_url", AiConfig.PUBLIC_BASE_URL);
        c.model = sp.getString("model", AiConfig.DEFAULT_MODEL);
        c.maxTokens = sp.getLong("max_tokens", 8192);
        String temp = sp.getString("temperature", null);
        if (temp != null) {
            try {
                c.temperature = Double.parseDouble(temp);
            } catch (NumberFormatException ignored) {
                c.temperature = null;
            }
        }
        c.systemPrompt = sp.getString("system_prompt", "");
        c.setReasoningLevel(sp.getString("reasoning_level", "high"));
        c.webSearch = sp.getBoolean("web_search", false);
        for (String id : AiToolCatalog.IDS) {
            c.tools.put(id, sp.getBoolean("tool:" + id, true));
        }
        // setReasoningLevel also restores thinkingEnabled / reasoningEffort consistently.
        return c;
    }

    /** Per-project permission level, keyed by the project path. */
    public AiPermission permissionFor(String projectPath) {
        String key = "perm:" + projectPath;
        return AiPermission.from(sp.getString(key, ""), AiPermission.defaultMode());
    }

    public void savePermission(String projectPath, AiPermission mode) {
        sp.edit().putString("perm:" + projectPath, mode.key()).apply();
    }

    public void save(AiConfig c) {
        sp.edit()
                .putString("api_key", c.apiKey)
                .putString("base_url", c.baseUrl)
                .putString("model", c.model)
                .putLong("max_tokens", c.maxTokens)
                .putString("temperature", c.temperature == null ? null : String.valueOf(c.temperature))
                .putString("system_prompt", c.systemPrompt)
                .putString("reasoning_level", c.reasoningLevel)
                .putBoolean("web_search", c.webSearch)
                .putBoolean("tool:read", c.toolEnabled("read"))
                .putBoolean("tool:write", c.toolEnabled("write"))
                .putBoolean("tool:edit", c.toolEnabled("edit"))
                .putBoolean("tool:list_directory", c.toolEnabled("list_directory"))
                .putBoolean("tool:bash", c.toolEnabled("bash"))
                .putBoolean("tool:get_current_time", c.toolEnabled("get_current_time"))
                .putBoolean("tool:web_search", c.toolEnabled("web_search"))
                .apply();
    }
}
