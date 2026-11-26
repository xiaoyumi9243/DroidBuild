package com.xiaoyumi.droidbuild.ui.screens

import com.xiaoyumi.droidbuild.ui.AppBasicAlertDialog
import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.ui.AppViewModel
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectScreen(
    vm: AppViewModel,
    name: String,
    onBack: () -> Unit,
    onKeystores: () -> Unit = {},
    onAiChat: () -> Unit = {},
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val project = vm.findProject(name)
    val building by vm.building.collectAsState()
    val log by vm.buildLog.collectAsState()
    val copyProgress by vm.copyProgress.collectAsState()
    val result by vm.buildResult.collectAsState()
    val signRequest by vm.releaseSignRequest.collectAsState()
    val needKeystore by vm.needKeystore.collectAsState()
    val keystores by vm.keystores.collectAsState()
    val busyMsg by vm.busyMessage.collectAsState()
    val notice by vm.notice.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    LaunchedEffect(log) { scroll.scrollTo(scroll.maxValue) }

    // Workspace: browser-like tabs, each either a directory listing or an open file.
    // The state is owned by the ViewModel so switching to the AI chat and back keeps the
    // open files, the active tab and the log panel exactly as the user left them.
    val projectRoot = remember { File(project?.path ?: context.filesDir.absolutePath) }
    val ui = vm.projectUiState(name, projectRoot.absolutePath, s(R.string.file))
    val tabs = ui.tabs
    var activeTab by ui.activeTabState
    var logHeight by ui.logHeightState
    // The log panel starts collapsed and is toggled from the top bar. Any build opens it.
    var panelOpen by ui.panelOpenState
    val density = androidx.compose.ui.platform.LocalDensity.current

    // Auto-open the panel when a build starts; if it was already open, this is a no-op.
    LaunchedEffect(building) { if (building) panelOpen = true }

    // Show transient notices (signing errors etc.) as a snackbar.
    LaunchedEffect(notice) {
        notice?.let {
            snackbar.showSnackbar(it)
            vm.notice.value = null
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(name) },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, s(R.string.common_back))
                    }
                },
                actions = {
                    if (com.xiaoyumi.droidbuild.ai.AiState.enabled) {
                        TooltipIconButton(
                            s(R.string.ai_chat),
                            onClick = onAiChat,
                        ) {
                            com.xiaoyumi.droidbuild.ai.AiSparkIcon(Modifier.size(20.dp))
                        }
                    }
                    TooltipIconButton(
                        s(R.string.toggle_log_panel),
                        onClick = { panelOpen = !panelOpen },
                    ) {
                        Icon(
                            if (panelOpen) Icons.Filled.KeyboardArrowDown
                            else Icons.Filled.KeyboardArrowUp,
                            s(R.string.toggle_log),
                        )
                    }
                    TooltipIconButton(
                        s(R.string.build_button),
                        onClick = { menuOpen = true },
                        enabled = !building,
                    ) { Icon(Icons.Filled.PlayArrow, s(R.string.build)) }
                    DropdownMenu(menuOpen, { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(s(R.string.build_debug)) },
                            leadingIcon = { Icon(Icons.Filled.BugReport, null) },
                            onClick = {
                                menuOpen = false
                                project?.let { vm.build(it, release = false) }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(s(R.string.build_release)) },
                            leadingIcon = { Icon(Icons.Filled.RocketLaunch, null) },
                            onClick = {
                                menuOpen = false
                                project?.let { vm.startReleaseBuild(it) }
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (project != null && !project.empty) {
                Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "${project.packageName} · minSdk ${project.minSdk}/target ${project.compileSdk} · " +
                            "${project.language}${if (project.useCompose) " · Compose" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            // Tabs occupy the whole area below the summary bar; the log panel floats over the
            // bottom of it, so dragging the handle can cover the tab content but never the
            // top app bar or the summary line.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // The log panel never fully eats the workspace: keep a strip of tabs visible.
                val maxLog = (maxHeight - 96.dp).coerceAtLeast(72.dp)
                LaunchedEffect(maxLog) { logHeight = logHeight.coerceIn(72.dp, maxLog) }
                // Panel total = drag handle + toolbar + log body. The tab area is inset by
                // exactly that, so the list/editor is sized to the *visible* space and its
                // content can always be scrolled fully into view. It is clamped to the
                // available height: a bottom padding larger than the box height makes the
                // measured constraints negative and crashes the measure pass outright.
                val panelHeight = if (!panelOpen) 0.dp else
                    (logHeight + 22.dp + 48.dp)
                        .coerceAtMost((maxHeight - 48.dp).coerceAtLeast(0.dp))

                WorkspaceTabs(
                    tabs = tabs,
                    activeIndex = activeTab,
                    onActiveChange = { activeTab = it },
                    onClose = { index ->
                        tabs.removeAt(index)
                        if (tabs.isEmpty()) {
                            tabs.add(WorkspaceTab.Files(projectRoot.absolutePath, s(R.string.file)))
                            activeTab = 0
                        } else if (activeTab >= tabs.size) activeTab = tabs.size - 1
                    },
                    onAddFilesTab = {
                        tabs.add(WorkspaceTab.Files(projectRoot.absolutePath, s(R.string.file)))
                        activeTab = tabs.size - 1
                    },
                    projectRoot = projectRoot,
                    onOpenApk = { file -> vm.inspectApkFile(file) },
                    modifier = Modifier.fillMaxSize().padding(bottom = panelHeight),
                )

                if (panelOpen) {
                Column(
                    Modifier
                        .align(androidx.compose.ui.Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .pointerInput(maxLog) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val delta: Dp = with(density) { dragAmount.toDp() }
                                    logHeight = (logHeight - delta).coerceIn(72.dp, maxLog)
                                }
                            },
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .width(44.dp)
                                .height(4.dp)
                                .background(
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    MaterialTheme.shapes.small,
                                )
                        )
                    }
                    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Text(
                                s(R.string.build_log),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f).padding(start = 8.dp),
                            )
                            if (com.xiaoyumi.droidbuild.ai.AiState.enabled) {
                                TooltipIconButton(
                                    s(R.string.ai_analyze),
                                    enabled = log.isNotEmpty(),
                                    onClick = {
                                        com.xiaoyumi.droidbuild.ai.AiPending.requestLogAnalysis(
                                            projectRoot.absolutePath,
                                            log,
                                            s(R.string.ai_log_empty),
                                        )
                                        onAiChat()
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    com.xiaoyumi.droidbuild.ai.AiSparkIcon(Modifier.size(18.dp))
                                }
                            }
                            TooltipIconButton(
                                s(R.string.copy_all_log),
                                enabled = log.isNotEmpty(),
                                onClick = {
                                    clipboard.setText(AnnotatedString(log))
                                    scope.launch { snackbar.showSnackbar(s(R.string.copied_all_log)) }
                                },
                                modifier = Modifier.size(34.dp),
                            ) { Icon(Icons.Filled.ContentCopy, s(R.string.copy_all), Modifier.size(18.dp)) }
                            TooltipIconButton(
                                s(R.string.export_log_desc),
                                enabled = log.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        val msg = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val dir = File(project?.path ?: context.filesDir.absolutePath)
                                                dir.mkdirs()
                                                val out = File(dir, "build-log.txt")
                                                out.writeText(log)
                                                s(R.string.log_exported_fmt, out.absolutePath)
                                            }.getOrElse { s(R.string.export_failed_fmt, it.message) }
                                        }
                                        snackbar.showSnackbar(msg)
                                    }
                                },
                                modifier = Modifier.size(34.dp),
                            ) { Icon(Icons.Filled.FileDownload, s(R.string.export_log), Modifier.size(18.dp)) }
                            TooltipIconButton(
                                s(R.string.toggle_log_panel),
                                onClick = { panelOpen = false },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Filled.KeyboardArrowDown,
                                    s(R.string.toggle_log),
                                    Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(logHeight)
                            .background(Color(0xFF101418))
                            .padding(12.dp)
                            .verticalScrollBar(scroll)
                            .verticalScroll(scroll),
                    ) {
                        SelectionContainer {
                            if (log.isEmpty()) {
                                Text(
                                    s(R.string.build_hint),
                                    color = Color(0xFF9AA5B1),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            } else {
                                Text(
                                    log,
                                    color = Color(0xFFD6E2EA),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
                }
            }

            if (building) {
                // Deliberately not the expressive indicator: it must stay a 2dp straight bar.
                BuildProgressBar(Modifier.fillMaxWidth())
            }
        }
    }

    // APK copy to public storage: modal progress so the user sees the copy happening.
    copyProgress?.let { p ->
        AppAlertDialog(
            onDismissRequest = { },
            confirmButton = { },
            title = { Text(s(R.string.copying_apk)) },
            text = {
                Column {
                    Text(s(R.string.target_documents))
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("${(p * 100).toInt()}%")
                }
            },
        )
    }

    // Build result: icon, name, version, and an install button that opens the system installer.
    result?.let { info ->
        AppAlertDialog(
            onDismissRequest = { vm.buildResult.value = null },
            confirmButton = {
                Button(onClick = {
                    vm.installApk(info.installUri).onFailure {
                        scope.launch {
                            snackbar.showSnackbar(s(R.string.installer_failed_fmt, it.message ?: it.toString()))
                        }
                    }
                }) {
                    Icon(Icons.Filled.GetApp, null)
                    Spacer(Modifier.width(6.dp))
                    Text(s(R.string.common_install))
                }
            },
            dismissButton = {
                Row {
                    if (info.sourcePath.isNotBlank()) {
                        TextButton(onClick = { vm.requestSignOfResult() }) {
                            Icon(Icons.Filled.Key, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s(R.string.common_sign))
                        }
                    }
                    TextButton(onClick = { vm.buildResult.value = null }) { Text(s(R.string.common_close)) }
                }
            },
            title = { Text(if (info.sourcePath.isNotBlank()) s(R.string.apk_details) else s(R.string.build_complete)) },
            text = {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    val icon = info.icon
                    if (icon != null) {
                        androidx.compose.foundation.Image(
                            bitmap = icon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                        )
                    } else {
                        Icon(Icons.Filled.Android, null, Modifier.size(48.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(info.label, style = MaterialTheme.typography.titleMedium)
                        Text(s(R.string.version_fmt, info.versionName), style = MaterialTheme.typography.bodyMedium)
                        if (info.packageName.isNotBlank())
                            Text(info.packageName, style = MaterialTheme.typography.bodySmall)
                        if (info.unsigned) {
                            // Explicit red warning. The install button above is intentionally
                            // left enabled: the user may still attempt the install.
                            Text(
                                s(R.string.unsigned_not_installable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            },
        )
    }

    // Busy banner while signing (copying already has its own progress dialog).
    busyMsg?.let { msg ->
        if (copyProgress == null) {
            AppAlertDialog(
                onDismissRequest = { },
                confirmButton = { },
                title = { Text(msg) },
                text = {
                    Column {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        Text(s(R.string.signing_processing), style = MaterialTheme.typography.bodySmall)
                    }
                },
            )
        }
    }

    // No usable key: the user can manage keys, ignore the warning and build unsigned anyway,
    // or simply close.
    if (needKeystore) {
        AppBasicAlertDialog(
            onDismissRequest = { vm.needKeystore.value = false },
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(
                        s(R.string.unsigned_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        s(R.string.release_unsigned_line1) + s(R.string.release_unsigned_line2),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            vm.needKeystore.value = false
                            onKeystores()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(s(R.string.keystore_management_link)) }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = {
                            vm.needKeystore.value = false
                            if (project != null) vm.build(project, release = true)
                        }) { Text(s(R.string.ignore_and_build)) }
                        TextButton(onClick = { vm.needKeystore.value = false }) {
                            Text(s(R.string.common_close))
                        }
                    }
                }
            }
        }
    }

    // Release built: choose which signing key to use before showing the install dialog.
    signRequest?.let {
        AppAlertDialog(
            onDismissRequest = { vm.releaseSignRequest.value = null },
            title = { Text(s(R.string.select_keystore)) },
            text = {
                Column {
                    Text(s(R.string.release_unsigned_dialog),
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    if (keystores.none { k -> k.imported }) {
                        Text(s(R.string.no_keystore), color = MaterialTheme.colorScheme.error)
                    }
                    keystores.filter { k -> k.imported }.forEach { info ->
                        Surface(
                            onClick = { vm.signRelease(info) },
                            tonalElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Verified, null,
                                    tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(info.name, style = MaterialTheme.typography.labelLarge)
                                    Text(s(R.string.alias_fmt, info.alias),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.releaseSignRequest.value = null }) { Text(s(R.string.common_cancel)) }
            },
        )
    }

}

/** Slim straight indeterminate bar used while a build is running. */
@Composable
private fun BuildProgressBar(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "buildProgress")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "buildProgressPhase",
    )
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
    BoxWithConstraints(modifier.height(2.dp).background(track)) {
        val barWidth = maxWidth * 0.32f
        val travel = (maxWidth - barWidth).coerceAtLeast(0.dp)
        Box(
            Modifier
                .offset(x = travel * phase)
                .width(barWidth)
                .fillMaxHeight()
                .background(color),
        )
    }
}
