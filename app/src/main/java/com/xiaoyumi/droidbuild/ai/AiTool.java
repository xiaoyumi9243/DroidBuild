package com.xiaoyumi.droidbuild.ai;

/** A callable tool: name, description, JSON-Schema input and an executor. */
public interface AiTool {

    String name();

    String description();

    /** JSON-Schema object describing the arguments. */
    org.json.JSONObject inputSchema();

    /** Runs the tool. Never throws: failures are returned as error results. */
    AiToolResult execute(org.json.JSONObject arguments);
}
