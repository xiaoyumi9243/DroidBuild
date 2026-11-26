package com.xiaoyumi.droidbuild.ai;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.json.JSONObject;

/** write: create or fully replace a UTF-8 text file. */
public final class AiWriteFileTool implements AiTool {

    private final AiWorkspace workspace;

    public AiWriteFileTool(AiWorkspace workspace) {
        this.workspace = workspace;
    }

    @Override
    public String name() {
        return "write";
    }

    @Override
    public String description() {
        return "Create a new file or fully replace an existing one with the given UTF-8 content. "
                + "Parent directories are created automatically.";
    }

    @Override
    public JSONObject inputSchema() {
        return AiJson.obj(
                "type", "object",
                "properties", AiJson.obj(
                        "file_path", AiJson.obj("type", "string", "description", "文件路径（相对项目目录）"),
                        "content", AiJson.obj("type", "string", "description", "完整文件内容")
                ),
                "required", AiJson.arr("file_path", "content")
        );
    }

    @Override
    public AiToolResult execute(JSONObject arguments) {
        String rawPath = arguments.optString("file_path", "");
        if (rawPath.isEmpty()) return AiToolResult.error("file_path 不能为空");
        String content = arguments.optString("content", "");
        File file = workspace.resolve(rawPath);

        String denial = workspace.checkWrite(file);
        if (denial != null) return AiToolResult.error(denial);
        if (file.isDirectory()) return AiToolResult.error("目标是一个已存在的目录：" + file);

        boolean existed = file.exists();
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return AiToolResult.error("无法创建目录：" + parent);
        }
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            return AiToolResult.error("写入失败：" + ex.getMessage());
        }
        return AiToolResult.ok((existed ? "已更新" : "已创建") + " 文件 "
                + file.getAbsolutePath() + "（" + content.length() + " 字符）");
    }
}
