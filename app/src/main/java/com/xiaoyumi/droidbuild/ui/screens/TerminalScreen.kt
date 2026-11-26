package com.xiaoyumi.droidbuild.ui.screens
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import com.xiaoyumi.droidbuild.ui.AppViewModel
import java.io.File
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(vm: AppViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val cfg = vm.envConfig.value
    val env = vm.envManager
    val app = vm.getApplication<android.app.Application>()

    val viewRef = remember { AtomicReference<TerminalView?>(null) }
    val sessionClient = remember { DroidSessionClient(app, viewRef) }
    val viewClient = remember { DroidViewClient(app, viewRef) }

    // bash (with readline) instead of dash: arrow keys / HOME / CTRL-C only work with a line
    // editor. Under dash the escape sequences were echoed literally and looked broken.
    val shellPath = remember {
        listOf("bash", "sh")
            .map { File(env.prefix, "bin/$it") }
            .firstOrNull { it.exists() }
            ?: env.shell
    }

    fun createSession(): TerminalSession = TerminalSession(
        shellPath.absolutePath,
        env.prefix.absolutePath,
        // --norc/--noprofile: bash's compiled-in SYS_BASHRC points at the upstream Termux
        // path, which does not exist here ("Permission denied"). PS1 comes from the environment.
        arrayOf("--norc", "--noprofile"),
        env.environment(cfg).map { "${it.key}=${it.value}" }
            // \w is re-expanded by bash on every prompt, so the cwd is always current.
            .plus(listOf("TERM=xterm-256color", "COLORTERM=truecolor",
                "PS1=\\[\\e[32m\\]\\w\\[\\e[0m\\] \\$ "))
            .toTypedArray(),
        2000,
        sessionClient,
    )

    val sessions = remember { mutableStateListOf<TerminalSession>() }
    var current by remember { mutableIntStateOf(0) }
    if (sessions.isEmpty()) sessions.add(createSession())

    val session = sessions[current.coerceIn(0, sessions.lastIndex)]

    var ctrlOn by remember { mutableStateOf(false) }
    var altOn by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    // Resolved outside the dropdown: popups restore the Activity's resource configuration,
    // so stringResource() inside the menu would ignore the in-app language and fall back
    // to the default (Chinese) strings.
    val sessionLabels = sessions.mapIndexed { index, s -> sessionLabel(s, index, index == current) }

    LaunchedEffect(Unit) { vm.ensureWrappers() }
    DisposableEffect(Unit) {
        onDispose {
            sessions.forEach { it.finishIfRunning() }
            viewRef.set(null)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s(R.string.terminal)) },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
                actions = {
                    TooltipIconButton(s(R.string.terminal_menu), onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, s(R.string.common_menu))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        Text(
                            s(R.string.session),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        sessionLabels.forEachIndexed { index, label ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        label,
                                        color = if (index == current)
                                            MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                },
                                onClick = {
                                    current = index
                                    menuOpen = false
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(s(R.string.new_session)) },
                            onClick = {
                                sessions.add(createSession())
                                current = sessions.lastIndex
                                menuOpen = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(s(R.string.close_session)) },
                            onClick = {
                                menuOpen = false
                                session.finishIfRunning()
                                sessions.removeAt(current)
                                if (sessions.isEmpty()) {
                                    // Nothing left to show: leave the terminal instead of
                                    // silently spawning a fresh session.
                                    onBack()
                                } else {
                                    current = current.coerceAtMost(sessions.lastIndex)
                                }
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(s(R.string.clear_screen)) },
                            onClick = {
                                sendBytes(session, "\u000c")
                                menuOpen = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(s(R.string.font_increase)) },
                            onClick = {
                                applyTextSize(viewRef.get(), +2)
                                menuOpen = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(s(R.string.font_decrease)) },
                            onClick = {
                                applyTextSize(viewRef.get(), -2)
                                menuOpen = false
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                // Keep the last rows above the keyboard instead of letting it cover the cursor.
                .imePadding(),
        ) {
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { ctx ->
                    TerminalView(ctx, null).apply {
                        setBackgroundColor(0xFF101418.toInt())
                        setTerminalViewClient(viewClient)
                        isFocusable = true
                        isFocusableInTouchMode = true
                        attachSession(session)
                        currentTextSize = (resources.displayMetrics.scaledDensity * 10f).toInt()
                        setTextSize(currentTextSize)
                        viewRef.set(this)
                        post {
                            updateSize()
                            invalidate()
                        }
                    }
                },
                update = { view ->
                    if (view.currentSession !== session) {
                        view.attachSession(session)
                        view.post {
                            view.updateSize()
                            view.invalidate()
                        }
                    }
                },
            )
            ExtraKeysRow(
                ctrlOn = ctrlOn,
                altOn = altOn,
                onToggleCtrl = { ctrlOn = !ctrlOn },
                onToggleAlt = { altOn = !altOn },
                onKey = { key ->
                    if (key.modifierChar) {
                        sendText(session, key.sequence, ctrlOn, altOn)
                        ctrlOn = false
                        altOn = false
                    } else {
                        sendBytes(session, key.sequence)
                    }
                },
            )
        }
    }
}

@Composable
private fun sessionLabel(s: TerminalSession, index: Int, selected: Boolean): String {
    val running = if (s.isRunning) "" else stringResource(R.string.exited)
    val title = s.getTitle()?.takeIf { it.isNotBlank() }
    val mark = if (selected) "● " else "  "
    return mark + stringResource(R.string.session_prefix) + (index + 1) + (title?.let { " · $it" } ?: "") + running
}

/** Keeps the terminal font size in a small holder so the menu can adjust it. */
private var currentTextSize: Int = 0

private fun applyTextSize(view: TerminalView?, delta: Int) {
    if (view == null) return
    if (currentTextSize == 0) currentTextSize = view.textSize
    currentTextSize = (currentTextSize + delta).coerceIn(20, 64)
    view.setTextSize(currentTextSize)
    view.updateSize()
    view.invalidate()
}

/** Writes raw bytes to the PTY; readline interprets these as real key presses. */
private fun sendBytes(session: TerminalSession, text: String) {
    val bytes = text.toByteArray(Charsets.UTF_8)
    session.write(bytes, 0, bytes.size)
}

/** Applies a pending CTRL/ALT modifier to a single printable character. */
private fun sendText(session: TerminalSession, text: String, ctrl: Boolean, alt: Boolean) {
    var payload = text
    if (ctrl && text.length == 1 && text[0].isLetter()) {
        payload = (text[0].uppercaseChar().code - 64).toChar().toString()
    } else if (ctrl && text.length == 1 && text[0] == '/') {
        payload = "\u001f"
    }
    if (alt) payload = "\u001b$payload"
    val bytes = payload.toByteArray(Charsets.UTF_8)
    session.write(bytes, 0, bytes.size)
}

private data class ExtraKey(val label: String, val sequence: String, val modifierChar: Boolean = false)

private val EXTRA_KEYS_TOP = listOf(
    ExtraKey("ESC", "\u001b"),
    ExtraKey("/", "/", modifierChar = true),
    ExtraKey("-", "-", modifierChar = true),
    ExtraKey("HOME", "\u001b[H"),
    ExtraKey("↑", "\u001b[A"),
    ExtraKey("END", "\u001b[F"),
    ExtraKey("PGUP", "\u001b[5~"),
)

private val EXTRA_KEYS_BOTTOM = listOf(
    ExtraKey("⇥", "\t"),
    ExtraKey("CTRL", ""),
    ExtraKey("ALT", ""),
    ExtraKey("←", "\u001b[D"),
    ExtraKey("↓", "\u001b[B"),
    ExtraKey("→", "\u001b[C"),
    ExtraKey("PGDN", "\u001b[6~"),
)

@Composable
private fun ExtraKeysRow(
    ctrlOn: Boolean,
    altOn: Boolean,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onKey: (ExtraKey) -> Unit,
) {
    Surface(color = Color(0xFF1B1F24)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            listOf(EXTRA_KEYS_TOP, EXTRA_KEYS_BOTTOM).forEach { row ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    row.forEach { key ->
                        val active = when (key.label) {
                            "CTRL" -> ctrlOn
                            "ALT" -> altOn
                            else -> false
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clickable {
                                    when (key.label) {
                                        "CTRL" -> onToggleCtrl()
                                        "ALT" -> onToggleAlt()
                                        else -> onKey(key)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                key.label,
                                color = if (active) Color(0xFFFFC857) else Color(0xFFE6EDF3),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

private class DroidSessionClient(
    private val appContext: Context,
    private val viewRef: AtomicReference<TerminalView?>,
) : TerminalSessionClient {

    private val main = Handler(Looper.getMainLooper())

    private val clipboard
        get() = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun repaint() {
        val view = viewRef.get() ?: return
        main.post { view.onScreenUpdated() }
    }

    override fun onTextChanged(changedSession: TerminalSession) = repaint()

    override fun onTitleChanged(changedSession: TerminalSession) = repaint()

    override fun onSessionFinished(finishedSession: TerminalSession) {
        Log.i("DroidBuildTerm", "terminal session finished: ${finishedSession.exitStatus}")
        repaint()
    }

    override fun onCopyTextToClipboard(session: TerminalSession, text: String) {
        clipboard.setPrimaryClip(ClipData.newPlainText("DroidBuild terminal", text))
    }

    override fun onPasteTextFromClipboard(session: TerminalSession) {
        val clip = clipboard.primaryClip ?: return
        val text = clip.getItemAt(0)?.coerceToText(appContext)?.toString() ?: return
        val bytes = text.toByteArray(Charsets.UTF_8)
        session.write(bytes, 0, bytes.size)
    }

    override fun onBell(session: TerminalSession) {}

    override fun onColorsChanged(session: TerminalSession) = repaint()

    override fun onTerminalCursorStateChange(state: Boolean) = repaint()

    override fun getTerminalCursorStyle(): Int = TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK

    override fun logError(tag: String, message: String) { Log.e(tag, message) }

    override fun logWarn(tag: String, message: String) { Log.w(tag, message) }

    override fun logInfo(tag: String, message: String) { Log.i(tag, message) }

    override fun logDebug(tag: String, message: String) { Log.d(tag, message) }

    override fun logVerbose(tag: String, message: String) { Log.v(tag, message) }

    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {
        Log.e(tag, message, e)
    }

    override fun logStackTrace(tag: String, e: Exception) { Log.e(tag, e.stackTraceToString()) }
}

private class DroidViewClient(
    private val appContext: Context,
    private val viewRef: AtomicReference<TerminalView?>,
) : TerminalViewClient {

    private val imm
        get() = appContext.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    override fun onSingleTapUp(e: MotionEvent) {
        val view = viewRef.get() ?: return
        view.requestFocus()
        imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun shouldBackButtonBeMappedToEscape(): Boolean = false

    override fun shouldEnforceCharBasedInput(): Boolean = true

    override fun shouldUseCtrlSpaceWorkaround(): Boolean = false

    override fun isTerminalViewSelected(): Boolean = true

    override fun copyModeChanged(copyMode: Boolean) {}

    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession): Boolean = false

    override fun onKeyUp(keyCode: Int, e: KeyEvent): Boolean = false

    override fun onLongPress(event: MotionEvent): Boolean = false

    override fun onScale(scale: Float): Float = scale

    override fun readControlKey(): Boolean = false

    override fun readAltKey(): Boolean = false

    override fun readShiftKey(): Boolean = false

    override fun readFnKey(): Boolean = false

    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean =
        false

    override fun onEmulatorSet() {
        // First real layout created the emulator; paint it immediately.
        val view = viewRef.get() ?: return
        view.post {
            view.updateSize()
            view.invalidate()
        }
    }

    override fun logError(tag: String, message: String) { Log.e(tag, message) }

    override fun logWarn(tag: String, message: String) { Log.w(tag, message) }

    override fun logInfo(tag: String, message: String) { Log.i(tag, message) }

    override fun logDebug(tag: String, message: String) { Log.d(tag, message) }

    override fun logVerbose(tag: String, message: String) { Log.v(tag, message) }

    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {
        Log.e(tag, message, e)
    }

    override fun logStackTrace(tag: String, e: Exception) { Log.e(tag, e.stackTraceToString()) }
}
