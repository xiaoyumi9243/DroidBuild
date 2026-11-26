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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import com.xiaoyumi.droidbuild.ui.components.lazyScrollBar
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.data.EnvironmentInfo
import com.xiaoyumi.droidbuild.ui.AppViewModel

/**
 * Environment manager: several fully isolated toolchains (own Termux prefix, JDK, Gradle and
 * Android SDK). Switching here changes what every build and the terminal uses.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EnvironmentScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onNeedSetup: (String) -> Unit,
    onEditConfig: () -> Unit = {},
    onResetting: () -> Unit = {},
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val envListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val environments: List<EnvironmentInfo> by vm.environments.collectAsState()
    val activeId: String by vm.activeEnvId.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<EnvironmentInfo?>(null) }
    var resetTarget by remember { mutableStateOf<EnvironmentInfo?>(null) }
    var actionTarget by remember { mutableStateOf<EnvironmentInfo?>(null) }

    val notice by vm.notice.collectAsState()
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
                title = { Text(s(R.string.environment_management)) },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(s(R.string.new_environment)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Text(
                    s(R.string.env_intro1) +
                        s(R.string.env_intro2),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp),
                )
            }

            LazyColumn(
                state = envListState,
                modifier = Modifier.lazyScrollBar(envListState),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = environments, key = { it.id }) { env ->
                    EnvironmentCard(
                        env = env,
                        active = env.id == activeId,
                        installed = vm.isEnvInstalled(env.id),
                        summary = vm.envSummary(env.id),
                        onClick = { actionTarget = env },
                        onLongClick = { deleteTarget = env },
                    )
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        AppAlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(s(R.string.new_environment)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(s(R.string.environment_name)) },
                        placeholder = { Text(s(R.string.example_sdk)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        s(R.string.new_env_empty),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        showCreate = false
                        // Only remember the name; the env is created later on the setup
                        // screen's next step, so backing out or rotating leaves no half env.
                        vm.prepareEnvironment(name.trim())
                        onNeedSetup(vm.activeEnvId.value)
                    },
                ) { Text(s(R.string.create_and_config)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text(s(R.string.common_cancel)) }
            },
        )
    }

    actionTarget?.let { target ->
        val isActive = target.id == activeId
        // BasicAlertDialog gives a plain white surface we lay out ourselves, so the action
        // list can be full-width, evenly spaced rows instead of cramped button columns.
        AppBasicAlertDialog(
            onDismissRequest = { actionTarget = null },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text(target.name, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isActive) s(R.string.current_environment)
                        else s(R.string.switch_environment_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                    Spacer(Modifier.height(12.dp))

                    if (!isActive) {
                        DialogActionRow(
                            icon = Icons.Filled.SwapHoriz,
                            label = s(R.string.switch_environment),
                            onClick = {
                                vm.switchEnvironment(target.id)
                                actionTarget = null
                                if (vm.envConfig.value.installed) onBack()
                                else onNeedSetup(target.id)
                            },
                        )
                    }
                    DialogActionRow(
                        icon = Icons.Filled.Tune,
                        label = s(R.string.edit_config),
                        onClick = {
                            if (!isActive) vm.switchEnvironment(target.id)
                            actionTarget = null
                            onEditConfig()
                        },
                    )
                    DialogActionRow(
                        icon = Icons.Filled.RestartAlt,
                        label = s(R.string.reset_environment),
                        onClick = {
                            actionTarget = null
                            resetTarget = target
                        },
                    )
                    DialogActionRow(
                        icon = Icons.Filled.Delete,
                        label = s(R.string.delete_environment),
                        destructive = true,
                        onClick = {
                            actionTarget = null
                            deleteTarget = target
                        },
                    )

                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = { actionTarget = null },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(s(R.string.common_close)) }
                }
            }
        }
    }

    resetTarget?.let { target ->
        AppAlertDialog(
            onDismissRequest = { resetTarget = null },
            title = { Text(s(R.string.reset_environment)) },
            text = {
                Text(
                    s(R.string.reset_hint, target.name) +
                        s(R.string.reset_hint2),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    resetTarget = null
                    if (target.id != activeId) vm.switchEnvironment(target.id)
                    vm.resetEnvironment()
                    onResetting()
                }) { Text(s(R.string.reset_redownload)) }
            },
            dismissButton = {
                TextButton(onClick = { resetTarget = null }) { Text(s(R.string.common_cancel)) }
            },
        )
    }

    deleteTarget?.let { target ->
        AppAlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(s(R.string.delete_environment)) },
            text = {
                Text(
                    s(R.string.delete_env_line1, target.name) +
                        s(R.string.irreversible),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteEnvironment(target)
                    deleteTarget = null
                }) { Text(s(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(s(R.string.common_cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EnvironmentCard(
    env: EnvironmentInfo,
    active: Boolean,
    installed: Boolean,
    summary: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = if (active) CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ) else CardDefaults.elevatedCardColors(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (active) Icons.Filled.CheckCircle else Icons.Filled.Layers,
                null,
                tint = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(env.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    s(R.string.env_dir_fmt, env.id),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    when {
                        active && installed -> s(R.string.active_installed)
                        active -> s(R.string.active_not_installed)
                        else -> s(R.string.common_tap_switch)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@Composable
private fun DialogActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = tint)
            Spacer(Modifier.width(16.dp))
            Text(label, color = tint, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
