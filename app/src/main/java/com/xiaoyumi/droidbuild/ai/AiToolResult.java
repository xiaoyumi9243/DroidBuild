package com.xiaoyumi.droidbuild.ai;

/** Outcome of one tool call. */
public final class AiToolResult {

    public final String content;
    public final boolean error;

    private AiToolResult(String content, boolean error) {
        this.content = content == null ? "" : content;
        this.error = error;
    }

    public static AiToolResult ok(String content) {
        return new AiToolResult(content, false);
    }

    public static AiToolResult error(String content) {
        return new AiToolResult(content, true);
    }
}
