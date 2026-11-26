package com.xiaoyumi.droidbuild.ai;

import org.json.JSONObject;

/** Running counters for one conversation: turns, tool steps and token usage. */
public final class AiUsage {

    public int rounds;
    public int steps;
    public long promptTokens;
    public long completionTokens;
    public long cacheHitTokens;
    public long cacheMissTokens;
    /** Cached prefix read (same source as hit on DeepSeek; kept separate for display). */
    public long cacheReadTokens;

    public long totalTokens() {
        return promptTokens + completionTokens;
    }

    public void add(AiUsage other) {
        if (other == null) return;
        rounds += other.rounds;
        steps += other.steps;
        promptTokens += other.promptTokens;
        completionTokens += other.completionTokens;
        cacheHitTokens += other.cacheHitTokens;
        cacheMissTokens += other.cacheMissTokens;
        cacheReadTokens += other.cacheReadTokens;
    }

    /** Reads the usage object of one API response (fields vary by provider). */
    public void absorb(JSONObject usage) {
        if (usage == null) return;
        long prompt = usage.optLong("prompt_tokens", 0L);
        long completion = usage.optLong("completion_tokens", 0L);
        long hit = usage.optLong("prompt_cache_hit_tokens", 0L);
        long miss = usage.optLong("prompt_cache_miss_tokens", 0L);
        // Providers that report a single cache figure put it under a different key.
        if (hit == 0L) hit = usage.optLong("cache_read_input_tokens", 0L);
        if (miss == 0L && prompt > 0) miss = Math.max(0L, prompt - hit);
        promptTokens += prompt;
        completionTokens += completion;
        cacheHitTokens += hit;
        cacheReadTokens += hit;
        cacheMissTokens += miss;
    }

    public JSONObject toJson() {
        return AiJson.obj(
                "rounds", rounds,
                "steps", steps,
                "promptTokens", promptTokens,
                "completionTokens", completionTokens,
                "cacheHitTokens", cacheHitTokens,
                "cacheMissTokens", cacheMissTokens,
                "cacheReadTokens", cacheReadTokens);
    }

    public static AiUsage fromJson(JSONObject o) {
        AiUsage u = new AiUsage();
        if (o == null) return u;
        u.rounds = o.optInt("rounds", 0);
        u.steps = o.optInt("steps", 0);
        u.promptTokens = o.optLong("promptTokens", 0L);
        u.completionTokens = o.optLong("completionTokens", 0L);
        u.cacheHitTokens = o.optLong("cacheHitTokens", 0L);
        u.cacheMissTokens = o.optLong("cacheMissTokens", 0L);
        u.cacheReadTokens = o.optLong("cacheReadTokens", 0L);
        return u;
    }
}
