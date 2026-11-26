package com.xiaoyumi.droidbuild.ai

import com.xiaoyumi.droidbuild.ui.AppBasicAlertDialog

import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import android.content.ClipData
import android.net.Uri
import android.content.ClipboardManager
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.data.ProjectInfo
import com.xiaoyumi.droidbuild.ui.AppViewModel
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

/** DeepSeek's advertised context window; used as the denominator of the usage ring. */
private const val CONTEXT_WINDOW_TOKENS = 1_000_000.0
/** Rough size of the five tool schemas; the registry is only built while a run is active. */
private const val TOOL_SCHEMA_TOKENS = 900.0

/** How many stored messages are parsed/rendered at a time. */
private const val WINDOW = 40

/** Upper bound of the in-memory window; older chunks are dropped once the user scrolls away. */
private const val MAX_WINDOW = 200

/** Messages handed to the model as context, independent of what the list currently shows. */
private const val CONTEXT_MESSAGES = 200

/**
 * Full-screen project chat: conversations per project, a composer that carries the
 * permission / model / reasoning pickers, and a stats strip with context and token usage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(
    vm: AppViewModel,
    projectPath: String,
    projectName: String,
    onBack: () -> Unit,
    onSwitchProject: (String) -> Unit = {},
    onNewProject: () -> Unit = {},
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)

    // Conversations belong to the environment that owns this project.
    remember { AiChatSessions.configure(ctx, vm.envManager.root) }
    val store = remember { AiConfigStore(ctx) }
    var cfg by remember { mutableStateOf(store.load()) }
    var permission by remember { mutableStateOf(store.permissionFor(projectPath)) }

    val initialSessions = remember {
        AiChatSessions.sessions(ctx, projectPath)
            .ifEmpty { listOf(AiChatSessions.create(ctx, projectPath, projectName)) }
    }
    var sessions by remember { mutableStateOf(initialSessions) }
    var currentId by remember { mutableStateOf(initialSessions.first().id) }
    // Only a window of the transcript is parsed and rendered; the rest stays on disk.
    var messages by remember { mutableStateOf<List<AiMessage>>(emptyList()) }
    var totalMessages by remember { mutableStateOf(0) }
    var olderAbove by remember { mutableStateOf(0) }
    var tailTrimmed by remember { mutableStateOf(0) }
    var loadingOlder by remember { mutableStateOf(false) }
    var followBottom by remember { mutableStateOf(true) }
    // Paging stays off until the transcript has been positioned at its end; otherwise the
    // very first frame (index 0) would immediately pull chunk after chunk from the top.
    var pagingEnabled by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf(AiUsage()) }
    val turns = remember(messages) { buildTurns(messages) }

    var input by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf("") }
    // Live progress of the running reply: reasoning tokens and tool steps as they happen.
    var liveThinking by remember { mutableStateOf("") }
    var liveOps by remember { mutableStateOf<List<LiveOp>>(emptyList()) }
    // Full transcript as stored before the running turn, plus the turn's user message.
    // Streaming saves rewrite base + turn so older history is never truncated.
    var persistBase by remember { mutableStateOf<List<AiMessage>>(emptyList()) }
    var persistHistorySize by remember { mutableIntStateOf(0) }
    var runUserMessage by remember { mutableStateOf<AiMessage?>(null) }
    var running by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var agent by remember { mutableStateOf<AiAgent?>(null) }
    // The run that owns writes for this session; replaced whenever a newer run starts.
    var runToken by remember { mutableLongStateOf(0L) }
    // Session the current run belongs to. Switching conversations mid-reply must not write
    // the old turn into the newly opened session.
    var runSessionId by remember { mutableStateOf("") }
    var modelMenu by remember { mutableStateOf(false) }
    var permMenu by remember { mutableStateOf(false) }
    var sessionsMenu by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val projects by vm.projects.collectAsState()
    var contextCard by remember { mutableStateOf(false) }
    var tokenCard by remember { mutableStateOf(false) }
    var webSearch by remember { mutableStateOf(cfg.webSearch) }
    var sessionLoading by remember { mutableStateOf(true) }
    var scrollInstant by remember { mutableStateOf(true) }
    var switchTarget by remember { mutableStateOf<ProjectInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<AiSessionMeta?>(null) }
    var attachMenu by remember { mutableStateOf(false) }
    var copyState by remember { mutableStateOf<CopyProgress?>(null) }

    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    val listState = rememberLazyListState()

    fun refreshSessions() {
        sessions = AiChatSessions.sessions(ctx, projectPath)
    }

    // The agent only pushes the finished assistant message into its history, so a reply that
    // is still streaming exists solely in these buffers. They are persisted on a throttle
    // (and once more when leaving) so closing the page mid-reply does not lose the text.
    val progressScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    val runText = remember { StringBuilder() }
    val runThinking = remember { StringBuilder() }
    var lastProgressAt by remember { mutableLongStateOf(0L) }

    /** Messages produced by the running turn only (no restored history, no system prompt). */
    fun turnSnapshot(): List<AiMessage> {
        val base = agent?.snapshot()?.filter { it.role != AiMessage.SYSTEM }
            ?: (persistBase + listOfNotNull(runUserMessage))
        val turn = if (base.size > persistHistorySize) base.drop(persistHistorySize) else emptyList()
        val text = runText.toString()
        val thinking = runThinking.toString()
        val partial = AiMessage.assistant().apply {
            this.text = text
            this.thinking = thinking
        }
        if (turn.isNotEmpty()) {
            // The agent only records a finished assistant message, so the text streaming right
            // now still has to be appended on top of the stored turn steps.
            return if (turn.lastOrNull()?.role == AiMessage.ASSISTANT) turn else turn + partial
        }
        return listOfNotNull(runUserMessage) + listOf(partial)
    }

    fun persistProgress(force: Boolean) {
        if (!running) return
        val id = runSessionId.ifEmpty { currentId }
        if (runToken != 0L && !AiChatSessions.isCurrentRun(id, runToken)) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastProgressAt < 1200L) return
        lastProgressAt = now
        val turn = turnSnapshot()
        if (turn.isEmpty()) return
        val meta = sessions.firstOrNull { it.id == id }
        val title = meta?.title ?: AiChatSessions.placeholderTitle(ctx)
        val base = persistBase
        // Stamp the snapshot: a save queued before a rotation must not overwrite newer data.
        val version = System.nanoTime()
        progressScope.launch {
            runCatching {
                AiChatSessions.save(ctx, projectPath, title, id, base + turn, version)
            }
        }
    }

    fun openSession(id: String) {
        if (running) {
            persistProgress(true)
            agent?.cancel()
            running = false
        }
        currentId = id
        error = null
        sessionLoading = true
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { AiChatSessions.loadTail(ctx, id, WINDOW) }
            val counters = withContext(Dispatchers.IO) { AiChatSessions.loadUsage(ctx, id) }
            val total = withContext(Dispatchers.IO) { AiChatSessions.count(ctx, id) }
            messages = loaded
            totalMessages = total
            olderAbove = (total - loaded.size).coerceAtLeast(0)
            tailTrimmed = 0
            usage = counters
            scrollInstant = true
            followBottom = true
            pagingEnabled = false
            sessionLoading = false
        }
    }

    fun newChat() {
        if (running) return
        val meta = AiChatSessions.create(ctx, projectPath, projectName)
        refreshSessions()
        openSession(meta.id)
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || running) return
        if (!cfg.hasKey()) {
            error = s(R.string.ai_need_key)
            return
        }
        input = ""
        error = null
        running = true
        pending = ""
        liveThinking = ""
        liveOps = emptyList()
        persistBase = emptyList()
        persistHistorySize = 0
        runText.setLength(0)
        runThinking.setLength(0)
        lastProgressAt = 0L
        // Show the question immediately; it used to disappear until the whole reply finished.
        val optimisticUser = AiMessage.user(text)
        runUserMessage = optimisticUser
        messages = messages + optimisticUser
        totalMessages += 1

        val shell = AiShellProvider(vm.envManager, vm.envManager.environment(vm.envConfig.value))
        val ai = AiAgent(cfg, shell, File(projectPath), permission)
        // Tell the model what it can actually call this round; the user never sees this.
        val available = buildList {
            if (cfg.toolEnabled(AiToolCatalog.READ)) add("read")
            if (cfg.toolEnabled(AiToolCatalog.WRITE)) add("write")
            if (cfg.toolEnabled(AiToolCatalog.EDIT)) add("edit")
            if (cfg.toolEnabled(AiToolCatalog.LIST)) add("list_directory")
            if (cfg.toolEnabled(AiToolCatalog.BASH)) add("bash")
            if (cfg.toolEnabled(AiToolCatalog.TIME)) add("get_current_time")
            if (webSearch && cfg.toolEnabled(AiToolCatalog.WEB_SEARCH)) add("web_search")
        }
        val capabilityNote = buildString {
            append("[能力状态] 本轮真正可调用的工具只有：")
            append(if (available.isEmpty()) "无" else available.joinToString("、"))
            append("。")
            if (!webSearch) {
                append("联网搜索当前已关闭，web_search 不存在，不要尝试调用；")
                append("需要最新信息时直接说明无法联网。")
            }
            if (permission == AiPermission.READ_ONLY) {
                append("当前权限为仅可查看，禁止写文件与执行命令。")
            }
        }
        ai.setUsage(usage)
        agent = ai
        val sessionId = currentId
        runSessionId = sessionId
        runToken = AiChatSessions.startRun(sessionId)

        val buffer = StringBuilder()
        val callbacks = object : AiCallbacks {
            override fun onText(delta: String) {
                buffer.append(delta)
                runText.append(delta)
                main.post {
                    pending = buffer.toString()
                    persistProgress(false)
                }
            }

            override fun onThinking(delta: String) {
                runThinking.append(delta)
                val thinking = runThinking.toString()
                main.post {
                    liveThinking = thinking
                    persistProgress(false)
                }
            }

            override fun onToolCall(toolName: String, id: String) {
                main.post {
                    liveOps = liveOps + LiveOp(toolName)
                    persistProgress(false)
                }
            }

            override fun onToolResult(toolName: String, error: Boolean, summary: String) {
                main.post {
                    liveOps = liveOps.mapLastRunning(toolName, error)
                    persistProgress(false)
                }
            }

        }

        scope.launch {
            // Load the stored transcript once: the model still only gets a sliding context
            // window, but persistence always rewrites "everything before this turn + this turn",
            // so long conversations are never truncated by a streaming save.
            val prep = withContext(Dispatchers.IO) {
                // Read the full transcript, repair duplicated/scrambled shapes, then take the
                // context window from the repaired list. History and base therefore share the
                // same indices, so the turn boundary used below can never duplicate old turns.
                val all = AiChatSessions.sanitize(AiChatSessions.load(ctx, sessionId))
                all.takeLast(CONTEXT_MESSAGES) to all
            }
            persistHistorySize = prep.first.size
            persistBase = prep.second
            val result = withContext(Dispatchers.IO) {
                ai.restore(AiPrompts.PROJECT_SYSTEM + "\n\n" + capabilityNote, prep.first)
                runCatching { ai.send(text, callbacks) }
            }
            val snapshot = withContext(Dispatchers.IO) { ai.snapshot() }
            val counters = withContext(Dispatchers.IO) { ai.usage() }
            val allEarly = snapshot.filter { it.role != AiMessage.SYSTEM }
            val turn = if (allEarly.size > persistHistorySize) {
                allEarly.drop(persistHistorySize)
            } else {
                emptyList()
            }
            // A failed run keeps whatever was streamed; a successful one keeps the turn the
            // agent actually recorded (assistant text, tool calls and tool results).
            val persistedTurn = if (result.isSuccess && turn.isNotEmpty()) turn else turnSnapshot()
            val persisted = persistBase + persistedTurn
            val meta = sessions.firstOrNull { it.id == sessionId }
            val title = meta?.title ?: AiChatSessions.placeholderTitle(ctx)
            val commitVersion = System.nanoTime()
            val ownsSession = AiChatSessions.isCurrentRun(sessionId, runToken)
            withContext(Dispatchers.IO) {
                if (ownsSession) {
                    AiChatSessions.save(
                        ctx, projectPath, title, sessionId,
                        AiChatSessions.sanitize(persisted), commitVersion,
                    )
                    AiChatSessions.saveUsage(ctx, sessionId, counters)
                }
            }
            // The conversation is named by the model, not by the first user message.
            if (result.isSuccess) {
                val named = withContext(Dispatchers.IO) {
                    runCatching { requestTitle(cfg, snapshot) }.getOrNull()
                }
                if (!named.isNullOrBlank()) {
                    withContext(Dispatchers.IO) { AiChatSessions.rename(ctx, sessionId, named) }
                }
            }
            val tail = withContext(Dispatchers.IO) { AiChatSessions.loadTail(ctx, sessionId, WINDOW) }
            val total = withContext(Dispatchers.IO) { AiChatSessions.count(ctx, sessionId) }
            main.post {
                // The user may have switched conversations while this reply was unwinding;
                // never paint or reset the screen that now shows another session.
                if (currentId != sessionId) {
                    if (running) {
                        running = false
                        agent = null
                    }
                    return@post
                }
                if (AiChatSessions.isCurrentRun(sessionId, runToken)) {
                    AiChatSessions.clearRun(sessionId, runToken)
                }
                running = false
                agent = null
                messages = if (tail.isNotEmpty()) tail else persisted.takeLast(WINDOW)
                totalMessages = if (total > 0) total else persisted.size
                olderAbove = (totalMessages - messages.size).coerceAtLeast(0)
                tailTrimmed = 0
                followBottom = true
                usage = counters
                pending = ""
                liveThinking = ""
                liveOps = emptyList()
                runUserMessage = null
                result.onFailure {
                    error = it.message ?: s(R.string.ai_failed)
                }
                refreshSessions()
            }
        }
    }

    // Opens the system documents UI on our provider root in browsing mode (not a picker),
    // so files can be deleted or edited there.
    fun browseProvider() {
        val uri = android.provider.DocumentsContract.buildDocumentUri(
            "com.xiaoyumi.droidbuild.files", "root"
        )
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, android.provider.DocumentsContract.Document.MIME_TYPE_DIR)
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val activity = com.xiaoyumi.droidbuild.ui.findActivityOf(ctx)
        val ok = if (activity != null) {
            runCatching { activity.startActivity(intent) }.isSuccess
        } else {
            runCatching {
                ctx.applicationContext.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
        }
        if (!ok) error = s(R.string.saf_open_failed)
    }

    // Copy the picked document into the workspace, reporting progress, then ask the AI to read it.
    val attachLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) { displayNameOf(ctx, uri) }
            val size = withContext(Dispatchers.IO) { sizeOf(ctx, uri) }
            val dir = File(projectPath, ".ai_files").apply { mkdirs() }
            var target = File(dir, name)
            var index = 1
            while (target.exists()) {
                val dot = name.lastIndexOf('.')
                target = if (dot > 0) {
                    File(dir, "${name.take(dot)} ($index)${name.substring(dot)}")
                } else {
                    File(dir, "$name ($index)")
                }
                index++
            }
            copyState = CopyProgress(name, 0f, size)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { ins ->
                        target.outputStream().use { outs ->
                            val buffer = ByteArray(64 * 1024)
                            var copied = 0L
                            while (true) {
                                val read = ins.read(buffer)
                                if (read <= 0) break
                                outs.write(buffer, 0, read)
                                copied += read
                                val fraction = if (size > 0) (copied.toFloat() / size) else -1f
                                main.post { copyState = CopyProgress(name, fraction, size) }
                            }
                        }
                    } ?: error("无法打开所选文件")
                }
            }
            copyState = null
            if (ok.isFailure) {
                error = s(R.string.ai_attach_failed)
                return@launch
            }
            input = s(R.string.ai_attach_prompt, ".ai_files/" + target.name)
            send()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (running) {
                persistProgress(true)
                agent?.cancel()
            }
        }
    }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { AiChatSessions.loadTail(ctx, currentId, WINDOW) }
        val counters = withContext(Dispatchers.IO) { AiChatSessions.loadUsage(ctx, currentId) }
        val total = withContext(Dispatchers.IO) { AiChatSessions.count(ctx, currentId) }
        messages = loaded
        totalMessages = total
        olderAbove = (total - loaded.size).coerceAtLeast(0)
        tailTrimmed = 0
        usage = counters
        scrollInstant = true
        followBottom = true
        pagingEnabled = false
        sessionLoading = false

        // The build-log button queues its text here instead of opening a dialog.
        val queued = AiPending.takeLogAnalysis(projectPath)
        if (queued != null && !running && cfg.hasKey()) {
            input = AiPrompts.logTask(queued)
            send()
        }
    }

    LaunchedEffect(turns.size, pending, liveThinking, liveOps) {
        val streaming = running || pending.isNotEmpty() || liveThinking.isNotEmpty() ||
            liveOps.isNotEmpty()
        val target = turns.size + if (streaming) 1 else 0
        if (target <= 0) return@LaunchedEffect
        if (scrollInstant) {
            listState.scrollToItem(target - 1)
            scrollInstant = false
            pagingEnabled = true
        }
        if (followBottom) {
            // Place the newest item, then scroll by a large step: the list clamps at its end.
            // Scrolling to the item index alone top-aligns it, which is what made the transcript
            // crawl upwards while the reply was still growing.
            listState.scrollToItem(target - 1)
            repeat(3) { listState.scrollBy(1_000_000f) }
        }
    }

    // Windowed paging: older chunks are pulled in when the top comes into view, and the
    // tail is dropped again once it is far off-screen so memory stays bounded.
    LaunchedEffect(listState, currentId) {
        snapshotFlow {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            Triple(first, last, info.totalItemsCount)
        }.collect { (first, last, total) ->
            // While a reply is streaming the list must stay pinned to the newest output;
            // only a user's own scroll (idle state) decides whether we follow the bottom.
            if (!running) followBottom = total > 0 && last >= total - 2
            if (!pagingEnabled || sessionLoading || loadingOlder || total == 0) return@collect

            if (first <= 1 && olderAbove > 0) {
                loadingOlder = true
                val chunk = withContext(Dispatchers.IO) {
                    AiChatSessions.loadOlder(ctx, currentId, olderAbove, WINDOW)
                }
                if (chunk.isNotEmpty()) {
                    val kept = messages
                    val combined = chunk + kept
                    val drop = (combined.size - MAX_WINDOW).coerceAtLeast(0)
                    messages = if (drop > 0) combined.dropLast(drop) else combined
                    tailTrimmed += drop
                    olderAbove = (olderAbove - chunk.size).coerceAtLeast(0)
                    val shift = listState.firstVisibleItemIndex + chunk.size
                    listState.scrollToItem(shift.coerceAtLeast(0))
                }
                loadingOlder = false
            } else if (last >= total - 1 && tailTrimmed > 0) {
                loadingOlder = true
                val want = minOf(tailTrimmed, WINDOW)
                val chunk = withContext(Dispatchers.IO) {
                    AiChatSessions.loadOlder(ctx, currentId, tailTrimmed - want, want)
                }
                if (chunk.isNotEmpty()) {
                    messages = messages + chunk
                    tailTrimmed -= chunk.size
                }
                loadingOlder = false
            }
        }
    }

    // Context estimate: system prompt + tool schemas + the stored conversation.
    val systemTokens = ceil((AiPrompts.PROJECT_SYSTEM.length + 180) / 3.0)
    val messageTokens = ceil(
        messages.sumOf { m ->
            (m.text.length + m.toolResult.length +
                m.toolCalls.sumOf { it.arguments.length }) / 3.0
        }
    )
    val contextUsed = (systemTokens + TOOL_SCHEMA_TOKENS + messageTokens).coerceAtLeast(0.0)
    val contextPercent = (contextUsed / CONTEXT_WINDOW_TOKENS).coerceIn(0.0, 1.0)

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            WorkspaceDrawer(
                vm = vm,
                projects = projects,
                currentProjectName = projectName,
                currentSessions = sessions,
                currentId = currentId,
                onOpenSession = { meta ->
                    openSession(meta.id)
                    scope.launch { drawerState.close() }
                },
                // Deleting is irreversible, so the drawer only asks; the dialog performs it.
                onDeleteSession = { meta -> deleteTarget = meta },
                onNewChatHere = { newChat() },
                onPickProject = { project ->
                    if (project.name == projectName) {
                        scope.launch { drawerState.close() }
                    } else {
                        switchTarget = project
                    }
                },
                onNewChatInProject = { project ->
                    if (project.name == projectName) {
                        newChat()
                    } else {
                        AiChatSessions.create(ctx, project.path, project.name)
                        switchTarget = project
                    }
                },
                onNewProject = {
                    scope.launch { drawerState.close() }
                    onNewProject()
                },
            )
        },
    ) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AiSparkIcon(Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(projectName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                s(R.string.ai_chat),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, s(R.string.common_back))
                        }
                        TooltipIconButton(
                            s(R.string.ai_workspace),
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.size(40.dp),
                        ) { Icon(Icons.Filled.Menu, null, Modifier.size(22.dp)) }
                    }
                },
                actions = {
                    TooltipIconButton(
                        s(R.string.ai_new_chat),
                        enabled = !running,
                        onClick = { newChat() },
                    ) { Icon(Icons.Filled.Add, null) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            if (sessionLoading) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            } else if (messages.isEmpty() && pending.isEmpty() && !running) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AiSparkIcon(Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            s(R.string.ai_chat_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                    }
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        // Leave room for the scrollbar so bubbles never sit underneath it.
                        contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(turns) { index, turn ->
                            TurnBlock(
                                turn = turn,
                                showRepair = index == turns.lastIndex && turn.buildStatus == "FAILURE",
                                onRepair = {
                                    input = s(R.string.ai_fix_prompt)
                                    send()
                                },
                            )
                        }
                        if (running || pending.isNotEmpty() || liveThinking.isNotEmpty() ||
                            liveOps.isNotEmpty()) {
                            item {
                                StreamingBubble(
                                    text = pending,
                                    thinking = liveThinking,
                                    ops = liveOps,
                                )
                            }
                        }
                    }
                    // Drawn after the list and pinned to the right edge of the visible area.
                    ChatScrollbar(
                        state = listState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                    )
                }
            }

            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            // Composer card: input on its own line, controls underneath.
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)) {
                    OutlinedTextField(
                        input,
                        { input = it },
                        placeholder = { Text(s(R.string.ai_chat_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 5,
                        enabled = !running,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            disabledBorderColor = Color.Transparent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                        keyboardActions = KeyboardActions(),
                    )
                    Row(
                        Modifier.fillMaxWidth().height(36.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            IconButton(
                                onClick = { attachMenu = true },
                                enabled = !running,
                                modifier = Modifier.size(32.dp),
                            ) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) }
                            DropdownMenu(attachMenu, { attachMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(s(R.string.ai_browse_files)) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        attachMenu = false
                                        browseProvider()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s(R.string.ai_attach_file)) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.AttachFile, null, Modifier.size(18.dp))
                                    },
                                    onClick = {
                                        attachMenu = false
                                        attachLauncher.launch(arrayOf("*/*"))
                                    },
                                )
                            }
                        }
                        // The two pickers share the middle band; the send button keeps its slot.
                        Box(Modifier.weight(1f, fill = false)) {
                            TextButton(
                                onClick = { permMenu = true },
                                enabled = !running,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier.height(32.dp),
                            ) {
                                Icon(Icons.Filled.Shield, null, Modifier.size(14.dp))
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    permissionLabel(permission, ctx),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(12.dp))
                            }
                            DropdownMenu(permMenu, { permMenu = false }) {
                                AiPermission.values().forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(permissionLabel(mode, ctx))
                                                Text(
                                                    permissionHint(mode, ctx),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        },
                                        trailingIcon = {
                                            if (mode == permission) {
                                                Icon(Icons.Filled.Check, null, Modifier.size(16.dp))
                                            }
                                        },
                                        onClick = {
                                            permission = mode
                                            store.savePermission(projectPath, mode)
                                            permMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        TooltipIconButton(
                            s(R.string.ai_web_search),
                            onClick = {
                                webSearch = !webSearch
                                cfg.webSearch = webSearch
                                store.save(cfg)
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                Icons.Filled.Public,
                                null,
                                Modifier.size(16.dp),
                                tint = if (webSearch) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box(
                            Modifier.weight(1f, fill = false),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            TextButton(
                                onClick = { modelMenu = true },
                                enabled = !running,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier.height(32.dp),
                            ) {
                                Text(
                                    cfg.model,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    reasoningLabel(cfg.reasoningLevel, ctx),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(12.dp))
                            }
                            DropdownMenu(modelMenu, { modelMenu = false }) {
                                Text(
                                    s(R.string.ai_model),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                                AiConfig.AVAILABLE_MODELS.forEach { model ->
                                    DropdownMenuItem(
                                        text = { Text(model) },
                                        trailingIcon = {
                                            if (model == cfg.model) Icon(Icons.Filled.Check, null, Modifier.size(16.dp))
                                        },
                                        onClick = {
                                            cfg.model = model
                                            store.save(cfg)
                                            cfg = store.load()
                                            modelMenu = false
                                        },
                                    )
                                }
                                HorizontalDivider()
                                Text(
                                    s(R.string.ai_reasoning),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                )
                                AiConfig.REASONING_LEVELS.forEach { level ->
                                    DropdownMenuItem(
                                        text = { Text(reasoningLabel(level, ctx)) },
                                        trailingIcon = {
                                            if (level == cfg.reasoningLevel) {
                                                Icon(Icons.Filled.Check, null, Modifier.size(16.dp))
                                            }
                                        },
                                        onClick = {
                                            cfg.setReasoningLevel(level)
                                            store.save(cfg)
                                            cfg = store.load()
                                            modelMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        Spacer(Modifier.width(2.dp))
                        Box(Modifier.width(44.dp), contentAlignment = Alignment.CenterEnd) {
                            if (running) {
                                FilledIconButton(
                                    onClick = { agent?.cancel() },
                                    shape = CircleShape,
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(Icons.Filled.Stop, s(R.string.ai_stop),
                                        Modifier.size(14.dp))
                                }
                            } else {
                                FilledIconButton(
                                    onClick = { send() },
                                    enabled = input.isNotBlank(),
                                    shape = CircleShape,
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, s(R.string.ai_send),
                                        Modifier.size(16.dp))
                                }
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                }
            }

            // Stats strip: turns/steps, token usage, context ring.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        s(R.string.ai_rounds_steps, usage.rounds, usage.steps),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(16.dp))
                TextButton(
                    onClick = { tokenCard = true },
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text(
                        s(
                        R.string.ai_token_chip,
                        compactTokens(usage.totalTokens()),
                        compactTokens(usage.cacheHitTokens),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { contextCard = true },
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    ContextRing(contextPercent)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${(contextPercent * 100).coerceAtLeast(if (contextPercent > 0) 1.0 else 0.0).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    }

    switchTarget?.let { target ->
        AppBasicAlertDialog(onDismissRequest = { switchTarget = null }) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(20.dp).widthIn(min = 280.dp)) {
                    Text(s(R.string.ai_switch_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(s(R.string.ai_switch_desc, target.name),
                        style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { switchTarget = null }) { Text(s(R.string.common_cancel)) }
                        TextButton(onClick = {
                            switchTarget = null
                            scope.launch { drawerState.close() }
                            onSwitchProject(target.name)
                        }) { Text(s(R.string.ai_switch_confirm)) }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AppBasicAlertDialog(onDismissRequest = { deleteTarget = null }) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(20.dp).widthIn(min = 280.dp)) {
                    Text(s(R.string.ai_delete_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(s(R.string.ai_delete_desc, target.title),
                        style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { deleteTarget = null }) {
                            Text(s(R.string.common_cancel))
                        }
                        TextButton(onClick = {
                            deleteTarget = null
                            AiChatSessions.delete(ctx, target.id)
                            refreshSessions()
                            if (target.id == currentId) {
                                val remaining = AiChatSessions.sessions(ctx, projectPath)
                                sessions = remaining
                                if (remaining.isEmpty()) newChat()
                                else openSession(remaining.first().id)
                            }
                        }) {
                            Text(
                                s(R.string.common_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    copyState?.let { progress ->
        AppBasicAlertDialog(onDismissRequest = {}) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(20.dp).widthIn(min = 260.dp)) {
                    Text(s(R.string.ai_copying_file), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        progress.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
                    if (progress.size > 0 && progress.fraction >= 0f) {
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            s(R.string.ai_copying_percent, (progress.fraction * 100).toInt()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    if (contextCard) {
        ContextUsageDialog(
            usedTokens = contextUsed.toLong(),
            totalTokens = CONTEXT_WINDOW_TOKENS.toLong(),
            systemTokens = systemTokens.toLong(),
            toolTokens = TOOL_SCHEMA_TOKENS.toLong(),
            messageTokens = messageTokens.toLong(),
            onDismiss = { contextCard = false },
        )
    }
    if (tokenCard) {
        TokenUsageDialog(usage = usage, onDismiss = { tokenCard = false })
    }
}

/** Small progress ring used by the context chip. */
@Composable
private fun ContextRing(progress: Double) {
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(16.dp)) {
        val stroke = 2.5.dp.toPx()
        drawArc(
            color = track,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke),
        )
        drawArc(
            color = accent,
            startAngle = -90f,
            sweepAngle = (360 * progress).toFloat(),
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(width = stroke),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContextUsageDialog(
    usedTokens: Long,
    totalTokens: Long,
    systemTokens: Long,
    toolTokens: Long,
    messageTokens: Long,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val systemColor = Color(0xFF9E9E9E)
    val toolColor = Color(0xFF9C7BD6)
    val messageColor = Color(0xFF7EA6F0)
    val percent = (usedTokens.toDouble() / totalTokens * 100)

    AppBasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp).widthIn(min = 280.dp)) {
                Text(s(R.string.ai_context_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Text(
                    s(
                        R.string.ai_context_line,
                        formatNumber(usedTokens),
                        formatNumber(totalTokens),
                        String.format(Locale.getDefault(), "%.1f", percent),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                // Segmented bar: the three sources in proportion to the whole window.
                Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                    val radius = CornerRadius(size.height / 2, size.height / 2)
                    drawRoundRect(
                        color = Color(0x22808080),
                        size = Size(size.width, size.height),
                        cornerRadius = radius,
                    )
                    val widths = listOf(systemTokens, toolTokens, messageTokens)
                        .map { (it.toDouble() / totalTokens * size.width).toFloat() }
                    var x = 0f
                    val colors = listOf(systemColor, toolColor, messageColor)
                    widths.forEachIndexed { index, w ->
                        if (w > 0f) {
                            drawRoundRect(
                                color = colors[index],
                                topLeft = Offset(x, 0f),
                                size = Size(
                                    if (index == widths.lastIndex) (size.width - x) else w,
                                    size.height,
                                ),
                                cornerRadius = radius,
                            )
                            x += w
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                LegendRow(systemColor, s(R.string.ai_seg_system), systemTokens)
                LegendRow(toolColor, s(R.string.ai_seg_tools), toolTokens)
                LegendRow(messageColor, s(R.string.ai_seg_messages), messageTokens)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s(R.string.ai_close)) }
                }
            }
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, tokens: Long) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(10.dp)) {
            drawRoundRect(color = color, size = Size(size.width, size.height),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()))
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(
            "≈ " + formatNumber(tokens),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TokenUsageDialog(usage: AiUsage, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int): String = ctx.getString(id)
    AppBasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp).widthIn(min = 280.dp)) {
                Text(s(R.string.ai_token_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                TokenRow(s(R.string.ai_cache_hit), usage.cacheHitTokens)
                TokenRow(s(R.string.ai_cache_miss), usage.cacheMissTokens)
                TokenRow(s(R.string.ai_cache_read), usage.cacheReadTokens)
                TokenRow(s(R.string.ai_output_tokens), usage.completionTokens)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        s(R.string.ai_total_tokens),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        formatNumber(usage.totalTokens()),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s(R.string.ai_close)) }
                }
            }
        }
    }
}

@Composable
private fun TokenRow(label: String, value: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(
            formatNumber(value),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatNumber(value: Long): String =
    String.format(Locale.getDefault(), "%,d", value)

private fun compactTokens(value: Long): String = when {
    value >= 1_000_000 -> String.format(Locale.getDefault(), "%.1fM", value / 1_000_000.0)
    value >= 1_000 -> String.format(Locale.getDefault(), "%.1fk", value / 1_000.0)
    else -> value.toString()
}

private fun reasoningLabel(level: String, ctx: android.content.Context): String = when (level) {
    "off" -> ctx.getString(R.string.ai_reasoning_off)
    "low" -> ctx.getString(R.string.ai_reasoning_low)
    "max" -> ctx.getString(R.string.ai_reasoning_max)
    else -> ctx.getString(R.string.ai_reasoning_high)
}

private fun permissionLabel(mode: AiPermission, ctx: android.content.Context): String =
    when (mode) {
        AiPermission.READ_ONLY -> ctx.getString(R.string.ai_perm_read_only)
        AiPermission.FULL -> ctx.getString(R.string.ai_perm_full)
        else -> ctx.getString(R.string.ai_perm_workspace)
    }

private fun permissionHint(mode: AiPermission, ctx: android.content.Context): String =
    when (mode) {
        AiPermission.READ_ONLY -> ctx.getString(R.string.ai_perm_read_only_desc)
        AiPermission.FULL -> ctx.getString(R.string.ai_perm_full_desc)
        else -> ctx.getString(R.string.ai_perm_workspace_desc)
    }

private fun formatTime(millis: Long): String {
    if (millis <= 0) return ""
    val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    return fmt.format(Date(millis))
}

/** Asks the model, in a second short request, to name the conversation. */
private fun requestTitle(cfg: AiConfig, snapshot: List<AiMessage>): String? {
    val excerpt = snapshot
        .filter { it.role == AiMessage.USER || it.role == AiMessage.ASSISTANT }
        .joinToString("\n") { message ->
            when (message.role) {
                AiMessage.USER -> "用户：" + message.text.take(400)
                else -> "助手：" + message.text.take(400)
            }
        }
        .take(4000)
    if (excerpt.isBlank()) return null

    val history = listOf(
        AiMessage.system(
            "你是对话标题生成器。阅读对话后输出一个不超过 12 个字的标题，" +
                "只输出标题本身，不要引号、标点、前缀或解释，语言与对话一致。"
        ),
        AiMessage.user(excerpt + "\n\n请给出这个对话的标题。")
    )
    val client = AiClient(cfg)
    val reply = client.stream(
        history,
        AiToolRegistry(),
        object : AiCallbacks {
            override fun onText(delta: String) {}
        },
        java.util.concurrent.atomic.AtomicBoolean(false),
    )
    return reply.message.text.trim()
        .trim('"', '“', '”', '。', '\n', ' ')
        .take(24)
        .ifBlank { null }
}

/** A tool step of the running reply, shown live in the streaming bubble. */
private class LiveOp(val name: String, val state: Int = STATE_RUNNING)

private const val STATE_RUNNING = 0
private const val STATE_DONE = 1
private const val STATE_ERROR = 2

private fun List<LiveOp>.mapLastRunning(name: String, error: Boolean): List<LiveOp> {
    val index = indexOfLast { it.state == STATE_RUNNING && it.name == name }
    if (index < 0) return this
    return mapIndexed { i, op ->
        if (i == index) LiveOp(op.name, if (error) STATE_ERROR else STATE_DONE) else op
    }
}

/** One tool invocation inside an assistant reply. */
private class ToolEntry(val name: String, val arguments: String) {
    var result: String = ""
}

/** One user question plus everything the assistant produced while answering it. */
private class ChatTurn(
    val user: String,
    val text: String,
    val thinking: String,
    val tools: List<ToolEntry>,
    val buildStatus: String?,
)

private val BUILD_STATUS = Regex("\\[\\[BUILD_STATUS:(SUCCESS|FAILURE)]]")

/**
 * Folds assistant text, tool calls and tool results of one reply into a single turn,
 * so a run that used tools stays inside one bubble.
 */
private fun buildTurns(messages: List<AiMessage>): List<ChatTurn> {
    val turns = mutableListOf<ChatTurn>()
    var user = ""
    val text = StringBuilder()
    val reasoning = StringBuilder()
    val tools = mutableListOf<ToolEntry>()
    var status: String? = null

    fun flush() {
        if (user.isEmpty() && text.toString().trim().isEmpty() &&
            reasoning.toString().trim().isEmpty() && tools.isEmpty()
        ) return
        turns.add(
            ChatTurn(
                user,
                text.toString().trim(),
                reasoning.toString().trim(),
                tools.toList(),
                status,
            )
        )
        user = ""
        text.setLength(0)
        reasoning.setLength(0)
        tools.clear()
        status = null
    }

    messages.forEach { message ->
        when (message.role) {
            AiMessage.USER -> {
                flush()
                user = message.text
            }
            AiMessage.ASSISTANT -> {
                val marker = BUILD_STATUS.find(message.text)
                if (marker != null) status = marker.groupValues[1]
                val visible = BUILD_STATUS.replace(message.text, "").trim()
                if (visible.isNotEmpty()) {
                    if (text.isNotEmpty()) text.append("\n\n")
                    text.append(visible)
                }
                if (message.thinking.isNotBlank()) {
                    if (reasoning.isNotEmpty()) reasoning.append("\n\n")
                    reasoning.append(message.thinking.trim())
                }
                message.toolCalls.forEach { tools.add(ToolEntry(it.name, it.arguments)) }
            }
            AiMessage.TOOL -> {
                val pendingEntry = tools.lastOrNull { it.result.isEmpty() }
                if (pendingEntry != null) pendingEntry.result = message.toolResult
            }
        }
    }
    flush()
    return turns
}

@Composable
private fun TurnBlock(turn: ChatTurn, showRepair: Boolean, onRepair: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (turn.user.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.widthIn(max = 290.dp),
                ) {
                    SelectionContainer {
                        Text(
                            turn.user,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        if (turn.text.isNotEmpty() || turn.tools.isNotEmpty()) {
            AssistantBubble(turn, showRepair, onRepair)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistantBubble(turn: ChatTurn, showRepair: Boolean, onRepair: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var expanded by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    var thinkingOpen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<ToolEntry?>(null) }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(10.dp)) {
                if (turn.thinking.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { thinkingOpen = !thinkingOpen },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (thinkingOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            null,
                            Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            s(R.string.ai_thinking),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (thinkingOpen) {
                        SelectionContainer {
                            Text(
                                turn.thinking,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    if (turn.text.isNotEmpty() || turn.tools.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (turn.text.isNotEmpty()) {
                    SelectionContainer {
                        Text(turn.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (turn.tools.isNotEmpty()) {
                    if (turn.text.isNotEmpty()) Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth().clickable { expanded = !expanded },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            null,
                            Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            s(R.string.ai_tool_calls, turn.tools.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (expanded) {
                        turn.tools.forEach { entry ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { detail = entry }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    entry.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    null,
                                    Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (showRepair) {
            TextButton(onClick = onRepair, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(s(R.string.ai_fix_now), style = MaterialTheme.typography.labelMedium)
            }
        }
        IconButton(
            onClick = {
                val clipboard = ctx.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("DroidBuild AI", turn.text))
                copied = true
            },
            modifier = Modifier.size(30.dp),
        ) {
            Icon(
                if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                s(if (copied) R.string.ai_copied else R.string.ai_copy),
                Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    detail?.let { entry ->
        ModalBottomSheet(
            onDismissRequest = { detail = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Text(
                    s(R.string.ai_tool_args),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        entry.arguments.ifBlank { "—" },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    s(R.string.ai_tool_result),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        entry.result.ifBlank { s(R.string.ai_tool_no_result) },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(text: String, thinking: String, ops: List<LiveOp>) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(10.dp)) {
                if (thinking.isNotEmpty()) {
                    Text(
                        thinking.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 8,
                    )
                    if (text.isNotEmpty() || ops.isNotEmpty()) Spacer(Modifier.height(6.dp))
                }
                ops.forEach { op ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (op.state) {
                            STATE_RUNNING -> CircularProgressIndicator(
                                Modifier.size(12.dp),
                                strokeWidth = 1.5.dp,
                            )
                            STATE_DONE -> Icon(
                                Icons.Filled.Check, null,
                                Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            else -> Icon(
                                Icons.Filled.Close, null,
                                Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            op.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (op.state != STATE_RUNNING) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                s(if (op.state == STATE_DONE) R.string.ai_done else R.string.ai_failed),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (op.state == STATE_DONE) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                            )
                        }
                    }
                }
                if (ops.isNotEmpty() && text.isNotEmpty()) Spacer(Modifier.height(6.dp))
                if (text.isNotEmpty()) {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else if (thinking.isEmpty() && ops.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(s(R.string.ai_working), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Drawer: workspace header, project rows and the current project's conversations. */
@Composable
private fun WorkspaceDrawer(
    vm: AppViewModel,
    projects: List<ProjectInfo>,
    currentProjectName: String,
    currentSessions: List<AiSessionMeta>,
    currentId: String,
    onOpenSession: (AiSessionMeta) -> Unit,
    onDeleteSession: (AiSessionMeta) -> Unit,
    onNewChatHere: () -> Unit,
    onPickProject: (ProjectInfo) -> Unit,
    onNewChatInProject: (ProjectInfo) -> Unit,
    onNewProject: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var sessionMenuFor by remember { mutableStateOf<String?>(null) }

    val visible = remember(projects, query) {
        projects.filter { p -> query.isBlank() || p.name.contains(query, ignoreCase = true) }
    }

    ModalDrawerSheet {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                s(R.string.ai_workspace),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { searchOpen = !searchOpen }) {
                Icon(Icons.Filled.Search, s(R.string.ai_search))
            }
            IconButton(onClick = onNewProject) {
                Icon(Icons.Filled.CreateNewFolder, s(R.string.ai_new_project))
            }
        }
        if (searchOpen) {
            OutlinedTextField(
                query,
                { query = it },
                placeholder = { Text(s(R.string.ai_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                shape = RoundedCornerShape(12.dp),
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(visible) { _, project ->
                val isCurrent = project.name == currentProjectName
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPickProject(project) }
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (isCurrent) Icons.Filled.FolderOpen else Icons.Filled.Folder,
                        null,
                        Modifier.size(20.dp),
                        tint = if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        project.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(
                            onClick = { menuFor = project.name },
                            modifier = Modifier.size(32.dp),
                        ) { Icon(Icons.Filled.MoreVert, null, Modifier.size(18.dp)) }
                        DropdownMenu(menuFor == project.name, { menuFor = null }) {
                            DropdownMenuItem(
                                text = { Text(s(R.string.ai_new_chat)) },
                                leadingIcon = { Icon(Icons.Filled.Add, null) },
                                onClick = {
                                    menuFor = null
                                    onNewChatInProject(project)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(s(R.string.ai_switch_title)) },
                                leadingIcon = { Icon(Icons.Filled.FolderOpen, null) },
                                enabled = !isCurrent,
                                onClick = {
                                    menuFor = null
                                    onPickProject(project)
                                },
                            )
                        }
                    }
                    IconButton(
                        onClick = { onNewChatInProject(project) },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(Icons.Filled.AddCircleOutline, null, Modifier.size(18.dp))
                    }
                }
                if (isCurrent) {
                    currentSessions.forEach { meta ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .background(
                                    if (meta.id == currentId) MaterialTheme.colorScheme.surfaceVariant
                                    else Color.Transparent,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { onOpenSession(meta) }
                                .padding(start = 38.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                meta.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                                color = if (meta.id == currentId) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Box {
                                IconButton(
                                    onClick = { sessionMenuFor = meta.id },
                                    modifier = Modifier.size(32.dp),
                                ) { Icon(Icons.Filled.MoreVert, null, Modifier.size(18.dp)) }
                                DropdownMenu(sessionMenuFor == meta.id, { sessionMenuFor = null }) {
                                    DropdownMenuItem(
                                        text = { Text(s(R.string.ai_delete_chat)) },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Delete, null,
                                                tint = MaterialTheme.colorScheme.error)
                                        },
                                        onClick = {
                                            sessionMenuFor = null
                                            onDeleteSession(meta)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                TextButton(
                    onClick = { onNewChatHere() },
                    modifier = Modifier.padding(start = 12.dp, top = 4.dp),
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s(R.string.ai_new_chat))
                }
            }
        }
    }
}

/** Name and size of a picked document, for the copy dialog. */
private fun displayNameOf(ctx: android.content.Context, uri: Uri): String {
    runCatching {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                val name = cursor.getString(index)
                if (!name.isNullOrBlank()) return name
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
}

private fun sizeOf(ctx: android.content.Context, uri: Uri): Long {
    runCatching {
        ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
            if (index >= 0 && cursor.moveToFirst()) return cursor.getLong(index)
        }
    }
    return -1L
}

private data class CopyProgress(val name: String, val fraction: Float, val size: Long)

/** Thin scrollbar pinned to the edge of the transcript area. */
@Composable
private fun ChatScrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    val info = state.layoutInfo
    val visible = info.visibleItemsInfo
    if (visible.isEmpty()) return
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    val content = (visible.last().offset + visible.last().size - visible.first().offset).toFloat()
    if (content <= viewport) return
    val thumbFraction = (viewport / content).coerceIn(0.06f, 1f)
    val scrollable = (content - viewport).coerceAtLeast(1f)
    val offsetFraction = ((-visible.first().offset).toFloat() / scrollable).coerceIn(0f, 1f)
    BoxWithConstraints(modifier.width(4.dp)) {
        val thumbHeight = (maxHeight * thumbFraction).coerceAtLeast(24.dp)
        val travel = (maxHeight - thumbHeight).coerceAtLeast(0.dp)
        Box(
            Modifier
                .offset(y = travel * offsetFraction)
                .width(4.dp)
                .height(thumbHeight)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)),
        )
    }
}
