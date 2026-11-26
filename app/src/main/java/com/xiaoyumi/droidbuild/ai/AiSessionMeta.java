package com.xiaoyumi.droidbuild.ai;

/** Metadata for one persisted AI conversation. */
public final class AiSessionMeta {

    public String id;
    public String title;
    /** Absolute project path the conversation belongs to. */
    public String workspaceId;
    public long createdAt;
    public long updatedAt;

    public AiSessionMeta() {
    }

    public AiSessionMeta(String id, String title, String workspaceId, long createdAt, long updatedAt) {
        this.id = id;
        this.title = title;
        this.workspaceId = workspaceId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }
}
