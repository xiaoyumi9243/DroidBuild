package com.xiaoyumi.droidbuild.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Fixed built-in tool set, serialized as OpenAI function tools. */
public final class AiToolRegistry {

    private final Map<String, AiTool> tools = new LinkedHashMap<>();

    public void register(AiTool tool) {
        tools.put(tool.name(), tool);
    }

    public boolean isEmpty() {
        return tools.isEmpty();
    }

    public List<String> names() {
        return new ArrayList<>(tools.keySet());
    }

    /** Wire representation for the "tools" request field. */
    public JSONArray wireTools() {
        JSONArray list = new JSONArray();
        for (AiTool t : tools.values()) {
            list.put(AiJson.obj(
                    "type", "function",
                    "function", AiJson.obj(
                            "name", t.name(),
                            "description", t.description(),
                            "parameters", t.inputSchema()
                    )
            ));
        }
        return list;
    }

    /** Characters of the tool schema, used to estimate how much of the context it eats. */
    public int wireChars() {
        return wireTools().toString().length();
    }

    public AiToolResult dispatch(String name, String argumentsJson) {
        AiTool tool = tools.get(name);
        if (tool == null) {
            return AiToolResult.error("Unknown tool: " + name);
        }
        JSONObject args;
        try {
            args = argumentsJson == null || argumentsJson.trim().isEmpty()
                    ? new JSONObject()
                    : new JSONObject(argumentsJson);
        } catch (JSONException ex) {
            return AiToolResult.error("Tool arguments are not valid JSON: " + ex.getMessage());
        }
        try {
            return tool.execute(args);
        } catch (RuntimeException ex) {
            return AiToolResult.error("Tool execution failed: " + ex.getMessage());
        }
    }
}
