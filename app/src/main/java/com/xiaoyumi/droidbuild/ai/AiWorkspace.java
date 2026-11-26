package com.xiaoyumi.droidbuild.ai;

import java.io.File;
import java.io.IOException;

/**
 * The AI sandbox: one workspace directory (the project folder) plus containment checks.
 * Every tool path is anchored here, so relative paths always resolve inside the project.
 */
public final class AiWorkspace {

    private volatile File root;
    private volatile AiPermission mode = AiPermission.WORKSPACE_WRITE;

    public void setMode(AiPermission mode) {
        this.mode = mode == null ? AiPermission.WORKSPACE_WRITE : mode;
    }

    public AiPermission mode() {
        return mode;
    }

    public void setRoot(File root) {
        this.root = root == null ? null : canonical(root);
    }

    public File root() {
        return root;
    }

    /** Relative paths are anchored at the workspace; absolute ones are taken as-is. */
    public File resolve(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) value = ".";
        File f = new File(value);
        if (f.isAbsolute()) return canonical(f);
        File r = root;
        return canonical(r == null ? f : new File(r, value));
    }

    /** Null when the write is allowed, otherwise the denial text handed back to the model. */
    public String checkWrite(File target) {
        File r = root;
        if (r == null) {
            return "尚未绑定工作区，无法写入。";
        }
        if (mode == AiPermission.READ_ONLY) {
            return "当前权限为「仅可查看」，不允许写入任何文件。";
        }
        if (mode == AiPermission.WORKSPACE_WRITE && !inside(target)) {
            return "只能修改项目目录内的文件。\n目标：" + target + "\n工作区：" + r;
        }
        return null;
    }

    public boolean inside(File target) {
        File r = root;
        if (r == null) return false;
        String rootPath = path(r);
        String targetPath = path(target);
        return targetPath.equals(rootPath) || targetPath.startsWith(rootPath + File.separator);
    }

    private static String path(File f) {
        return canonical(f).getAbsolutePath();
    }

    private static File canonical(File f) {
        try {
            return f.getCanonicalFile();
        } catch (IOException ex) {
            return f.getAbsoluteFile();
        }
    }
}
