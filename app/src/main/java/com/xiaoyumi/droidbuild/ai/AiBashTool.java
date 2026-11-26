package com.xiaoyumi.droidbuild.ai;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.json.JSONObject;

/**
 * bash: run one command inside the workspace with the build environment's PATH.
 * The desktop module confined this with bubblewrap; here the process already runs in the
 * app's private directory, so containment is the workspace check on the working directory.
 */
public final class AiBashTool implements AiTool {

    private static final long DEFAULT_TIMEOUT_MS = 120_000L;
    private static final long MAX_TIMEOUT_MS = 600_000L;
    private static final int MAX_OUTPUT_CHARS = 25_000;

    private final AiWorkspace workspace;
    private final AiShell shell;

    public AiBashTool(AiWorkspace workspace, AiShell shell) {
        this.workspace = workspace;
        this.shell = shell;
    }

    @Override
    public String name() {
        return "bash";
    }

    @Override
    public String description() {
        return "Execute a shell command and return its stdout/stderr and exit code. "
                + "Each call runs in a fresh shell inside the project directory; use workdir instead of cd. "
                + "Long output is truncated to its tail.";
    }

    @Override
    public JSONObject inputSchema() {
        return AiJson.obj(
                "type", "object",
                "properties", AiJson.obj(
                        "description", AiJson.obj("type", "string", "description", "这条命令做什么"),
                        "command", AiJson.obj("type", "string", "description", "要执行的 shell 命令"),
                        "timeoutMs", AiJson.obj("type", "number", "description", "超时毫秒数（默认 120000）"),
                        "workdir", AiJson.obj("type", "string", "description", "工作目录（相对项目目录）")
                ),
                "required", AiJson.arr("description", "command")
        );
    }

    @Override
    public AiToolResult execute(JSONObject arguments) {
        if (workspace.mode() == AiPermission.READ_ONLY) {
            return AiToolResult.error("当前权限为「仅可查看」，不允许执行 shell 命令。");
        }
        String command = arguments.optString("command", "");
        if (command.trim().isEmpty()) return AiToolResult.error("command 不能为空");

        long timeout = arguments.optLong("timeoutMs", DEFAULT_TIMEOUT_MS);
        if (timeout <= 0) timeout = DEFAULT_TIMEOUT_MS;
        timeout = Math.min(timeout, MAX_TIMEOUT_MS);

        File workDir = shellWorkdir(arguments.optString("workdir", ""));
        if (workDir == null) return AiToolResult.error("工作区未绑定");
        if (!workDir.isDirectory()) return AiToolResult.error("workdir 不是目录：" + workDir);

        ProcessBuilder builder = shell.newShell(command, workDir);
        builder.environment().put("NO_COLOR", "1");
        builder.environment().put("TERM", "dumb");
        builder.environment().put("PAGER", "cat");

        Process process;
        try {
            process = builder.start();
        } catch (IOException ex) {
            return AiToolResult.error("无法启动 shell：" + ex.getMessage());
        }

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        Thread outReader = drain(process.getInputStream(), outBuf);
        Thread errReader = drain(process.getErrorStream(), errBuf);

        boolean finished;
        boolean timedOut = false;
        try {
            finished = process.waitFor(timeout, TimeUnit.MILLISECONDS);
            if (!finished) {
                timedOut = true;
                process.destroy();
                if (!process.waitFor(3, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    process.waitFor(3, TimeUnit.SECONDS);
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            return AiToolResult.error("命令被中断");
        }

        try {
            outReader.join(3000);
            errReader.join(3000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        int exitCode = finished ? process.exitValue() : -1;
        String stdout = truncate(outBuf.toString(StandardCharsets.UTF_8));
        String stderr = truncate(errBuf.toString(StandardCharsets.UTF_8));

        StringBuilder sb = new StringBuilder();
        sb.append("[exit code: ").append(exitCode)
                .append(timedOut ? " (超时 " + timeout + "ms)" : "").append("]\n");
        if (!stdout.isEmpty()) {
            sb.append("[stdout]\n").append(stdout);
            if (!stdout.endsWith("\n")) sb.append('\n');
        }
        if (!stderr.isEmpty()) {
            sb.append("[stderr]\n").append(stderr);
            if (!stderr.endsWith("\n")) sb.append('\n');
        }
        if (stdout.isEmpty() && stderr.isEmpty()) sb.append("(无输出)\n");
        return AiToolResult.ok(sb.toString());
    }

    private File shellWorkdir(String raw) {
        File root = workspace.root();
        if (raw == null || raw.trim().isEmpty()) return root;
        File dir = workspace.resolve(raw);
        return workspace.inside(dir) || root == null ? dir : root;
    }

    private static String truncate(String text) {
        if (text.length() <= MAX_OUTPUT_CHARS) return text;
        return "...[输出过长，只保留最后 " + MAX_OUTPUT_CHARS + " 字符]...\n"
                + text.substring(text.length() - MAX_OUTPUT_CHARS);
    }

    private static Thread drain(InputStream in, ByteArrayOutputStream target) {
        Thread t = new Thread(() -> {
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) target.write(buf, 0, n);
            } catch (IOException ignored) {
                // stream closed by timeout
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }
}
