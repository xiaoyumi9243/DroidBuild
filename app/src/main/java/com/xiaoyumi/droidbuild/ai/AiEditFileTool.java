package com.xiaoyumi.droidbuild.ai;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.json.JSONObject;

/** edit: literal replacement, unique match required unless replace_all is set. */
public final class AiEditFileTool implements AiTool {

    private final AiWorkspace workspace;

    public AiEditFileTool(AiWorkspace workspace) {
        this.workspace = workspace;
    }

    @Override
    public String name() {
        return "edit";
    }

    @Override
    public String description() {
        return "Replace a literal string in a file. By default old_string must appear exactly once.";
    }

    @Override
    public JSONObject inputSchema() {
        return AiJson.obj(
                "type", "object",
                "properties", AiJson.obj(
                        "file_path", AiJson.obj("type", "string", "description", "文件路径（相对项目目录）"),
                        "old_string", AiJson.obj("type", "string", "description", "要被替换的原文"),
                        "new_string", AiJson.obj("type", "string", "description", "替换后的内容（空字符串表示删除）"),
                        "replace_all", AiJson.obj("type", "boolean", "description", "是否替换全部匹配（默认 false）")
                ),
                "required", AiJson.arr("file_path", "old_string", "new_string")
        );
    }

    @Override
    public AiToolResult execute(JSONObject arguments) {
        String rawPath = arguments.optString("file_path", "");
        if (rawPath.isEmpty()) return AiToolResult.error("file_path 不能为空");
        File file = workspace.resolve(rawPath);
        String denial = workspace.checkWrite(file);
        if (denial != null) return AiToolResult.error(denial);
        if (!file.exists()) return AiToolResult.error("文件不存在：" + file);
        if (file.isDirectory()) return AiToolResult.error("这是一个目录：" + file);

        String oldString = arguments.optString("old_string", "");
        String newString = arguments.optString("new_string", "");
        if (oldString.isEmpty()) {
            return AiToolResult.error("old_string 不能为空；要整体重写请用 write");
        }
        boolean replaceAll = arguments.optBoolean("replace_all", false);

        String original;
        try {
            original = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return AiToolResult.error("读取失败：" + ex.getMessage());
        }

        int first = original.indexOf(oldString);
        if (first < 0) {
            return AiToolResult.error("文件里找不到 old_string（必须逐字符一致，包括空白）");
        }
        if (!replaceAll) {
            int second = original.indexOf(oldString, first + oldString.length());
            if (second >= 0) {
                return AiToolResult.error("old_string 出现多次；请补充上下文或设置 replace_all=true");
            }
        }

        String updated = replaceAll
                ? original.replace(oldString, newString)
                : original.substring(0, first) + newString + original.substring(first + oldString.length());
        try {
            Files.write(file.toPath(), updated.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            return AiToolResult.error("写入失败：" + ex.getMessage());
        }
        return AiToolResult.ok("已修改 " + file.getAbsolutePath()
                + "（替换了 " + (replaceAll ? "全部匹配" : "一处") + "）");
    }
}
