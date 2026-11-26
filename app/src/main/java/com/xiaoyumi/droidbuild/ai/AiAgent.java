package com.xiaoyumi.droidbuild.ai;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minimal ReAct agent, ported from the desktop module: request the model, run any tool
 * calls it asks for, append their results and repeat until it answers without tools.
 */
public final class AiAgent {

    private final AiConfig config;
    private final AiClient client;
    private final AiToolRegistry registry = new AiToolRegistry();
    private final AiWorkspace workspace = new AiWorkspace();
    private final List<AiMessage> history = new ArrayList<>();
    private final AiUsage usage = new AiUsage();
    private volatile AtomicBoolean currentCancel;

    public AiAgent(AiConfig config, AiShell shell, File workspaceRoot) {
        this(config, shell, workspaceRoot, AiPermission.defaultMode());
    }

    public AiAgent(AiConfig config, AiShell shell, File workspaceRoot, AiPermission mode) {
        this.config = config;
        this.client = new AiClient(config);
        workspace.setRoot(workspaceRoot);
        workspace.setMode(mode == null ? AiPermission.defaultMode() : mode);
        if (config.toolEnabled(AiToolCatalog.TIME)) registry.register(new AiTimeTool());
        if (shell != null && config.toolEnabled(AiToolCatalog.BASH)) {
            registry.register(new AiBashTool(workspace, shell));
        }
        if (config.toolEnabled(AiToolCatalog.READ)) registry.register(new AiReadFileTool(workspace));
        if (config.toolEnabled(AiToolCatalog.WRITE)) registry.register(new AiWriteFileTool(workspace));
        if (config.toolEnabled(AiToolCatalog.EDIT)) registry.register(new AiEditFileTool(workspace));
        if (config.toolEnabled(AiToolCatalog.LIST)) registry.register(new AiListDirTool(workspace));
        if (config.webSearch && config.toolEnabled(AiToolCatalog.WEB_SEARCH)) {
            registry.register(new AiWebSearchTool());
        }
    }

    public AiWorkspace workspace() {
        return workspace;
    }

    /** Applies the project's permission level to the workspace fence. */
    public void setPermission(AiPermission mode) {
        workspace.setMode(mode);
    }

    /** Start a fresh conversation with the given instructions plus the live workspace facts. */
    public synchronized void reset(String instructions) {
        history.clear();
        StringBuilder sb = new StringBuilder(instructions == null ? "" : instructions);
        if (!config.systemPrompt.isEmpty()) {
            sb.append("\n\n").append(config.systemPrompt);
        }
        File root = workspace.root();
        sb.append("\n\n当前工作区（项目目录）：").append(root == null ? "（未设置）" : root.getAbsolutePath());
        sb.append("\n所有文件路径都写相对路径，它们会被解析到工作区内。");
        history.add(AiMessage.system(sb.toString()));
    }

    public synchronized void cancel() {
        AtomicBoolean cancel = currentCancel;
        if (cancel != null) cancel.set(true);
    }

    /** Restore a persisted conversation: fresh system prompt plus the stored turns. */
    public synchronized void restore(String instructions, List<AiMessage> stored) {
        reset(instructions);
        if (stored != null) history.addAll(stored);
    }

    /** Size of the tool definitions that go into every request. */
    public synchronized int toolSchemaChars() {
        return registry.wireChars();
    }

    public synchronized AiUsage usage() {
        return usage;
    }

    public synchronized void setUsage(AiUsage stored) {
        if (stored == null) return;
        usage.rounds = stored.rounds;
        usage.steps = stored.steps;
        usage.promptTokens = stored.promptTokens;
        usage.completionTokens = stored.completionTokens;
        usage.cacheHitTokens = stored.cacheHitTokens;
        usage.cacheMissTokens = stored.cacheMissTokens;
        usage.cacheReadTokens = stored.cacheReadTokens;
    }

    /** Everything exchanged so far, including the seeded system message. */
    public synchronized List<AiMessage> snapshot() {
        return new ArrayList<>(history);
    }

    public synchronized boolean isRunning() {
        return currentCancel != null;
    }

    public String send(String userText, AiCallbacks callbacks) throws IOException {
        AtomicBoolean cancel = new AtomicBoolean(false);
        synchronized (this) {
            history.add(AiMessage.user(userText));
            usage.rounds++;
            currentCancel = cancel;
        }
        try {
            String lastText = "";
            int guard = 0;
            while (true) {
                if (cancel.get()) throw new IOException("已取消");
                if (++guard > 40) throw new IOException("工具调用轮次过多，已中止");
                AiClient.Reply reply = client.stream(history, registry, callbacks, cancel);
                usage.absorb(reply.usage);
                history.add(reply.message);
                lastText = reply.message.text;
                if (!reply.wantsTools()) return lastText;
                for (AiMessage.ToolCall call : reply.message.toolCalls) {
                    callbacks.onToolCall(call.name, call.id);
                    AiToolResult result = registry.dispatch(call.name, call.arguments);
                    usage.steps++;
                    history.add(AiMessage.tool(call.id, result.content));
                    callbacks.onToolResult(call.name, result.error, summarize(result.content));
                }
            }
        } finally {
            synchronized (this) {
                if (currentCancel == cancel) currentCancel = null;
            }
        }
    }

    private static String summarize(String content) {
        if (content == null) return "";
        String oneLine = content.replaceAll("\\s+", " ").trim();
        return oneLine.length() > 160 ? oneLine.substring(0, 160) + "…" : oneLine;
    }
}
