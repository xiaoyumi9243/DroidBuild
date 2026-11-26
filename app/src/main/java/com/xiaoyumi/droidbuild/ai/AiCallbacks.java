package com.xiaoyumi.droidbuild.ai;

/** Streaming callbacks so the UI can render tokens while the request is in flight. */
public interface AiCallbacks {

    default void onText(String delta) {}

    default void onThinking(String delta) {}

    default void onToolCall(String name, String id) {}

    default void onToolResult(String name, boolean error, String summary) {}

    /** Model request failed (non-2xx, transport, malformed stream). */
    default void onError(String message) {}
}
