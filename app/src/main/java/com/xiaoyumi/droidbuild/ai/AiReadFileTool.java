package com.xiaoyumi.droidbuild.ai;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.json.JSONObject;

/** read: line-numbered file content with an optional window. */
public final class AiReadFileTool implements AiTool {

    private static final int DEFAULT_LIMIT = 2000;
    private static final int MAX_LINE_LENGTH = 2000;
    private static final int MAX_BYTES = 64_000;
    private static final long MAX_FILE_BYTES = 5_000_000L;

    private final AiWorkspace workspace;

    public AiReadFileTool(AiWorkspace workspace) {
        this.workspace = workspace;
    }

    @Override
    public String name() {
        return "read";
    }

    @Override
    public String description() {
        return "Read a UTF-8 text file and return line-numbered content. "
                + "Use offset (1-based) and limit to read a window.";
    }

    @Override
    public JSONObject inputSchema() {
        return AiJson.obj(
                "type", "object",
                "properties", AiJson.obj(
                        "file_path", AiJson.obj("type", "string", "description", "文件路径（相对项目目录）"),
                        "offset", AiJson.obj("type", "number", "description", "从第几行开始（默认 1）"),
                        "limit", AiJson.obj("type", "number", "description", "最多返回多少行")
                ),
                "required", AiJson.arr("file_path")
        );
    }

    @Override
    public AiToolResult execute(JSONObject arguments) {
        String rawPath = arguments.optString("file_path", "");
        if (rawPath.isEmpty()) return AiToolResult.error("file_path 不能为空");
        File file = workspace.resolve(rawPath);
        if (!file.exists()) return AiToolResult.error("文件不存在：" + file);
        if (file.isDirectory()) return AiToolResult.error("这是一个目录，不是文件：" + file);

        int offset = Math.max(1, arguments.optInt("offset", 1));
        int limit = Math.max(1, arguments.optInt("limit", DEFAULT_LIMIT));

        List<String> lines;
        try {
            if (file.length() > MAX_FILE_BYTES) {
                return AiToolResult.error("文件过大（" + file.length() + " 字节），请用 offset/limit 读取局部");
            }
            lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException ex) {
            return AiToolResult.error("读取失败：" + ex.getMessage());
        }

        StringBuilder sb = new StringBuilder();
        sb.append(file.getAbsolutePath()).append("  (").append(lines.size()).append(" 行)\n");
        int total = lines.size();
        int from = Math.min(offset - 1, total);
        int to = Math.min(total, from + limit);
        int emitted = 0;
        for (int i = from; i < to && sb.length() < MAX_BYTES; i++) {
            String line = lines.get(i);
            if (line.length() > MAX_LINE_LENGTH) {
                line = line.substring(0, MAX_LINE_LENGTH) + "…[已截断]";
            }
            sb.append(String.format("%6d\t", i + 1)).append(line).append('\n');
            emitted++;
        }
        if (to < total) {
            sb.append("… 还有 ").append(total - to).append(" 行（用 offset=")
                    .append(to + 1).append(" 继续）\n");
        }
        if (emitted == 0) sb.append("(offset 超出文件末尾)\n");
        return AiToolResult.ok(sb.toString());
    }
}
