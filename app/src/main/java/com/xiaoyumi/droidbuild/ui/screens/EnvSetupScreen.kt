package com.xiaoyumi.droidbuild.ui.screens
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
import com.xiaoyumi.droidbuild.core.DownloadService
import com.xiaoyumi.droidbuild.core.ToolManifest
import com.xiaoyumi.droidbuild.data.EnvConfig
import com.xiaoyumi.droidbuild.ui.AppViewModel
import kotlinx.coroutines.launch

/**
 * Toolchain selection for one environment.
 *
 * @param editing true when modifying an existing environment: obsolete components are pruned.
 * @param allowBack false only for the very first configuration of the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnvSetupScreen(
    vm: AppViewModel,
    onNext: () -> Unit,
    allowBack: Boolean = false,
    editing: Boolean = false,
    onBack: () -> Unit = {},
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val formScroll = rememberScrollState()
    val context = LocalContext.current
    val stored = vm.envConfig.value
    var jdk by remember { mutableStateOf(stored.jdkVersion) }
    var sdks by remember { mutableStateOf(stored.sdkApis.sortedDescending()) }
    var aapt2 by remember { mutableStateOf(stored.includeAapt2) }
    var ndk by remember { mutableStateOf(stored.includeNdk) }
    var region by remember { mutableStateOf(stored.sourceRegion) }
    var agp by remember { mutableStateOf(stored.agpVersion) }
    var sdkPicker by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val agpChoice = ToolManifest.AGP_CHOICES.firstOrNull { it.agp == agp }
        ?: ToolManifest.AGP_CHOICES.first()
    val gradleVer = agpChoice.gradle

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(if (editing) s(R.string.edit_environment_config) else s(R.string.select_environment)) },
                navigationIcon = {
                    if (allowBack) {
                        TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, s(R.string.common_back))
                        }
                    }
                },
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScrollBar(formScroll).verticalScroll(formScroll),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (editing) {
                Text(
                    s(R.string.confirm_redownload_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // Gradle — mandatory, locked; version matched to the selected AGP.
            OptionCard(
                icon = Icons.Filled.Build,
                title = "Gradle $gradleVer",
                subtitle = s(R.string.required_component),
                trailing = { Icon(Icons.Filled.Lock, null) },
            )

            SectionLabel(s(R.string.agp_version))
            var agpExpanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = agpExpanded,
                onExpandedChange = { agpExpanded = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = "AGP $agp · ${s(agpChoice.noteRes)}",
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = agpExpanded)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(
                    expanded = agpExpanded,
                    onDismissRequest = { agpExpanded = false },
                ) {
                    ToolManifest.AGP_CHOICES.forEach { choice ->
                        DropdownMenuItem(
                            text = { Text(s(R.string.agp_choice_fmt, choice.agp, s(choice.noteRes), choice.gradle)) },
                            onClick = { agp = choice.agp; agpExpanded = false },
                        )
                    }
                }
            }

            SectionLabel(s(R.string.source_region))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("us" to s(R.string.region_us), "cn" to s(R.string.region_china)).forEachIndexed { i, (id, label) ->
                    SegmentedButton(
                        selected = region == id,
                        onClick = { region = id },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(label) }
                }
            }
            Text(
                if (region == "cn")
                    s(R.string.region_china_hint)
                else
                    s(R.string.region_us_hint),
                style = MaterialTheme.typography.bodySmall,
            )

            SectionLabel(s(R.string.jdk_version))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ToolManifest.JDK_CHOICES.forEachIndexed { i, v ->
                    SegmentedButton(
                        selected = jdk == v,
                        onClick = { jdk = v },
                        shape = SegmentedButtonDefaults.itemShape(i, ToolManifest.JDK_CHOICES.size),
                    ) { Text("JDK $v") }
                }
            }
            Text(s(R.string.agp_jdk_hint),
                style = MaterialTheme.typography.bodySmall)

            SectionLabel(s(R.string.sdk_version))
            if (sdks.isEmpty()) {
                Text(s(R.string.sdk_select_one), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
            sdks.sortedDescending().forEach { api ->
                OptionCard(
                    icon = Icons.Filled.DeveloperMode,
                    title = "API $api  ${codeName(api)}",
                    subtitle = "platform android-$api + build-tools ${ToolManifest.buildToolsVersion(api)}",
                    trailing = {
                        TooltipIconButton(tooltip = s(R.string.remove_sdk_fmt, api), onClick = {
                            if (sdks.size > 1) {
                                sdks = sdks - api
                            } else {
                                scope.launch {
                                    snackbar.showSnackbar(s(R.string.sdk_min_one))
                                }
                            }
                        }) { Icon(Icons.Filled.Close, s(R.string.remove_api_fmt, api)) }
                    },
                )
            }
            val availableApis = ToolManifest.SUPPORTED_APIS.filterNot { it in sdks }
            ExposedDropdownMenuBox(
                expanded = sdkPicker,
                onExpandedChange = { if (availableApis.isNotEmpty()) sdkPicker = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = s(R.string.add_sdk),
                    onValueChange = {},
                    readOnly = true,
                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = sdkPicker)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                )
                ExposedDropdownMenu(
                    expanded = sdkPicker,
                    onDismissRequest = { sdkPicker = false },
                ) {
                    availableApis.forEach { api ->
                        DropdownMenuItem(
                            text = { Text("API $api  ${codeName(api)}") },
                            onClick = { sdks = sdks + api; sdkPicker = false },
                        )
                    }
                }
            }

            SectionLabel(s(R.string.native_build_tools))
            OptionCard(
                icon = Icons.Filled.Architecture,
                title = "aapt2 / d8 / apksigner",
                subtitle = s(R.string.resource_dex_sign),
                trailing = {
                    Switch(checked = aapt2, onCheckedChange = { aapt2 = it })
                },
            )

            SectionLabel(s(R.string.ndk_section))
            OptionCard(
                icon = Icons.Filled.Terminal,
                title = s(R.string.ndk_enable),
                subtitle = s(R.string.ndk_desc),
                trailing = {
                    Switch(checked = ndk, onCheckedChange = { ndk = it })
                },
            )
            Text(s(R.string.ndk_hint), style = MaterialTheme.typography.bodySmall)

            Button(
                enabled = sdks.isNotEmpty(),
                onClick = {
                    val cfg = EnvConfig(
                        installed = false,
                        gradleVersion = gradleVer,
                        agpVersion = agp,
                        jdkVersion = jdk,
                        sdkApis = sdks.sortedDescending(),
                        includeAapt2 = aapt2,
                        includeNdk = ndk,
                        sourceRegion = region,
                        installPath = "",
                    )
                    if (editing) vm.applyEnvChanges(cfg) else vm.commitPendingEnvironment(cfg)
                    DownloadService.start(context, cfg)
                    onNext()
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) { Text(if (editing) s(R.string.confirm_redownload) else s(R.string.next_step)) }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun OptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    trailing: @Composable (() -> Unit)?,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            trailing?.invoke()
        }
    }
}

@androidx.compose.runtime.Composable
private fun codeName(api: Int) = when (api) {
    37 -> stringResource(R.string.common_preview)
    36 -> "Android 16"
    35 -> "15"
    34 -> "14"
    33 -> "13"
    32 -> "12L"
    31 -> "12"
    30 -> "11"
    29 -> "10"
    28 -> "Pie 9"
    26 -> "O 8.0"
    21 -> "Lollipop 5.0"
    else -> ""
}
