package com.xiaoyumi.droidbuild.ui.screens

import com.xiaoyumi.droidbuild.ui.AppBasicAlertDialog
import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.data.ProjectInfo
import com.xiaoyumi.droidbuild.ui.AppViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewProjectScreen(vm: AppViewModel, onCreated: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val formScroll = rememberScrollState()
    // Any platform installed in this environment can be used as compileSdk.
    val installedSdks = vm.envConfig.value.sdkApis.sortedDescending().ifEmpty { listOf(36) }
    var compileSdk by remember { mutableIntStateOf(installedSdks.first()) }
    // Only the initial prefilled name avoids collisions: if MyApp already exists, suggest
    // MyApp2, MyApp3... Once the user edits the field, it is never auto-renamed.
    val defaultName = remember {
        val base = "MyApp"
        var candidate = base
        var suffix = 2
        while (java.io.File(vm.projectsRootPath, candidate).exists()) {
            candidate = base + suffix
            suffix++
        }
        candidate
    }
    var name by remember { mutableStateOf(defaultName) }
    var pkg by remember { mutableStateOf("com.example.myapp") }
    var minSdk by remember { mutableIntStateOf(24) }
    // targetSdk defaults to compileSdk and must always stay within [minSdk, compileSdk].
    var targetSdk by remember { mutableIntStateOf(compileSdk) }
    var path by remember { mutableStateOf("${vm.projectsRootPath}/$defaultName") }
    var language by remember { mutableStateOf("kotlin") }
    // Compose is opt-in and defaults off. It is only meaningful with Kotlin.
    var compose by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showEmptyDialog by remember { mutableStateOf(false) }
    var showAiDialog by remember { mutableStateOf(false) }

    // Keep path in sync with the name until the user edits it.
    var pathTouched by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s(R.string.new_project)) },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScrollBar(formScroll).verticalScroll(formScroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Prominent empty-project card at the very top of the content area.
            ElevatedCard(
                onClick = { showEmptyDialog = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.CreateNewFolder, null,
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s(R.string.empty_project),
                            style = MaterialTheme.typography.titleMedium)
                        Text(s(R.string.empty_project_desc),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Filled.ChevronRight, null)
                }
            }

            // Prominent AI card: describe the app and let the agent build it in the project.
            if (com.xiaoyumi.droidbuild.ai.AiState.enabled) {
                ElevatedCard(
                    onClick = { showAiDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        com.xiaoyumi.droidbuild.ai.AiSparkIcon(Modifier.size(22.dp))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s(R.string.ai_create),
                                style = MaterialTheme.typography.titleMedium)
                            Text(s(R.string.ai_create_desc),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Filled.ChevronRight, null)
                    }
                }
            }

            OutlinedTextField(name, {
                name = it
                if (!pathTouched) path = "${vm.projectsRootPath}/${it.ifBlank { "project" }}"
            }, label = { Text(s(R.string.project_name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)

            OutlinedTextField(pkg, { pkg = it }, label = { Text(s(R.string.app_package)) },
                modifier = Modifier.fillMaxWidth(), singleLine = true)

            Text("minSdk", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = minSdk.toFloat(),
                onValueChange = {
                    minSdk = it.toInt()
                    // minSdk may never exceed targetSdk, so raise target along with it.
                    if (minSdk > targetSdk) targetSdk = minSdk
                },
                valueRange = 21f..compileSdk.toFloat(),
                steps = (compileSdk - 22).coerceAtLeast(0),
            )
            Text("minSdk = $minSdk")

            Text("targetSdk", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = targetSdk.toFloat(),
                onValueChange = {
                    // The track keeps a fixed span so the thumb never collapses when
                    // minSdk reaches compileSdk; values below minSdk simply snap back.
                    targetSdk = it.toInt().coerceIn(minSdk, compileSdk)
                },
                valueRange = 21f..compileSdk.toFloat(),
                steps = (compileSdk - 22).coerceAtLeast(0),
            )
            Text("targetSdk = $targetSdk")

            Text(s(R.string.compilesdk_hint), style = MaterialTheme.typography.labelLarge)
            var sdkMenu by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = sdkMenu,
                onExpandedChange = { sdkMenu = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = "API $compileSdk",
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = sdkMenu)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(
                    expanded = sdkMenu,
                    onDismissRequest = { sdkMenu = false },
                ) {
                    installedSdks.forEach { api ->
                        DropdownMenuItem(
                            text = { Text("API $api") },
                            onClick = {
                                compileSdk = api
                                // Keep both sliders inside the new compileSdk bound.
                                if (targetSdk > api) targetSdk = api
                                if (minSdk > api) minSdk = api
                                sdkMenu = false
                            },
                        )
                    }
                }
            }

            OutlinedTextField(path, {
                path = it; pathTouched = true
            }, label = { Text(s(R.string.project_path)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)

            Text(s(R.string.language), style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("kotlin", "java").forEachIndexed { i, v ->
                    SegmentedButton(
                        selected = language == v,
                        onClick = {
                            language = v
                            // Compose has no Java support; force it off when Java is chosen.
                            if (v == "java") compose = false
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(if (v == "kotlin") "Kotlin" else "Java") }
                }
            }

            ElevatedCard(Modifier.fillMaxWidth()) {
                val composeEnabled = language == "kotlin"
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Jetpack Compose", style = MaterialTheme.typography.labelLarge)
                        Text(
                            if (composeEnabled) s(R.string.declarative_ui)
                            else s(R.string.compose_kotlin_only),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Switch(
                        checked = compose && composeEnabled,
                        enabled = composeEnabled,
                        onCheckedChange = { compose = it },
                    )
                }
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = {
                    val pkgOk = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)+$").matches(pkg)
                    when {
                        name.isBlank() -> error = s(R.string.project_name)
                        !pkgOk -> error = s(R.string.package_invalid)
                        minSdk > targetSdk -> error = s(R.string.sdk_order_invalid)
                        targetSdk > compileSdk -> error = s(R.string.target_above_compile)
                        vm.projects.value.any { it.name == name } -> error = s(R.string.project_name_exists)
                        else -> {
                            val project = ProjectInfo(
                                name = name.trim(), packageName = pkg.trim(),
                                minSdk = minSdk, compileSdk = compileSdk,
                                targetSdk = targetSdk,
                                path = path.trim(), language = language, useCompose = compose,
                            )
                            vm.createProject(project)
                                .onSuccess { onCreated(project.name) }
                                .onFailure { error = it.message }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(s(R.string.create_project)) }
        }
    }

    if (showEmptyDialog) {
        EmptyProjectDialog(
            defaultName = defaultName,
            projectsRoot = vm.projectsRootPath,
            nameExists = { n -> vm.projects.value.any { it.name == n } },
            onCancel = { showEmptyDialog = false },
            onConfirm = { n, p ->
                val project = ProjectInfo(
                    name = n, packageName = "",
                    minSdk = minSdk, compileSdk = compileSdk,
                    targetSdk = targetSdk,
                    path = p, language = language, useCompose = false, empty = true,
                )
                vm.createEmptyProject(project)
                    .onSuccess {
                        showEmptyDialog = false
                        onCreated(project.name)
                    }
                    .onFailure { error = it.message }
            },
        )
    }

    if (showAiDialog) {
        val aiName = remember {
            var candidate = "AIApp"
            var suffix = 2
            while (java.io.File(vm.projectsRootPath, candidate).exists() ||
                vm.projects.value.any { it.name == candidate }
            ) {
                candidate = "AIApp$suffix"
                suffix++
            }
            candidate
        }
        com.xiaoyumi.droidbuild.ai.AiCreateDialog(
            vm = vm,
            defaultName = aiName,
            projectsRoot = vm.projectsRootPath,
            onDismiss = { showAiDialog = false },
            onCreated = { n ->
                showAiDialog = false
                onCreated(n)
            },
        )
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmptyProjectDialog(
    defaultName: String,
    projectsRoot: String,
    nameExists: (String) -> Boolean,
    onCancel: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var n by remember { mutableStateOf(defaultName) }
    var p by remember { mutableStateOf("$projectsRoot/$defaultName") }
    var pathTouched by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    AppBasicAlertDialog(onDismissRequest = onCancel) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(s(R.string.empty_project),
                    style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    n, {
                        n = it
                        if (!pathTouched) p = "$projectsRoot/${it.ifBlank { "project" }}"
                    },
                    label = { Text(s(R.string.project_name)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    p, { p = it; pathTouched = true },
                    label = { Text(s(R.string.project_path)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                err?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text(s(R.string.common_cancel)) }
                    TextButton(onClick = {
                        when {
                            n.isBlank() -> err = s(R.string.project_name)
                            nameExists(n.trim()) -> err = s(R.string.project_name_exists)
                            p.isBlank() -> err = s(R.string.project_path)
                            else -> onConfirm(n.trim(), p.trim())
                        }
                    }) { Text(s(R.string.common_confirm)) }
                }
            }
        }
    }
}

