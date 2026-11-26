package com.xiaoyumi.droidbuild.ai;

import java.util.ArrayList;
import java.util.List;

/**
 * One chat message. The desktop module modelled Anthropic-style content blocks; this port
 * keeps the same semantics in a flatter shape (text, thinking, tool calls, tool result).
 */
public final class AiMessage {

    public static final String SYSTEM = "system";
    public static final String USER = "user";
    public static final String ASSISTANT = "assistant";
    public static final String TOOL = "tool";

    public final String role;
    public String text = "";
    public String thinking = "";
    public final List<ToolCall> toolCalls = new ArrayList<>();

    /** Only for role = tool. */
    public String toolCallId = "";
    public String toolResult = "";

    public AiMessage(String role) {
        this.role = role;
    }

    public static final class ToolCall {
        public final String id;
        public final String name;
        public final String arguments;

        public ToolCall(String id, String name, String arguments) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.arguments = arguments == null || arguments.isEmpty() ? "{}" : arguments;
        }
    }

    public static AiMessage system(String text) {
        AiMessage m = new AiMessage(SYSTEM);
        m.text = text == null ? "" : text;
        return m;
    }

    public static AiMessage user(String text) {
        AiMessage m = new AiMessage(USER);
        m.text = text == null ? "" : text;
        return m;
    }

    public static AiMessage assistant() {
        return new AiMessage(ASSISTANT);
    }

    public static AiMessage tool(String callId, String content) {
        AiMessage m = new AiMessage(TOOL);
        m.toolCallId = callId == null ? "" : callId;
        m.toolResult = content == null ? "" : content;
        return m;
    }
}
