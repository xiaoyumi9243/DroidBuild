package com.xiaoyumi.droidbuild.ui.screens
import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.window.Popup
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import java.io.File

/** A tab in the project workspace: either a directory listing or an open file. */
sealed class WorkspaceTab {
    abstract val title: String

    class Files(startDir: String, override val title: String) : WorkspaceTab() {
        /** State-backed so navigating into a folder recomposes the listing immediately. */
        var path by mutableStateOf(startDir)
    }

    class Editor(
        val file: File,
        initial: String,
        override val title: String,
        val readOnly: Boolean,
    ) : WorkspaceTab() {
        var value by mutableStateOf(TextFieldValue(initial))
        private var savedText by mutableStateOf(initial)

        /** Only a real content change counts as dirty; moving the caret does not. */
        var dirty by mutableStateOf(false)
            private set

        val text get() = value.text

        fun onEdit(newValue: TextFieldValue) {
            value = newValue
            dirty = newValue.text != savedText
        }

        fun markSaved() {
            savedText = value.text
            dirty = false
        }
    }
}

/** Opens a file, reusing an existing tab when it is already open. */
fun openTab(tabs: MutableList<WorkspaceTab>, file: File, binaryText: String): Int {
    val existing = tabs.indexOfFirst { it is WorkspaceTab.Editor && it.file.absolutePath == file.absolutePath }
    if (existing >= 0) return existing
    val isBinary = runCatching {
        file.length() > 512 * 1024 ||
            file.readBytes().take(2048).any { it == 0.toByte() }
    }.getOrDefault(true)
    val text = if (isBinary) binaryText else runCatching { file.readText() }.getOrElse { "" }
    tabs.add(WorkspaceTab.Editor(file, text, file.name, readOnly = isBinary))
    return tabs.lastIndex
}

@Composable
fun WorkspaceTabs(
    tabs: MutableList<WorkspaceTab>,
    activeIndex: Int,
    onActiveChange: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onAddFilesTab: () -> Unit,
    projectRoot: File,
    onOpenApk: (File) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    Column(modifier) {
        TabStrip(tabs, activeIndex, onActiveChange, onClose, onAddFilesTab)
        HorizontalDivider()
        Box(Modifier.fillMaxSize()) {
            val tab = tabs.getOrNull(activeIndex) ?: return@Box
            when (tab) {
                is WorkspaceTab.Files -> FileManagerTab(
                    tab = tab,
                    projectRoot = projectRoot,
                    onOpenFile = { file ->
                        val index = openTab(tabs, file, s(R.string.binary_uneditable))
                        onActiveChange(index)
                    },
                    onOpenApk = onOpenApk,
                )
                is WorkspaceTab.Editor -> EditorTab(tab)
            }
        }
    }
}

@Composable
private fun TabStrip(
    tabs: MutableList<WorkspaceTab>,
    activeIndex: Int,
    onActiveChange: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onAddFilesTab: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val scroll = rememberScrollState()
    Row(
        Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Only the tab list scrolls; the scrim marks where content continues off-screen.
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier
                    .fillMaxHeight()
                    .horizontalScroll(scroll),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val active = index == activeIndex
                    Surface(
                        onClick = { onActiveChange(index) },
                        color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                        tonalElevation = if (active) 2.dp else 0.dp,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        Row(
                            Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (tab is WorkspaceTab.Files) Icons.Filled.Folder else Icons.Filled.Description,
                                null,
                                Modifier.size(14.dp),
                                tint = if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tab.title + if (tab is WorkspaceTab.Editor && tab.dirty) " *" else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            if (tabs.size > 1) {
                                TooltipIconButton(
                                    tooltip = s(R.string.close_this_tab),
                                    onClick = { onClose(index) },
                                    modifier = Modifier.size(22.dp),
                                ) { Icon(Icons.Filled.Close, s(R.string.close_tab), Modifier.size(12.dp)) }
                            } else {
                                Spacer(Modifier.width(4.dp))
                            }
                        }
                    }
                }
            }
            // White fog fading into the scrolling area, only when the tabs actually overflow.
            if (scroll.maxValue > 0) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(28.dp)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0f),
                                    MaterialTheme.colorScheme.surfaceContainerLow,
                                )
                            )
                        )
                )
            }
        }
        // Fixed: never scrolls away with the tab list.
        TooltipIconButton(
            tooltip = s(R.string.new_file_manager_tab),
            onClick = onAddFilesTab,
            modifier = Modifier.size(42.dp),
        ) { Icon(Icons.Filled.Add, s(R.string.new_file_manager_tab), Modifier.size(18.dp)) }
    }
}

@Composable
private fun FileManagerTab(
    tab: WorkspaceTab.Files,
    projectRoot: File,
    onOpenFile: (File) -> Unit,
    onOpenApk: (File) -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val dir = File(tab.path)
    var creation by remember { mutableStateOf<FileCreation?>(null) }
    // Compact popover menus anchored at the press position: one for an entry, one for the
    // empty area (paste only).
    var entryMenu by remember { mutableStateOf<Pair<File, Offset>?>(null) }
    var bgMenu by remember { mutableStateOf<Offset?>(null) }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    var clip by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val entries = remember(tab.path, refresh) {
        dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) ?: emptyList()
    }
    val segments = remember(tab.path) {
        tab.path.removePrefix(projectRoot.absolutePath).removePrefix("/")
            .split('/').filter { it.isNotBlank() }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TooltipIconButton(s(R.string.goto_root), onClick = { tab.path = projectRoot.absolutePath }) {
                Icon(Icons.Filled.FolderOpen, s(R.string.project_root), Modifier.size(18.dp))
            }
            Breadcrumb(
                root = projectRoot,
                segments = segments,
                onJump = { index -> tab.path = absoluteOf(projectRoot, segments, index) },
                modifier = Modifier.weight(1f),
            )
            if (clip != null) {
                TooltipIconButton(s(R.string.paste_here_btn), onClick = {
                    runCatching { pasteInto(clip!!, dir) }
                        .onFailure { message = s(R.string.paste_failed_fmt, it.message) }
                        .onSuccess { refresh++ }
                }) { Icon(Icons.Filled.ContentPaste, s(R.string.common_paste), Modifier.size(18.dp)) }
            }
            TooltipIconButton(s(R.string.new_file_or_folder), onClick = { creation = FileCreation.File }) {
                Icon(Icons.Filled.NoteAdd, s(R.string.common_new), Modifier.size(18.dp))
            }
        }
        HorizontalDivider()
        val listScroll = rememberScrollState()
        Box(
            Modifier
                .fillMaxSize()
                .verticalScrollBar(listScroll)
                // Long press / right click in empty space opens the paste menu. Row children
                // consume their own gestures, so this only fires on unoccupied area.
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = { offset -> bgMenu = offset },
                    )
                }
                // This Compose version's detectTapGestures has no right-click callback, so
                // secondary (mouse) taps are detected separately.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val event = awaitPointerEvent()
                        if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Release &&
                            event.buttons.isSecondaryPressed
                        ) {
                            bgMenu = event.changes.first().position
                        }
                    }
                },
        ) {
          Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(listScroll)
          ) {
            if (tab.path != projectRoot.absolutePath) {
                ListEntry(Icons.Filled.ArrowUpward, "..", false,
                    onClick = { tab.path = dir.parentFile?.absolutePath ?: projectRoot.absolutePath }) {}
            }
            entries.forEach { entry ->
                ListEntry(
                    icon = when {
                        entry.isDirectory -> Icons.Filled.Folder
                        entry.extension.equals("apk", true) -> Icons.Filled.Android
                        else -> Icons.Filled.Description
                    },
                    name = entry.name + if (entry.isDirectory) "/" else "",
                    isDir = entry.isDirectory,
                    onClick = {
                        when {
                            entry.isDirectory -> tab.path = entry.absolutePath
                            entry.extension.equals("apk", true) -> onOpenApk(entry)
                            else -> onOpenFile(entry)
                        }
                    },
                    onLongClick = { offset -> entryMenu = entry to offset },
                )
            }
          }
        }
    }

    // Compact entry menu: rename / copy / delete. "Copy" stores the file for a later paste.
    entryMenu?.let { (target, pos) ->
        Box(
            Modifier.offset {
                IntOffset(pos.x.roundToInt().coerceAtLeast(0), pos.y.roundToInt().coerceAtLeast(0))
            },
        ) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { entryMenu = null },
            ) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) },
                    text = { Text(s(R.string.common_rename)) },
                    onClick = {
                        entryMenu = null
                        renameTarget = target
                    },
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                    text = { Text(s(R.string.common_copy)) },
                    onClick = {
                        clip = target
                        message = s(R.string.copied_fmt, target.name)
                        entryMenu = null
                    },
                )
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.Delete, null) },
                    text = { Text(s(R.string.common_delete)) },
                    onClick = {
                        entryMenu = null
                        deleteTarget = target
                    },
                )
            }
        }
    }

    // Empty-area menu: a single paste action.
    bgMenu?.let { pos ->
        Box(
            Modifier.offset {
                IntOffset(pos.x.roundToInt().coerceAtLeast(0), pos.y.roundToInt().coerceAtLeast(0))
            },
        ) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { bgMenu = null },
            ) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.ContentPaste, null) },
                    text = { Text(s(R.string.common_paste)) },
                    enabled = clip != null,
                    onClick = {
                        if (clip != null) {
                            runCatching { pasteInto(clip!!, dir) }
                                .onFailure { message = s(R.string.paste_failed_fmt, it.message) }
                                .onSuccess { refresh++ }
                        }
                        bgMenu = null
                    },
                )
            }
        }
    }

    renameTarget?.let { target ->
        RenameDialog(
            target = target,
            onCancel = { renameTarget = null },
            onRename = { name ->
                runCatching { target.renameTo(File(target.parentFile, name)) }
                    .onFailure { message = s(R.string.rename_failed_fmt, it.message) }
                renameTarget = null
                refresh++
            },
        )
    }

    deleteTarget?.let { target ->
        AppAlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(s(R.string.delete_confirm_title)) },
            text = { Text(s(R.string.confirm_delete_fmt, target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { target.deleteRecursively() }
                        .onFailure { message = s(R.string.delete_failed_fmt, it.message) }
                    deleteTarget = null
                    refresh++
                }) { Text(s(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(s(R.string.common_cancel)) } },
        )
    }

    creation?.let { mode ->
        CreateEntryDialog(
            dir = dir,
            mode = mode,
            onCreated = {
                creation = null
                refresh++
            },
            onCancel = { creation = null },
        )
    }

    message?.let { text ->
        AppAlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text(s(R.string.common_confirm)) } },
            text = { Text(text) },
        )
    }
}

/** Copies [source] (file or folder) into [dir], picking a non-conflicting name. */
private fun pasteInto(source: File, dir: File) {
    if (!source.exists()) throw IllegalStateException("source missing")
    dir.mkdirs()
    var target = File(dir, source.name)
    if (target.absolutePath == source.absolutePath) {
        // Pasting into its own folder: create a copy instead of clobbering.
        target = File(dir, source.nameWithoutExtension + " - 副本" +
            (if (source.isDirectory) "" else "." + source.extension))
    }
    var index = 2
    while (target.exists()) {
        val base = source.nameWithoutExtension
        val ext = if (source.isDirectory || source.extension.isEmpty()) "" else "." + source.extension
        target = File(dir, "$base - 副本 $index$ext")
        index++
    }
    if (source.isDirectory) source.copyRecursively(target, overwrite = false)
    else source.copyTo(target, overwrite = false)
}

private enum class EntryNameError { EMPTY, TOO_LONG, SLASH, ILLEGAL, RESERVED, EXISTS }

/** Returns null when [name] is usable, otherwise an error to resolve via [entryNameErrorText]. */
private fun validateEntryName(name: String, dir: File, original: File? = null): EntryNameError? {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return EntryNameError.EMPTY
    if (trimmed.length > 200) return EntryNameError.TOO_LONG
    if (trimmed.contains('/') || trimmed.contains('\\')) return EntryNameError.SLASH
    val illegal = charArrayOf('*', '?', ':', '"', '<', '>', '|', '\u0000')
    if (trimmed.any { it in illegal }) return EntryNameError.ILLEGAL
    if (trimmed == "." || trimmed == "..") return EntryNameError.RESERVED
    val candidate = File(dir, trimmed)
    if (original == null || candidate.absolutePath != original.absolutePath) {
        if (candidate.exists()) return EntryNameError.EXISTS
    }
    return null
}

@Composable
private fun entryNameErrorText(error: EntryNameError?): String? {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    if (error == null) return null
    val key = when (error) {
        EntryNameError.EMPTY -> R.string.name_empty
        EntryNameError.TOO_LONG -> R.string.name_too_long
        EntryNameError.SLASH -> R.string.name_no_slash
        EntryNameError.ILLEGAL -> R.string.name_illegal
        EntryNameError.RESERVED -> R.string.name_reserved
        EntryNameError.EXISTS -> R.string.name_exists
    }
    return s(key)
}

private enum class FileCreation { File, Folder }

@Composable
private fun CreateEntryDialog(
    dir: File,
    mode: FileCreation,
    onCreated: () -> Unit,
    onCancel: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var name by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf(mode == FileCreation.Folder) }
    val error = remember(name, folder) { validateEntryName(name, dir) }
    val errorText = entryNameErrorText(error)
    var failure by remember { mutableStateOf<String?>(null) }

    AppAlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (folder) s(R.string.new_folder) else s(R.string.new_file)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = !folder,
                        onClick = { folder = false },
                        label = { Text(s(R.string.file)) },
                        leadingIcon = { Icon(Icons.Filled.Description, null, Modifier.size(16.dp)) },
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = folder,
                        onClick = { folder = true },
                        label = { Text(s(R.string.folder)) },
                        leadingIcon = { Icon(Icons.Filled.Folder, null, Modifier.size(16.dp)) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        failure = null
                    },
                    label = { Text(if (folder) s(R.string.folder_name) else s(R.string.file_name)) },
                    singleLine = true,
                    isError = (error != null && name.isNotEmpty()) || failure != null,
                    supportingText = {
                        val text = failure ?: if (name.isNotEmpty()) errorText else null
                        if (text != null) Text(text, color = MaterialTheme.colorScheme.error)
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && error == null,
                onClick = {
                    var errorMessage: String? = null
                    runCatching {
                        if (folder) {
                            if (!File(dir, name.trim()).mkdirs()) {
                                errorMessage = s(R.string.create_folder_failed)
                            }
                        } else {
                            val file = File(dir, name.trim())
                            file.parentFile?.mkdirs()
                            if (!file.createNewFile()) {
                                errorMessage = s(R.string.create_file_failed)
                            }
                        }
                    }.onFailure { errorMessage = s(R.string.create_failed_fmt, it.message) }
                    if (errorMessage != null) failure = errorMessage else onCreated()
                },
            ) { Text(s(R.string.common_create) + if (folder) s(R.string.folder) else s(R.string.file)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(s(R.string.common_cancel)) } },
    )
}

@Composable
private fun RenameDialog(target: File, onCancel: () -> Unit, onRename: (String) -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var name by remember { mutableStateOf(target.name) }
    val parent = target.parentFile
    val error = remember(name) { if (parent != null) validateEntryName(name, parent, target) else null }
    val errorText = entryNameErrorText(error)
    var failure by remember { mutableStateOf<String?>(null) }

    AppAlertDialog(
        onDismissRequest = onCancel,
        title = { Text(s(R.string.common_rename)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    failure = null
                },
                label = { Text(s(R.string.new_name)) },
                singleLine = true,
                isError = (error != null) || failure != null,
                supportingText = {
                    val text = failure ?: errorText
                    if (text != null) Text(text, color = MaterialTheme.colorScheme.error)
                },
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty() && error == null && name.trim() != target.name,
                onClick = { onRename(name.trim()) },
            ) { Text(s(R.string.common_rename)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(s(R.string.common_cancel)) } },
    )
}

/** Breadcrumb that keeps the tail of a long path and collapses the head into "…". */
@Composable
private fun Breadcrumb(
    root: File,
    segments: List<String>,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    if (segments.isEmpty()) {
        Text(
            s(R.string.project_root),
            style = MaterialTheme.typography.labelSmall,
            modifier = modifier.padding(horizontal = 4.dp),
        )
        return
    }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall
    val density = LocalDensity.current

    BoxWithConstraints(modifier) {
        // Leave room for the separators' paddings and the clickable "…" chip.
        val available = with(density) { (maxWidth - 20.dp).toPx() }.coerceAtLeast(40f)
        val visible = remember(segments, available) {
            var count = segments.size
            while (count > 1) {
                val candidate = "…/" + segments.takeLast(count).joinToString("/")
                val width = measurer.measure(AnnotatedString(candidate), style).size.width.toFloat()
                if (width <= available) break
                count--
            }
            count
        }
        // Even the last segment alone may be too wide: then cut characters from its head.
        val tailText = remember(segments, visible, available) {
            if (visible != 1) segments.last()
            else {
                val name = segments.last()
                var keep = name.length
                while (keep > 3) {
                    val w = measurer.measure(AnnotatedString("…" + name.takeLast(keep)), style)
                        .size.width.toFloat()
                    if (w <= available) break
                    keep--
                }
                "…" + name.takeLast(keep)
            }
        }
        val hidden = segments.size - visible
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (hidden > 0) {
                Text(
                    "…",
                    style = style,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable { onJump(hidden - 1) }
                        .padding(horizontal = 2.dp),
                )
                Text("/", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            segments.takeLast(visible).forEachIndexed { index, name ->
                Text(
                    if (index == visible - 1 && visible == 1) tailText else name,
                    style = style,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier
                        .clickable { onJump(hidden + index) }
                        .padding(horizontal = 2.dp),
                )
                if (index < visible - 1) {
                    Text("/", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun absoluteOf(root: File, segments: List<String>, index: Int): String =
    if (index < 0) root.absolutePath
    else File(root, segments.take(index + 1).joinToString("/")).absolutePath

@Composable
private fun ListEntry(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    name: String,
    isDir: Boolean,
    onClick: () -> Unit,
    onLongClick: (Offset) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            // Keying on the callbacks restarts the gesture detector when the listing changes:
            // pointerInput(Unit) would keep the first composition's onClick, which still points
            // at the old directory's entries, so taps navigated to the wrong folder.
            .pointerInput(onClick, onLongClick) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { offset -> onLongClick(offset) },
                )
            }
            // Right mouse button behaves like a long press.
            .pointerInput(onLongClick) {
                awaitEachGesture {
                    val event = awaitPointerEvent()
                    if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Release &&
                        event.buttons.isSecondaryPressed
                    ) {
                        onLongClick(event.changes.first().position)
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon, null, Modifier.size(20.dp),
            tint = if (isDir) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
    }
}

/** Selection actions of the built-in toolbar, captured so we can render our own menu. */
private data class SelectionActions(
    val copy: (() -> Unit)?,
    val paste: (() -> Unit)?,
    val cut: (() -> Unit)?,
    val selectAll: (() -> Unit)?,
    val hasSelection: Boolean,
)

@Composable
private fun EditorTab(tab: WorkspaceTab.Editor) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var wrap by remember { mutableStateOf(true) }
    val clipboard = LocalClipboardManager.current
    val lang = remember(tab.file.name) { Language.of(tab.file.name) }
    val colors = syntaxColors()
    val transformation = remember(lang, colors) {
        VisualTransformation { text -> TransformedText(highlight(text.text, lang, colors), OffsetMappingIdentity) }
    }
    var actions by remember { mutableStateOf<SelectionActions?>(null) }
    var menuRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var editorOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    // The system text toolbar is replaced by our own menu, which also works on ROMs whose
    // floating toolbar refuses to appear over a text field inside Compose.
    val toolbar = remember(tab) {
        object : TextToolbar {
            override var status: TextToolbarStatus = TextToolbarStatus.Hidden
            override fun hide() {
                status = TextToolbarStatus.Hidden
                actions = null
                menuRect = null
            }
            override fun showMenu(
                rect: androidx.compose.ui.geometry.Rect,
                onCopyRequested: (() -> Unit)?,
                onPasteRequested: (() -> Unit)?,
                onCutRequested: (() -> Unit)?,
                onSelectAllRequested: (() -> Unit)?,
            ) {
                status = TextToolbarStatus.Shown
                menuRect = rect
                actions = SelectionActions(
                    copy = onCopyRequested,
                    paste = onPasteRequested,
                    cut = onCutRequested,
                    selectAll = onSelectAllRequested,
                    hasSelection = !tab.value.selection.collapsed,
                )
            }
        }
    }

    CompositionLocalProvider(LocalTextToolbar provides toolbar) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tab.file.name + if (tab.dirty) " *" else "",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                    maxLines = 1,
                )
                TooltipIconButton(s(R.string.toggle_word_wrap), onClick = { wrap = !wrap }) {
                    Icon(Icons.Filled.WrapText, s(R.string.word_wrap), Modifier.size(18.dp))
                }
                TooltipIconButton(s(R.string.copy_all_text_desc), onClick = {
                    clipboard.setText(AnnotatedString(tab.text))
                }) { Icon(Icons.Filled.ContentCopy, s(R.string.copy_all_text), Modifier.size(18.dp)) }
                TooltipIconButton(
                    s(R.string.save_to_file),
                    enabled = !tab.readOnly && tab.dirty,
                    onClick = { runCatching { tab.file.writeText(tab.text) }.onSuccess { tab.markSaved() } },
                ) { Icon(Icons.Filled.Save, s(R.string.common_save), Modifier.size(18.dp)) }
            }
            HorizontalDivider()
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .onGloballyPositioned { editorOrigin = it.positionInRoot() }
            ) {
                val hScroll = rememberScrollState()
                val vScroll = rememberScrollState()
                val focusRequester = remember { FocusRequester() }
                val keyboard = LocalSoftwareKeyboardController.current
                var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                Row(Modifier.fillMaxSize()) {
                    val lineHeight = 18.sp
                    // Paragraph start offsets. Line numbers are drawn per *visual* line so
                    // wrapped lines do not repeat the number: only the first visual line of a
                    // paragraph carries it.
                    val paragraphStarts = remember(tab.text) {
                        val starts = ArrayList<Int>(tab.text.length / 32 + 2)
                        starts.add(0)
                        for (i in tab.text.indices) if (tab.text[i] == '\n') starts.add(i + 1)
                        starts
                    }
                    val measurer = rememberTextMeasurer()
                    val numberColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    val numberStyle = remember(numberColor) {
                        TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = numberColor,
                        )
                    }
                    Canvas(
                        Modifier
                            .width(42.dp)
                            .fillMaxHeight()
                            .clipToBounds()
                    ) {
                        val layout = layoutResult ?: return@Canvas
                        val scroll = vScroll.value.toFloat()
                        // Only the lines that currently intersect the viewport are drawn: a
                        // single Text node laid out at viewport height truncates its paragraph,
                        // which is why numbering used to stop after the first screenful.
                        var line = layout.getLineForVerticalPosition(scroll)
                        if (line < 0) line = 0
                        while (line < layout.lineCount) {
                            val top = layout.getLineTop(line) - scroll
                            if (top > size.height) break
                            val lineStart = layout.getLineStart(line)
                            if (paragraphStarts.binarySearch(lineStart) >= 0) {
                                val label = (paragraphStarts.binarySearch(lineStart) + 1).toString()
                                val measured = measurer.measure(label, numberStyle)
                                val x = size.width - measured.size.width - 6.dp.toPx()
                                if (top + measured.size.height > 0f) {
                                    drawText(
                                        textMeasurer = measurer,
                                        text = label,
                                        style = numberStyle,
                                        topLeft = Offset(x, top),
                                    )
                                }
                            }
                            line++
                        }
                    }
                    VerticalDivider()
                    BasicTextField(
                        value = tab.value,
                        onValueChange = { if (!tab.readOnly) tab.onEdit(it) },
                        onTextLayout = { layoutResult = it },
                        readOnly = tab.readOnly,
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = lineHeight,
                            color = colors.text,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        visualTransformation = transformation,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(focusRequester)
                            // Tapping inside an existing selection should only raise the keyboard
                            // and keep the selection: swallow that gesture before the field can
                            // replace the selection with a collapsed caret.
                            .pointerInput(tab, layoutResult) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val selection = tab.value.selection
                                    val layout = layoutResult
                                    if (layout != null && !selection.collapsed) {
                                        val charOffset = layout.getOffsetForPosition(
                                            androidx.compose.ui.geometry.Offset(
                                                down.position.x,
                                                down.position.y + vScroll.value,
                                            )
                                        )
                                        if (charOffset in selection.min..selection.max) {
                                            down.consume()
                                            do {
                                                val event = awaitPointerEvent()
                                                event.changes.forEach { it.consume() }
                                            } while (event.changes.any { it.pressed })
                                            focusRequester.requestFocus()
                                            keyboard?.show()
                                            return@awaitEachGesture
                                        }
                                    }
                                }
                            }
                            .verticalScrollBar(vScroll)
                            .verticalScroll(vScroll)
                            .then(if (!wrap) Modifier.horizontalScroll(hScroll) else Modifier),
                    )
                }

                val rect = menuRect
                if (actions != null && rect != null) {
                    // Anchor the menu right next to the caret/selection instead of the bottom.
                    val x = (rect.left - editorOrigin.x).roundToInt().coerceAtLeast(0)
                    val y = (rect.bottom - editorOrigin.y + 4f).roundToInt().coerceAtLeast(0)
                    Popup(
                        offset = androidx.compose.ui.unit.IntOffset(x, y),
                        onDismissRequest = { toolbar.hide() },
                    ) {
                        SelectionMenu(actions = actions!!, onDismiss = { toolbar.hide() })
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionMenu(
    actions: SelectionActions,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val scope = rememberCoroutineScope()
    Surface(
        modifier = modifier,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
            @Composable
            fun item(label: String, action: (() -> Unit)?) {
                if (action != null) {
                    TextButton(onClick = {
                        action()
                        onDismiss()
                    }) { Text(label) }
                }
            }
            if (actions.hasSelection) {
                item(s(R.string.common_copy), actions.copy)
                item(s(R.string.common_cut), actions.cut)
            }
            item(s(R.string.common_paste), actions.paste)
            item(s(R.string.common_select_all), actions.selectAll)
        }
    }
}

private val OffsetMappingIdentity = androidx.compose.ui.text.input.OffsetMapping.Identity

/** A simple per-language highlighter: keywords, strings, comments, numbers, annotations. */
enum class Language { JAVA, KOTLIN, GROOVY, XML, JSON, PROPERTIES, PLAIN;

companion object {
    fun of(name: String): Language = when {
        name.endsWith(".kt") || name.endsWith(".kts") -> KOTLIN
        name.endsWith(".java") -> JAVA
        name.endsWith(".gradle") -> GROOVY
        name.endsWith(".xml") -> XML
        name.endsWith(".json") -> JSON
        name.endsWith(".properties") || name.endsWith(".pro") || name == "gradle.properties" -> PROPERTIES
        else -> PLAIN
    }
}
}

private data class SyntaxColors(
    val text: Color, val keyword: Color, val string: Color, val comment: Color,
    val number: Color, val annotation: Color, val tag: Color,
)

@Composable
private fun syntaxColors() = SyntaxColors(
    text = MaterialTheme.colorScheme.onSurface,
    keyword = Color(0xFFC792EA),
    string = Color(0xFFA5D6A7),
    comment = Color(0xFF7F8C99),
    number = Color(0xFFFFAB70),
    annotation = Color(0xFF82AAFF),
    tag = Color(0xFF7FDBCA),
)

private val KEYWORDS = setOf(
    "package", "import", "class", "interface", "object", "fun", "val", "var", "vararg",
    "private", "public", "protected", "internal", "override", "open", "final", "abstract",
    "static", "void", "int", "long", "float", "double", "boolean", "char", "byte", "short",
    "if", "else", "when", "switch", "case", "for", "while", "do", "return", "break", "continue",
    "try", "catch", "finally", "throw", "throws", "new", "this", "super", "null", "true", "false",
    "extends", "implements", "def", "apply", "plugin", "android", "dependencies",
    "buildscript", "repositories", "defaultConfig", "compileSdk", "minSdk", "targetSdk",
)

private fun highlight(source: String, lang: Language, c: SyntaxColors): AnnotatedString {
    val builder = AnnotatedString.Builder()
    if (lang == Language.PLAIN || lang == Language.PROPERTIES) {
        appendPlain(source, lang, c, builder)
        return builder.toAnnotatedString()
    }
    var i = 0
    while (i < source.length) {
        val ch = source[i]
        when {
            lang == Language.XML && source.startsWith("<!--", i) -> {
                val end = source.indexOf("-->", i).let { if (it < 0) source.length else it + 3 }
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.comment))
                builder.append(source.substring(i, end))
                builder.pop(); i = end
            }
            ch == '/' && source.getOrNull(i + 1) == '/' && lang != Language.XML -> {
                val end = source.indexOf('\n', i).let { if (it < 0) source.length else it }
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.comment))
                builder.append(source.substring(i, end)); builder.pop(); i = end
            }
            ch == '/' && source.getOrNull(i + 1) == '*' && lang != Language.XML -> {
                val end = source.indexOf("*/", i).let { if (it < 0) source.length else it + 2 }
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.comment))
                builder.append(source.substring(i, end)); builder.pop(); i = end
            }
            ch == '"' || ch == '\'' -> {
                var j = i + 1
                while (j < source.length && source[j] != ch) { if (source[j] == '\\') j++; j++ }
                val end = minOf(j + 1, source.length)
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.string))
                builder.append(source.substring(i, end)); builder.pop(); i = end
            }
            ch.isDigit() -> {
                var j = i
                while (j < source.length && (source[j].isLetterOrDigit() || source[j] == '.')) j++
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.number))
                builder.append(source.substring(i, j)); builder.pop(); i = j
            }
            ch == '@' && lang != Language.XML -> {
                var j = i + 1
                while (j < source.length && (source[j].isLetterOrDigit() || source[j] == '_')) j++
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.annotation))
                builder.append(source.substring(i, j)); builder.pop(); i = j
            }
            ch.isLetter() || ch == '_' -> {
                var j = i
                while (j < source.length && (source[j].isLetterOrDigit() || source[j] == '_')) j++
                val word = source.substring(i, j)
                val isTag = lang == Language.XML && source.lastIndexOf('<', i) >= 0 &&
                    source.substring(source.lastIndexOf('<', i), i).none { it == '>' || it == ' ' }
                val color = when {
                    lang == Language.XML && isTag -> c.tag
                    KEYWORDS.contains(word) -> c.keyword
                    else -> null
                }
                if (color != null) {
                    builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = color))
                    builder.append(word); builder.pop()
                } else builder.append(word)
                i = j
            }
            else -> { builder.append(ch); i++ }
        }
    }
    return builder.toAnnotatedString()
}

private fun appendPlain(
    source: String, lang: Language, c: SyntaxColors, builder: AnnotatedString.Builder,
) {
    if (lang == Language.PLAIN) { builder.append(source); return }
    val lines = source.split('\n')
    lines.forEachIndexed { index, line ->
        val trimmed = line.trimStart()
        if (trimmed.startsWith("#") || trimmed.startsWith("!")) {
            builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.comment))
            builder.append(line); builder.pop()
        } else {
            val eq = line.indexOf('=')
            if (eq > 0) {
                builder.pushStyle(androidx.compose.ui.text.SpanStyle(color = c.keyword))
                builder.append(line.substring(0, eq)); builder.pop()
                builder.append(line.substring(eq))
            } else builder.append(line)
        }
        if (index < lines.lastIndex) builder.append('\n')
    }
}

