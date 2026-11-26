package com.xiaoyumi.droidbuild.ui.screens

import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.ui.AppViewModel
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** One version folder inside android-sdk/platforms or android-sdk/ndk. */
private data class VersionFolder(
    val dir: File,
    val name: String,
    val builtIn: Boolean,
    val size: Long? = null,
    val checked: Boolean = false,
)

/**
 * "释放空间": archives / tmp / SDK platforms / NDK revisions.
 *
 * SDK and NDK categories start collapsed and unchecked. Expanding lists their version folders
 * only (files are ignored) and measures each one. Folders installed through the setup wizard are
 * flagged as built-in: the category checkbox never selects them, and a delete attempt that
 * includes one is stopped by a warning dialog instead of breaking the toolchain.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageCleanupScreen(vm: AppViewModel, onBack: () -> Unit) {
    val env = vm.envManager
    var archives by remember { mutableStateOf(true) }
    var tmp by remember { mutableStateOf(true) }
    var archivesSize by remember { mutableStateOf<Long?>(null) }
    var tmpSize by remember { mutableStateOf<Long?>(null) }

    var sdkExpanded by remember { mutableStateOf(false) }
    var ndkExpanded by remember { mutableStateOf(false) }
    var sdkFolders by remember { mutableStateOf<List<VersionFolder>?>(null) }
    var ndkFolders by remember { mutableStateOf<List<VersionFolder>?>(null) }

    var busy by remember { mutableStateOf(false) }
    var freed by remember { mutableStateOf<Long?>(null) }
    var blocked by remember { mutableStateOf<List<VersionFolder>?>(null) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val msgExpandFirst = stringResource(R.string.cleanup_expand_first)
    val msgNoSelectable = stringResource(R.string.cleanup_no_selectable)
    val msgAllBuiltin = stringResource(R.string.cleanup_all_builtin)
    val scroll = rememberScrollState()

    fun builtInPlatform(dir: File): Boolean {
        val api = dir.name.removePrefix("android-").substringBefore('.').toIntOrNull() ?: return false
        return env.isDone("platform.$api")
    }

    // The NDK installed by the wizard is the one its profile script points at.
    val installedNdkPath = remember {
        runCatching {
            File(env.prefix, "etc/profile.d/ndk.sh").readText()
        }.getOrNull()
            ?.let { Regex("ANDROID_NDK_HOME='([^']+)'").find(it)?.groupValues?.get(1) }
    }

    fun builtInNdk(dir: File): Boolean {
        if (!env.isDone("ndk")) return false
        val path = installedNdkPath
        if (path != null) return dir.absolutePath == path
        return dir.absolutePath == env.ndkHome()?.absolutePath
    }

    suspend fun scan(dir: File, ndk: Boolean): List<VersionFolder> = withContext(Dispatchers.IO) {
        if (!dir.isDirectory) return@withContext emptyList()
        dir.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedByDescending { it.name }
            ?.map { VersionFolder(it, it.name, if (ndk) builtInNdk(it) else builtInPlatform(it)) }
            ?: emptyList()
    }

    suspend fun measure(
        current: List<VersionFolder>,
        onUpdate: (List<VersionFolder>) -> Unit,
    ) {
        current.forEachIndexed { index, folder ->
            val size = withContext(Dispatchers.IO) { folderSize(folder.dir) }
            onUpdate(
                current.mapIndexed { i, f ->
                    if (i == index) f.copy(size = size) else f
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        scope.launch {
            val sizes = withContext(Dispatchers.IO) {
                folderSize(env.archives) to folderSize(env.tmp)
            }
            archivesSize = sizes.first
            tmpSize = sizes.second
        }
    }

    fun refreshSdk() {
        sdkFolders = null
        scope.launch {
            val list = scan(env.platformsDir, ndk = false)
            sdkFolders = list
            measure(list) { sdkFolders = it }
        }
    }

    fun refreshNdk() {
        ndkFolders = null
        scope.launch {
            val list = scan(env.ndkRoot, ndk = true)
            ndkFolders = list
            measure(list) { ndkFolders = it }
        }
    }

    // Categories are only visually collapsed; their contents are always loaded so the
    // header checkbox can select/clear them without expanding first.
    LaunchedEffect(Unit) {
        refreshSdk()
        refreshNdk()
    }

    fun toggleSdk(index: Int) {
        sdkFolders = sdkFolders?.mapIndexed { i, f ->
            if (i == index) f.copy(checked = !f.checked) else f
        }
    }

    fun toggleNdk(index: Int) {
        ndkFolders = ndkFolders?.mapIndexed { i, f ->
            if (i == index) f.copy(checked = !f.checked) else f
        }
    }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    /** Master checkbox only ever selects deletable rows; otherwise explain why nothing happened. */
    fun masterToggle(list: List<VersionFolder>?, apply: (List<VersionFolder>) -> Unit) {
        if (list == null) {
            notify(msgExpandFirst)
            return
        }
        if (list.isEmpty()) {
            notify(msgNoSelectable)
            return
        }
        if (list.none { !it.builtIn }) {
            notify(msgAllBuiltin)
            return
        }
        val allDeletableChecked = list.filterNot { it.builtIn }.all { it.checked }
        apply(list.map { it.copy(checked = !allDeletableChecked && !it.builtIn) })
    }

    fun masterToggleSdk() = masterToggle(sdkFolders) { sdkFolders = it }

    fun masterToggleNdk() = masterToggle(ndkFolders) { ndkFolders = it }

    val selectedFolders = (sdkFolders ?: emptyList()) + (ndkFolders ?: emptyList())
    val selectedBuiltIn = selectedFolders.filter { it.checked && it.builtIn }
    val hasSelection = archives || tmp || selectedFolders.any { it.checked }
    val sdkTotal = sdkFolders?.mapNotNull { it.size }?.takeIf { it.isNotEmpty() }?.sum()
    val ndkTotal = ndkFolders?.mapNotNull { it.size }?.takeIf { it.isNotEmpty() }?.sum()

    fun doDelete() {
        if (busy) return
        busy = true
        val sdkSel = sdkFolders?.filter { it.checked } ?: emptyList()
        val ndkSel = ndkFolders?.filter { it.checked } ?: emptyList()
        scope.launch {
            val removed = withContext(Dispatchers.IO) {
                var sum = 0L
                if (archives) sum += clearFolder(env.archives)
                if (tmp) sum += clearFolder(env.tmp)
                sdkSel.forEach { sum += deleteFolder(it.dir) }
                ndkSel.forEach { sum += deleteFolder(it.dir) }
                sum
            }
            busy = false
            freed = removed
            val sizes = withContext(Dispatchers.IO) {
                folderSize(env.archives) to folderSize(env.tmp)
            }
            archivesSize = sizes.first
            tmpSize = sizes.second
            refreshSdk()
            refreshNdk()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tool_cleanup)) },
                navigationIcon = {
                    TooltipIconButton(stringResource(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScrollBar(scroll)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CleanupRow(
                label = stringResource(R.string.cleanup_archives),
                hint = stringResource(R.string.cleanup_archives_desc),
                checked = archives,
                onChecked = { archives = it },
                size = archivesSize,
            )
            CleanupRow(
                label = stringResource(R.string.cleanup_tmp),
                hint = stringResource(R.string.cleanup_tmp_desc),
                checked = tmp,
                onChecked = { tmp = it },
                size = tmpSize,
            )

            VersionCategoryCard(
                title = stringResource(R.string.cleanup_sdk),
                hint = stringResource(R.string.cleanup_sdk_desc),
                expanded = sdkExpanded,
                onExpand = { sdkExpanded = !sdkExpanded },
                checked = sdkFolders?.any { it.checked } == true,
                onMasterChecked = { masterToggleSdk() },
                totalSize = sdkTotal,
                folders = sdkFolders,
                emptyText = stringResource(R.string.cleanup_empty),
                onToggle = { toggleSdk(it) },
            )

            VersionCategoryCard(
                title = stringResource(R.string.cleanup_ndk),
                hint = stringResource(R.string.cleanup_ndk_desc),
                expanded = ndkExpanded,
                onExpand = { ndkExpanded = !ndkExpanded },
                checked = ndkFolders?.any { it.checked } == true,
                onMasterChecked = { masterToggleNdk() },
                totalSize = ndkTotal,
                folders = ndkFolders,
                emptyText = stringResource(R.string.cleanup_empty),
                onToggle = { toggleNdk(it) },
            )

            if (archivesSize == null || tmpSize == null) {
                Text(
                    stringResource(R.string.cleanup_counting),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick = {
                    if (selectedBuiltIn.isNotEmpty()) {
                        blocked = selectedBuiltIn
                    } else {
                        doDelete()
                    }
                },
                enabled = hasSelection && !busy,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Icon(Icons.Filled.DeleteSweep, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.cleanup_delete))
            }
        }
    }

    freed?.let { bytes ->
        // Resolve strings outside the dialog slots: the dialog window can resolve resources
        // against the system locale instead of the in-app language.
        val doneTitle = stringResource(R.string.cleanup_done_title)
        val doneText = stringResource(R.string.cleanup_done_text, formatSize(bytes))
        val closeLabel = stringResource(R.string.common_close)
        AppAlertDialog(
            onDismissRequest = { freed = null },
            icon = { Icon(Icons.Filled.CleaningServices, null) },
            title = { Text(doneTitle) },
            text = { Text(doneText) },
            confirmButton = {
                TextButton(onClick = { freed = null }) {
                    Text(closeLabel)
                }
            },
        )
    }

    blocked?.let { list ->
        val sdkBlocked = list.filter { !it.dir.absolutePath.startsWith(env.ndkRoot.absolutePath) }
        val ndkBlocked = list.filter { it.dir.absolutePath.startsWith(env.ndkRoot.absolutePath) }
        val blockedTitle = stringResource(R.string.cleanup_builtin_title)
        val blockedText = stringResource(R.string.cleanup_builtin_text)
        val understood = stringResource(R.string.cleanup_understood)
        val sdkGroup = if (sdkBlocked.isEmpty()) null else stringResource(
            R.string.cleanup_builtin_group,
            stringResource(R.string.cleanup_sdk),
            sdkBlocked.joinToString("\n") { it.name },
        )
        val ndkGroup = if (ndkBlocked.isEmpty()) null else stringResource(
            R.string.cleanup_builtin_group,
            stringResource(R.string.cleanup_ndk),
            ndkBlocked.joinToString("\n") { it.name },
        )
        AppAlertDialog(
            onDismissRequest = { blocked = null },
            icon = { Icon(Icons.Filled.Lock, null) },
            title = { Text(blockedTitle) },
            text = {
                Column {
                    Text(blockedText)
                    if (sdkGroup != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(sdkGroup)
                    }
                    if (ndkGroup != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(ndkGroup)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { blocked = null }) {
                    Text(understood)
                }
            },
        )
    }
}

/**
 * Height animation for the expandable category body: motion starts fast and decelerates hard,
 * then overshoots a little past the measured content height and springs back into place.
 * The body is always measured unconstrained so its natural height is known before animating.
 */
@Composable
private fun AnimatedExpand(
    expanded: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    var contentHeight by remember { mutableIntStateOf(0) }
    val height = remember { Animatable(0f) }
    LaunchedEffect(expanded, contentHeight) {
        if (expanded && contentHeight == 0) return@LaunchedEffect
        height.animateTo(
            targetValue = if (expanded) contentHeight.toFloat() else 0f,
            animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    Constraints(
                        minWidth = constraints.minWidth,
                        maxWidth = constraints.maxWidth,
                        minHeight = 0,
                        maxHeight = Constraints.Infinity,
                    ),
                )
                if (placeable.height != contentHeight) contentHeight = placeable.height
                val visible = height.value.roundToInt().coerceAtLeast(0)
                layout(placeable.width, visible) { placeable.place(0, 0) }
            },
        content = content,
    )
}

@Composable
private fun VersionCategoryCard(
    title: String,
    hint: String,
    expanded: Boolean,
    onExpand: () -> Unit,
    checked: Boolean,
    onMasterChecked: () -> Unit,
    totalSize: Long?,
    folders: List<VersionFolder>?,
    emptyText: String,
    onToggle: (Int) -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onExpand() }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = checked, onCheckedChange = { onMasterChecked() })
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(hint, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    totalSize?.let { formatSize(it) }
                        ?: if (folders == null) stringResource(R.string.cleanup_counting_short) else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val chevronRotation by animateFloatAsState(
                    targetValue = if (expanded) 180f else 0f,
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
                    label = "cleanup-chevron",
                )
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    null,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }
            AnimatedExpand(expanded) {
                HorizontalDivider()
                when {
                    folders == null -> Row(Modifier.padding(16.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.cleanup_counting_short))
                    }
                    folders.isEmpty() -> Text(
                        emptyText,
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> folders.forEachIndexed { i, folder ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(i) }
                                .padding(start = 24.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = folder.checked,
                                onCheckedChange = { onToggle(i) },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(folder.name, style = MaterialTheme.typography.bodyMedium)
                                if (folder.builtIn) {
                                    Text(
                                        stringResource(R.string.cleanup_builtin_tag),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                            if (folder.builtIn) {
                                Icon(
                                    Icons.Filled.Lock, null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                folder.size?.let { formatSize(it) }
                                    ?: stringResource(R.string.cleanup_counting_short),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanupRow(
    label: String,
    hint: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    size: Long?,
) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = onChecked)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(hint, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                size?.let { formatSize(it) } ?: stringResource(R.string.cleanup_counting_short),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun folderSize(dir: File): Long {
    if (!dir.exists()) return 0L
    var total = 0L
    dir.walkTopDown().forEach { f ->
        if (f.isFile) total += f.length()
    }
    return total
}

/** Deletes everything inside [dir] but keeps the directory itself; returns the freed bytes. */
private fun clearFolder(dir: File): Long {
    if (!dir.exists()) {
        dir.mkdirs()
        return 0L
    }
    var freed = 0L
    dir.listFiles()?.forEach { child ->
        if (child.isFile) freed += child.length() else freed += folderSize(child)
        child.deleteRecursively()
    }
    dir.mkdirs()
    return freed
}

/** Removes a whole version folder; returns its size. */
private fun deleteFolder(dir: File): Long {
    val size = if (dir.exists()) folderSize(dir) else 0L
    dir.deleteRecursively()
    return size
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
