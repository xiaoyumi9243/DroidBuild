package com.xiaoyumi.droidbuild.ai

import android.content.Context
import java.io.File

/**
 * Per-project conversation storage. A project (the AI workspace) may hold several
 * conversations; each one is a session in {@link AiSessionStore}, keyed by its project path.
 */
internal object AiChatSessions {

    /** Sessions live inside the active build environment, next to its projects. */
    private var rootOverride: File? = null

    /**
     * Points the store at <environment>/ai/sessions and moves older conversations that were
     * still sitting in the app-wide filesDir, so nothing is lost after the relocation.
     */
    fun configure(ctx: Context, envRoot: File) {
        val target = File(envRoot, "ai/sessions")
        val legacy = File(ctx.filesDir, "ai/sessions")
        if (legacy.absolutePath != target.absolutePath && legacy.isDirectory) {
            runCatching {
                if (!target.exists() || target.listFiles().isNullOrEmpty()) {
                    legacy.copyRecursively(target, overwrite = false)
                }
            }
        }
        target.mkdirs()
        rootOverride = target
    }

    private var storeRoot: File? = null
    private var storeInstance: AiSessionStore? = null

    /**
     * One store instance per root: its per-session lock and line cache must be shared by the
     * streaming writer, the page and the view model. Creating a store per call used to let two
     * writers race on the same temp file and shred the transcript.
     */
    @Synchronized
    fun store(ctx: Context): AiSessionStore {
        val root = rootOverride ?: File(ctx.filesDir, "ai/sessions")
        val cached = storeInstance
        if (cached != null && storeRoot == root) return cached
        val created = AiSessionStore(root)
        storeRoot = root
        storeInstance = created
        return created
    }

    fun sessions(ctx: Context, projectPath: String): List<AiSessionMeta> =
        store(ctx).listForWorkspace(projectPath)

    fun newest(ctx: Context, projectPath: String): AiSessionMeta? =
        sessions(ctx, projectPath).firstOrNull()

    /** Localised placeholder shown until the AI names the conversation. */
    fun placeholderTitle(ctx: Context): String = ctx.getString(com.xiaoyumi.droidbuild.R.string.ai_new_chat)

    /** Creates an empty conversation and registers it in the catalogue right away. */
    fun create(ctx: Context, projectPath: String, projectName: String, title: String = ""): AiSessionMeta {
        val id = AiSessionStore.newId()
        val now = System.currentTimeMillis()
        val label = title.ifBlank { placeholderTitle(ctx) }
        store(ctx).save(id, label, projectPath, emptyList())
        return AiSessionMeta(id, label, projectPath, now, now)
    }

    /** Rewrites only the catalogue entry, keeping the transcript untouched. */
    fun rename(ctx: Context, id: String, title: String) {
        runCatching { store(ctx).rename(id, title) }
    }

    /** Newest conversation of the project, or a fresh one when it has none yet. */
    fun ensure(ctx: Context, projectPath: String, projectName: String, title: String): AiSessionMeta =
        newest(ctx, projectPath) ?: create(ctx, projectPath, projectName, title)

    fun load(ctx: Context, id: String): List<AiMessage> = store(ctx).load(id)

    fun count(ctx: Context, id: String): Int = store(ctx).count(id)

    fun loadTail(ctx: Context, id: String, max: Int): List<AiMessage> =
        sanitize(store(ctx).loadSuffix(id, max))

    fun loadOlder(ctx: Context, id: String, offsetFromEnd: Int, max: Int): List<AiMessage> =
        sanitize(store(ctx).loadOlder(id, offsetFromEnd, max))

    fun loadUsage(ctx: Context, id: String): AiUsage = store(ctx).loadUsage(id)

    fun saveUsage(ctx: Context, id: String, usage: AiUsage) {
        runCatching { store(ctx).saveUsage(id, usage) }
    }

    fun save(
        ctx: Context,
        projectPath: String,
        title: String,
        id: String,
        messages: List<AiMessage>,
        version: Long = 0L,
    ) {
        runCatching { store(ctx).save(id, title, projectPath, messages, version) }
    }

    /**
     * Repairs the shapes a half-written or duplicated log can produce: consecutive identical
     * user turns, empty assistant shells and tool results with no matching call. It is applied
     * before writing and before handing history to the model, so old damaged transcripts stop
     * feeding the model scrambled turns.
     */
    fun sanitize(messages: List<AiMessage>): List<AiMessage> {
        val out = ArrayList<AiMessage>(messages.size)
        val pendingCalls = HashSet<String>()
        for (m in messages) {
            when (m.role) {
                AiMessage.USER -> {
                    val prev = out.lastOrNull()
                    if (prev != null && prev.role == AiMessage.USER && prev.text == m.text) continue
                    pendingCalls.clear()
                }
                AiMessage.ASSISTANT -> {
                    if (m.text.isEmpty() && m.toolCalls.isEmpty()) continue
                    val prev = out.lastOrNull()
                    if (prev != null && prev.role == AiMessage.ASSISTANT &&
                        prev.text == m.text && m.toolCalls.isEmpty() && prev.toolCalls.isEmpty()
                    ) continue
                    pendingCalls.clear()
                    for (c in m.toolCalls) pendingCalls.add(c.id)
                }
                AiMessage.TOOL -> {
                    if (m.toolCallId.isEmpty() || !pendingCalls.contains(m.toolCallId)) continue
                    pendingCalls.remove(m.toolCallId)
                }
            }
            out.add(m)
        }
        return out
    }

    // Only the newest run of a session may write. Rotating the screen or starting another
    // question while a cancelled run is still unwinding must not let the old reply commit
    // on top of the new turn.
    private val runTokens = HashMap<String, Long>()

    @Synchronized
    fun startRun(id: String): Long {
        val token = System.nanoTime()
        runTokens[id] = token
        return token
    }

    @Synchronized
    fun isCurrentRun(id: String, token: Long): Boolean = runTokens[id] == token

    @Synchronized
    fun clearRun(id: String, token: Long) {
        if (runTokens[id] == token) runTokens.remove(id)
    }

    fun delete(ctx: Context, id: String) {
        runCatching { store(ctx).delete(id) }
    }

    /** Drops all conversations of a project; called when the project folder is deleted. */
    fun deleteForProject(ctx: Context, projectPath: String): Int =
        runCatching { store(ctx).deleteForWorkspace(projectPath) }.getOrDefault(0)

    /** Appends a single question/answer pair without an agent round-trip (log analysis). */
    fun append(
        ctx: Context,
        projectPath: String,
        projectName: String,
        question: String,
        answer: String,
    ) {
        val session = ensure(ctx, projectPath, projectName, projectName)
        val messages = ArrayList(load(ctx, session.id))
        messages.add(AiMessage.user(question))
        val assistant = AiMessage.assistant()
        assistant.text = answer
        messages.add(assistant)
        save(ctx, projectPath, session.title, session.id, messages)
    }
}
