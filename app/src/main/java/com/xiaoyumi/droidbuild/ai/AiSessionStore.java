package com.xiaoyumi.droidbuild.ai;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Persists conversations on disk, following the desktop module's SessionStore layout:
 * one directory per session holding a JSONL log (one message per line), plus an
 * {@code index.json} catalogue of metadata. Writes go through a temp file and a
 * rename so a killed process cannot leave a half-written log.
 *
 * The system message is never stored; the agent re-seeds it on every load.
 */
public final class AiSessionStore {

    private final File root;
    private final File indexFile;

    public AiSessionStore(File root) {
        this.root = root;
        this.indexFile = new File(root, "index.json");
    }

    /** A fresh conversation id. */
    public static String newId() {
        return "s" + Long.toHexString(System.currentTimeMillis())
                + Integer.toHexString(java.util.concurrent.ThreadLocalRandom.current().nextInt(0x1000, 0xffff));
    }

    /** Sessions belonging to one workspace (project), newest first. */
    public synchronized List<AiSessionMeta> listForWorkspace(String workspacePath) {
        List<AiSessionMeta> out = new ArrayList<>();
        for (AiSessionMeta m : list()) {
            if (workspacePath != null && workspacePath.equals(m.workspaceId)) out.add(m);
        }
        return out;
    }

    /** Kept for callers that want one stable session per project. */
    public static String idForWorkspace(String workspacePath) {
        String normalized = workspacePath == null ? "" : workspacePath;
        return "p" + Integer.toHexString(normalized.hashCode());
    }

    public synchronized List<AiSessionMeta> list() {
        List<AiSessionMeta> out = new ArrayList<>();
        if (!indexFile.exists()) return out;
        try {
            String raw = readFile(indexFile);
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                out.add(new AiSessionMeta(
                        id,
                        o.optString("title", ""),
                        o.optString("workspaceId", ""),
                        o.optLong("createdAt", 0L),
                        o.optLong("updatedAt", 0L)));
            }
        } catch (IOException | JSONException ex) {
            return new ArrayList<>();
        }
        Collections.sort(out, Comparator.comparingLong((AiSessionMeta m) -> m.updatedAt).reversed());
        return out;
    }

    /** All non-system messages of one session; a corrupt tail keeps whatever decoded. */
    /** Line cache so a windowed read does not re-read and re-split a large transcript. */
    private static final class LineCache {
        final long modified;
        final List<String> lines;

        LineCache(long modified, List<String> lines) {
            this.modified = modified;
            this.lines = lines;
        }
    }

    private final java.util.Map<String, LineCache> lineCache = new java.util.HashMap<>();
    /**
     * Version of the newest snapshot already written for each session. Streaming saves are
     * fired from several places (page, progress throttle, dispose, completion). A late write
     * carrying an older snapshot must never overwrite a newer one.
     */
    private final java.util.Map<String, Long> appliedVersion = new java.util.HashMap<>();

    /** Total number of stored messages (excluding the system prompt). */
    public synchronized int count(String id) {
        return linesOf(id).size();
    }

    /** Last [max] messages, parsed only — the UI never has to decode the whole transcript. */
    public synchronized List<AiMessage> loadSuffix(String id, int max) {
        List<String> lines = linesOf(id);
        int start = Math.max(0, lines.size() - Math.max(0, max));
        return decodeRange(lines, start, lines.size());
    }

    /** A chunk of messages that ends [offsetFromEnd] messages before the transcript end. */
    public synchronized List<AiMessage> loadOlder(String id, int offsetFromEnd, int max) {
        List<String> lines = linesOf(id);
        int end = Math.max(0, lines.size() - Math.max(0, offsetFromEnd));
        int start = Math.max(0, end - Math.max(0, max));
        return decodeRange(lines, start, end);
    }

    private List<String> linesOf(String id) {
        File file = new File(sessionDir(id), "session.jsonl");
        if (!file.exists()) return new ArrayList<>();
        long modified = file.lastModified();
        LineCache cached = lineCache.get(id);
        if (cached != null && cached.modified == modified) return cached.lines;
        List<String> lines = new ArrayList<>();
        try {
            String raw = readFile(file);
            for (String line : raw.split("\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) lines.add(trimmed);
            }
        } catch (IOException | RuntimeException ex) {
            return lines;
        }
        lineCache.put(id, new LineCache(modified, lines));
        return lines;
    }

    private List<AiMessage> decodeRange(List<String> lines, int start, int end) {
        List<AiMessage> messages = new ArrayList<>();
        for (int i = start; i < end; i++) {
            try {
                AiMessage message = decode(AiJson.parseObject(lines.get(i))); 
                if (message != null && !AiMessage.SYSTEM.equals(message.role)) messages.add(message);
            } catch (RuntimeException ignored) {
                // a corrupt line must not break the rest of the window
            }
        }
        return messages;
    }

    public synchronized List<AiMessage> load(String id) {
        List<AiMessage> messages = new ArrayList<>();
        File file = new File(sessionDir(id), "session.jsonl");
        if (!file.exists()) return messages;
        try {
            String raw = readFile(file);
            for (String line : raw.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                AiMessage message = decode(AiJson.parseObject(trimmed));
                if (message != null && !AiMessage.SYSTEM.equals(message.role)) messages.add(message);
            }
        } catch (IOException | RuntimeException ex) {
            return messages;
        }
        return messages;
    }

    public void save(String id, String title, String workspaceId, List<AiMessage> messages) {
        save(id, title, workspaceId, messages, 0L);
    }

    /**
     * Writes the whole transcript atomically. [version] is a monotonically increasing
     * snapshot stamp (System.nanoTime); a snapshot older than the one already applied is
     * dropped, so a write queued before a rotation can never resurrect stale content.
     */
    public synchronized void save(
            String id, String title, String workspaceId, List<AiMessage> messages, long version) {
        long applied = appliedVersion.getOrDefault(id, 0L);
        if (version > 0 && applied > 0 && version < applied) return;
        try {
            File dir = sessionDir(id);
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IOException("无法创建会话目录：" + dir);
            }
            StringBuilder jsonl = new StringBuilder();
            for (AiMessage m : messages) {
                if (AiMessage.SYSTEM.equals(m.role)) continue;
                jsonl.append(encode(m).toString()).append('\n');
            }
            writeAtomic(new File(dir, "session.jsonl"), jsonl.toString());
            if (version > 0) appliedVersion.put(id, Math.max(applied, version));
            lineCache.remove(id);
            upsertIndex(id, title, workspaceId);
        } catch (IOException ex) {
            throw new RuntimeException("保存会话失败：" + ex.getMessage(), ex);
        }
    }

    /** Counters of one conversation (turns, steps, tokens); absent reads as zeros. */
    public synchronized AiUsage loadUsage(String id) {
        File file = new File(sessionDir(id), "usage.json");
        if (!file.exists()) return new AiUsage();
        try {
            return AiUsage.fromJson(AiJson.parseObject(readFile(file)));
        } catch (IOException | RuntimeException ex) {
            return new AiUsage();
        }
    }

    public synchronized void saveUsage(String id, AiUsage usage) {
        try {
            File dir = sessionDir(id);
            if (!dir.exists()) dir.mkdirs();
            writeAtomic(new File(dir, "usage.json"), usage.toJson().toString());
        } catch (IOException ignored) {
            // counters are advisory; losing them must not break the conversation
        }
    }

    /** Updates the title in index.json without rewriting the transcript. */
    public synchronized void rename(String id, String title) {
        try {
            List<AiSessionMeta> metas = list();
            for (AiSessionMeta meta : metas) {
                if (id.equals(meta.id)) {
                    meta.title = title;
                    writeIndex(metas);
                    return;
                }
            }
        } catch (IOException ignored) {
            // the title is cosmetic; a failure must not disturb the conversation
        }
    }

    public synchronized void delete(String id) {
        lineCache.remove(id);
        File dir = sessionDir(id);
        if (dir.exists()) deleteTree(dir);
        List<AiSessionMeta> metas = list();
        metas.removeIf(m -> id.equals(m.id));
        try {
            writeIndex(metas);
        } catch (IOException ignored) {
            // catalogue will be rebuilt on the next save
        }
    }

    /** Deletes every conversation that belongs to [workspacePath]; returns the count. */
    public synchronized int deleteForWorkspace(String workspacePath) {
        int removed = 0;
        for (AiSessionMeta m : list()) {
            if (workspacePath != null && workspacePath.equals(m.workspaceId)) {
                delete(m.id);
                removed++;
            }
        }
        return removed;
    }

    // ------------------------------------------------------------------ index

    private void upsertIndex(String id, String title, String workspaceId) throws IOException {
        List<AiSessionMeta> metas = list();
        long now = System.currentTimeMillis();
        AiSessionMeta existing = null;
        for (AiSessionMeta m : metas) {
            if (id.equals(m.id)) {
                existing = m;
                break;
            }
        }
        if (existing == null) {
            metas.add(new AiSessionMeta(id, title, workspaceId, now, now));
        } else {
            existing.title = title;
            existing.workspaceId = workspaceId;
            existing.updatedAt = now;
        }
        writeIndex(metas);
    }

    private void writeIndex(List<AiSessionMeta> metas) throws IOException {
        JSONArray arr = new JSONArray();
        for (AiSessionMeta m : metas) {
            arr.put(AiJson.obj(
                    "id", m.id,
                    "title", m.title,
                    "workspaceId", m.workspaceId == null ? "" : m.workspaceId,
                    "createdAt", m.createdAt,
                    "updatedAt", m.updatedAt));
        }
        writeAtomic(indexFile, arr.toString());
    }

    private File sessionDir(String id) {
        if (id == null || id.contains("..") || id.contains("/") || id.contains("\\")) {
            throw new IllegalArgumentException("非法会话 id");
        }
        return new File(root, id);
    }

    // ------------------------------------------------------------------ encoding

    private JSONObject encode(AiMessage m) {
        JSONObject o = AiJson.obj("role", m.role);
        switch (m.role) {
            case AiMessage.TOOL:
                AiJson.put(o, "toolCallId", m.toolCallId);
                AiJson.put(o, "text", m.toolResult);
                break;
            case AiMessage.ASSISTANT:
                AiJson.put(o, "text", m.text);
                if (!m.thinking.isEmpty()) AiJson.put(o, "thinking", m.thinking);
                if (!m.toolCalls.isEmpty()) {
                    JSONArray calls = new JSONArray();
                    for (AiMessage.ToolCall c : m.toolCalls) {
                        calls.put(AiJson.obj("id", c.id, "name", c.name, "arguments", c.arguments));
                    }
                    AiJson.put(o, "toolCalls", calls);
                }
                break;
            default:
                AiJson.put(o, "text", m.text);
                break;
        }
        return o;
    }

    private AiMessage decode(JSONObject o) {
        if (o == null) return null;
        String role = o.optString("role", "");
        if (role.isEmpty()) return null;
        AiMessage m = new AiMessage(role);
        switch (role) {
            case AiMessage.TOOL:
                m.toolCallId = o.optString("toolCallId", "");
                m.toolResult = o.optString("text", "");
                break;
            case AiMessage.ASSISTANT:
                m.text = o.optString("text", "");
                m.thinking = o.optString("thinking", "");
                JSONArray calls = o.optJSONArray("toolCalls");
                if (calls != null) {
                    for (int i = 0; i < calls.length(); i++) {
                        JSONObject c = calls.optJSONObject(i);
                        if (c == null) continue;
                        m.toolCalls.add(new AiMessage.ToolCall(
                                c.optString("id", ""),
                                c.optString("name", ""),
                                c.optString("arguments", "{}")));
                    }
                }
                break;
            default:
                m.text = o.optString("text", "");
                break;
        }
        return m;
    }

    // ------------------------------------------------------------------ io

    private static String readFile(File file) throws IOException {
        InputStream in = Files.newInputStream(file.toPath());
        try {
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
            return sb.toString();
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // nothing to do
            }
        }
    }

    /** Serialises every transcript/index write in the process, whichever store instance asks. */
    private static final Object WRITE_LOCK = new Object();

    private static void writeAtomic(File target, String content) throws IOException {
        synchronized (WRITE_LOCK) {
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            // A unique temp name per write: two writers sharing "session.jsonl.tmp" truncated
            // and interleaved each other's bytes, which produced the scrambled transcripts.
            File tmp = File.createTempFile(target.getName() + ".", ".tmp", parent);
            OutputStream out = Files.newOutputStream(tmp.toPath());
            try {
                out.write(content.getBytes(StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
            try {
                Files.move(tmp.toPath(), target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void deleteTree(File dir) {
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        dir.delete();
    }

    /** Path helper kept for callers that want per-session files. */
    static Path pathOf(File f) {
        return f.toPath();
    }
}
