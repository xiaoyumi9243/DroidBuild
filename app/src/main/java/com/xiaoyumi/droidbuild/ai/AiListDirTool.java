package com.xiaoyumi.droidbuild.ai;

import java.io.File;
import java.util.Arrays;

import org.json.JSONObject;

/** list_directory: entries with type and size. */
public final class AiListDirTool implements AiTool {

    private static final int MAX_ENTRIES = 500;

    private final AiWorkspace workspace;

    public AiListDirTool(AiWorkspace workspace) {
        this.workspace = workspace;
    }

    @Override
    public String name() {
        return "list_directory";
    }

    @Override
    public String description() {
        return "List the contents of a directory. Entries are marked with type and size.";
    }

    @Override
    public JSONObject inputSchema() {
        return AiJson.obj(
                "type", "object",
                "properties", AiJson.obj(
                        "path", AiJson.obj("type", "string", "description", "要列出的目录（相对项目目录）")
                ),
                "required", AiJson.arr("path")
        );
    }

    @Override
    public AiToolResult execute(JSONObject arguments) {
        String rawPath = arguments.optString("path", ".");
        if (rawPath.isEmpty()) rawPath = ".";
        File dir = workspace.resolve(rawPath);
        if (!dir.exists()) return AiToolResult.error("路径不存在：" + dir);
        if (!dir.isDirectory()) return AiToolResult.error("不是目录：" + dir);

        File[] entries = dir.listFiles();
        if (entries == null) return AiToolResult.error("无法列出目录：" + dir);
        Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        StringBuilder sb = new StringBuilder();
        sb.append(dir.getAbsolutePath()).append('\n');
        int count = 0;
        boolean truncated = false;
        for (File entry : entries) {
            if (count >= MAX_ENTRIES) {
                truncated = true;
                break;
            }
            if (entry.isDirectory()) {
                sb.append("  [dir]  ").append(entry.getName()).append('/');
            } else {
                sb.append("  [file] ").append(entry.getName())
                        .append("  (").append(entry.length()).append(" 字节)");
            }
            sb.append('\n');
            count++;
        }
        sb.append("共 ").append(count).append(" 项");
        if (truncated) sb.append("（已截断到 ").append(MAX_ENTRIES).append(" 项）");
        return AiToolResult.ok(sb.toString());
    }
}
