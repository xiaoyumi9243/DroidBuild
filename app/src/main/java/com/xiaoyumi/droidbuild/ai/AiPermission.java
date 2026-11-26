package com.xiaoyumi.droidbuild.ai;

import java.io.File;

/**
 * Permission level for tool actions inside a project (the AI workspace).
 * Mirrors the desktop module's PermissionMode:
 * read-only = nothing is written, workspace-write = writes confined to the project,
 * full = no confinement (paths outside the project are allowed too).
 */
public enum AiPermission {

    READ_ONLY("read-only", "仅可查看"),
    WORKSPACE_WRITE("workspace-write", "工作区内修改"),
    FULL("full", "完全权限");

    private final String key;
    private final String label;

    AiPermission(String key, String label) {
        this.key = key;
        this.label = label;
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    public static AiPermission fromKey(String key) {
        if (key != null) {
            for (AiPermission m : values()) {
                if (m.key.equalsIgnoreCase(key) || m.name().equalsIgnoreCase(key)) return m;
            }
        }
        return WORKSPACE_WRITE;
    }

    /** Android runs everything inside the app's private directory, so this is the floor. */
    public static AiPermission defaultMode() {
        return WORKSPACE_WRITE;
    }

    public static AiPermission from(String key, AiPermission fallback) {
        if (key == null || key.isEmpty()) return fallback;
        return fromKey(key);
    }

    static boolean isInside(File root, File target) {
        if (root == null) return false;
        String rootPath = root.getAbsolutePath();
        String targetPath = target.getAbsolutePath();
        return targetPath.equals(rootPath) || targetPath.startsWith(rootPath + File.separator);
    }
}
