package com.xiaoyumi.droidbuild.ai;

/** Names of the built-in skills, shared by the agent and the skill manager UI. */
public final class AiToolCatalog {

    public static final String READ = "read";
    public static final String WRITE = "write";
    public static final String EDIT = "edit";
    public static final String LIST = "list_directory";
    public static final String BASH = "bash";
    public static final String TIME = "get_current_time";
    public static final String WEB_SEARCH = "web_search";

    public static final String[] IDS = {READ, WRITE, EDIT, LIST, BASH, TIME, WEB_SEARCH};

    private AiToolCatalog() {
    }
}
