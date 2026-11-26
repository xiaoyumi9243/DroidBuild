package com.xiaoyumi.droidbuild.ui.screens

import com.xiaoyumi.droidbuild.ui.AppBasicAlertDialog
import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.xiaoyumi.droidbuild.ui.components.lazyScrollBar
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.xiaoyumi.droidbuild.data.ProjectInfo
import com.xiaoyumi.droidbuild.ui.AppViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: AppViewModel,
    onCreate: () -> Unit,
    onOpen: (String) -> Unit,
    onTerminal: () -> Unit = {},
    onToolbox: () -> Unit = {},
    onKeystores: () -> Unit = {},
    onEnvironments: () -> Unit = {},
    onSafHelp: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
    var showSafDialog by remember { mutableStateOf(false) }

    val environments by vm.environments.collectAsState()
    val activeId by vm.activeEnvId.collectAsState()
    val envName = environments.firstOrNull { it.id == activeId }?.name ?: s(R.string.default_environment)
    val projects: List<ProjectInfo> by vm.projects.collectAsState()
    val cfg: com.xiaoyumi.droidbuild.data.EnvConfig by vm.envConfig.collectAsState()

    // Long-pressed project: shows a menu with a destructive delete action.
    var menuTarget by remember { mutableStateOf<ProjectInfo?>(null) }
    var editTarget by remember { mutableStateOf<ProjectInfo?>(null) }
    var confirmDelete by remember { mutableStateOf<ProjectInfo?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    fun openSafPicker() {
        val initial = android.provider.DocumentsContract.buildDocumentUri(
            "com.xiaoyumi.droidbuild.files", "root"
        )
        val intent = android.content.Intent(
            android.content.Intent.ACTION_OPEN_DOCUMENT
        ).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, initial)
        }
        // LocalContext is a configuration context (see LanguageRoot) and cannot start an
        // activity itself: resolve the hosting Activity first, fall back to a NEW_TASK launch.
        val activity = com.xiaoyumi.droidbuild.ui.findActivityOf(context)
        val ok = if (activity != null) {
            runCatching { activity.startActivity(intent) }.isSuccess
        } else {
            runCatching {
                context.applicationContext.startActivity(
                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.isSuccess
        }
        if (!ok) {
            scope.launch { snackbar.showSnackbar(s(R.string.saf_open_failed)) }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("DroidBuild") },
                actions = {
                    // One overflow menu keeps the bar tidy; every entry keeps its icon.
                    var overflow by remember { mutableStateOf(false) }
                    TooltipIconButton(s(R.string.open_menu), onClick = { overflow = true }) {
                        Icon(Icons.Filled.MoreVert, s(R.string.common_more))
                    }
                    DropdownMenu(overflow, { overflow = false }) {
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Folder, null) },
                            text = { Text(s(R.string.browse_files)) },
                            onClick = {
                                overflow = false
                                if (vm.prefsRef.safHintHidden()) openSafPicker()
                                else showSafDialog = true
                            },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Layers, null) },
                            text = { Text(s(R.string.environment_management)) },
                            onClick = { overflow = false; onEnvironments() },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Key, null) },
                            text = { Text(s(R.string.keystore)) },
                            onClick = { overflow = false; onKeystores() },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Terminal, null) },
                            text = { Text(s(R.string.terminal)) },
                            onClick = { overflow = false; onTerminal() },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Build, null) },
                            text = { Text(s(R.string.toolbox)) },
                            onClick = { overflow = false; onToolbox() },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Filled.Settings, null) },
                            text = { Text(s(R.string.settings)) },
                            onClick = { overflow = false; onSettings() },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        },

        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreate,
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(s(R.string.new_project)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // Environment summary.
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            s(R.string.env_name_fmt, envName),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            "AGP ${cfg.agpVersion} · JDK ${cfg.jdkVersion} · Gradle ${cfg.gradleVersion} · SDK " +
                                cfg.sdkApis.sortedDescending().joinToString("/"),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(onClick = onEnvironments) { Text(s(R.string.common_switch)) }
                }
            }

            Text(
                s(R.string.existing_projects),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(16.dp),
            )

            if (projects.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.FolderOpen, null, Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(12.dp))
                        Text(s(R.string.no_projects),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                LazyColumn(
                    state = homeListState,
                    modifier = Modifier.lazyScrollBar(homeListState),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = projects, key = { p: ProjectInfo -> p.name }) { p ->
                        Box {
                            ElevatedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = { onOpen(p.name) },
                                        onLongClick = { menuTarget = p },
                                    ),
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (p.empty) Icons.Filled.FolderOpen else Icons.Filled.Code,
                                        null, tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(16.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(p.name, style = MaterialTheme.typography.labelLarge)
                                        // An empty project has no template, so it carries no
                                        // package/SDK/language metadata worth showing.
                                        if (!p.empty) {
                                            Text(p.packageName, style = MaterialTheme.typography.bodyMedium)
                                            Text("minSdk ${p.minSdk} · ${p.language}${if (p.useCompose) " · Compose" else ""}",
                                                style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    Icon(Icons.Filled.ChevronRight, null)
                                }
                            }
                            DropdownMenu(
                                expanded = menuTarget?.name == p.name,
                                onDismissRequest = { menuTarget = null },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(s(R.string.edit_project)) },
                                    leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                    onClick = {
                                        menuTarget = null
                                        editTarget = p
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s(R.string.delete_project)) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.Delete, null,
                                            tint = MaterialTheme.colorScheme.error)
                                    },
                                    onClick = {
                                        menuTarget = null
                                        confirmDelete = p
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { target ->
        AppAlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(s(R.string.delete_project)) },
            text = {
                Text(s(R.string.delete_project_hint, target.name))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch {
                        val result = vm.deleteProject(target)
                        snackbar.showSnackbar(
                            result.fold(
                                onSuccess = { s(R.string.project_deleted_fmt, target.name) },
                                onFailure = { s(R.string.delete_failed_fmt, it.message) },
                            )
                        )
                    }
                }) {
                    Text(s(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(s(R.string.common_cancel)) }
            },
        )
    }
    editTarget?.let { original ->
        EditProjectDialog(
            original = original,
            onCancel = { editTarget = null },
            onSave = { updated ->
                scope.launch {
                    val result = vm.updateProject(original, updated)
                    editTarget = null
                    snackbar.showSnackbar(
                        result.fold(
                            onSuccess = { s(R.string.project_updated_fmt, updated.name) },
                            onFailure = { s(R.string.project_update_failed_fmt, it.message) },
                        )
                    )
                }
            },
        )
    }

    if (showSafDialog) {
        var dontShow by remember { mutableStateOf(false) }
        AppBasicAlertDialog(
            onDismissRequest = { showSafDialog = false },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(s(R.string.browse_files), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        s(R.string.saf_line1) +
                            s(R.string.saf_line2),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = dontShow, onCheckedChange = { dontShow = it })
                        Text(s(R.string.dont_show_again))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { showSafDialog = false }) { Text(s(R.string.common_cancel)) }
                        TextButton(onClick = {
                            vm.prefsRef.setSafHintHidden(dontShow)
                            showSafDialog = false
                            openSafPicker()
                        }) { Text(s(R.string.common_confirm)) }
                        TextButton(onClick = {
                            vm.prefsRef.setSafHintHidden(dontShow)
                            showSafDialog = false
                            onSafHelp()
                        }) { Text(s(R.string.view_tutorial)) }
                    }
                }
            }
        }
    }

}

/**
 * Edits project metadata. Package name and language are immutable and shown disabled. The
 * path can be changed, in which case the ViewModel physically moves the project directory.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProjectDialog(
    original: ProjectInfo,
    onCancel: () -> Unit,
    onSave: (ProjectInfo) -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var name by remember { mutableStateOf(original.name) }
    var minSdk by remember { mutableIntStateOf(original.minSdk) }
    var targetSdk by remember { mutableIntStateOf(original.targetSdk) }
    var path by remember { mutableStateOf(original.path) }
    var error by remember { mutableStateOf<String?>(null) }

    AppBasicAlertDialog(onDismissRequest = onCancel) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(s(R.string.edit_project), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    name, { name = it },
                    label = { Text(s(R.string.project_name)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                Spacer(Modifier.height(8.dp))

                if (!original.empty) {
                // Package name: immutable.
                OutlinedTextField(
                    original.packageName, {},
                    label = { Text(s(R.string.app_package)) },
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                Spacer(Modifier.height(8.dp))

                Text("minSdk = $minSdk", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = minSdk.toFloat(),
                    onValueChange = {
                        minSdk = it.toInt()
                        if (minSdk > targetSdk) targetSdk = minSdk
                    },
                    valueRange = 21f..original.compileSdk.toFloat(),
                    steps = (original.compileSdk - 22).coerceAtLeast(0),
                )
                Text("targetSdk = $targetSdk", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = targetSdk.toFloat(),
                    onValueChange = {
                        targetSdk = it.toInt().coerceIn(minSdk, original.compileSdk)
                    },
                    valueRange = 21f..original.compileSdk.toFloat(),
                    steps = (original.compileSdk - 22).coerceAtLeast(0),
                )
                }

                OutlinedTextField(
                    path, { path = it },
                    label = { Text(s(R.string.project_path)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )

                if (!original.empty) {
                Spacer(Modifier.height(8.dp))
                // Language: immutable.
                OutlinedTextField(
                    original.language, {},
                    label = { Text(s(R.string.language)) },
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                }

                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text(s(R.string.common_cancel)) }
                    TextButton(onClick = {
                        when {
                            name.isBlank() -> error = s(R.string.project_name)
                            minSdk > targetSdk -> error = s(R.string.sdk_order_invalid)
                            else -> onSave(
                                original.copy(
                                    name = name.trim(),
                                    minSdk = minSdk,
                                    targetSdk = targetSdk,
                                    path = path.trim(),
                                )
                            )
                        }
                    }) { Text(s(R.string.common_save)) }
                }
            }
        }
    }
}

