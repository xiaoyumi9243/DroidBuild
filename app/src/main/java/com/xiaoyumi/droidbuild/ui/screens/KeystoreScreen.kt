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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import com.xiaoyumi.droidbuild.ui.components.lazyScrollBar
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.data.KeystoreInfo
import com.xiaoyumi.droidbuild.ui.AppViewModel

/**
 * Signing key management: generate a new JKS keystore, or import (verify) an existing one.
 * A keystore only becomes usable for release signing after it has been imported successfully.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun KeystoreScreen(vm: AppViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val keyListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val keystores: List<KeystoreInfo> by vm.keystores.collectAsState()
    val busy by vm.busyMessage.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var showCreate by remember { mutableStateOf(false) }
    var importTarget by remember { mutableStateOf<KeystoreInfo?>(null) }
    var actionTarget by remember { mutableStateOf<KeystoreInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<KeystoreInfo?>(null) }
    var exportTarget by remember { mutableStateOf<KeystoreInfo?>(null) }

    // SAF picker for an existing .jks file; it also lands in the s(R.string.not_imported) group.
    val filePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importKeystoreFile(uri)
    }

    // SAF "save as": export any keystore (imported or not) to an arbitrary location.
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument(
            "application/octet-stream"
        )
    ) { uri ->
        val target = exportTarget
        exportTarget = null
        if (uri != null && target != null) vm.exportKeystore(target, uri)
    }

    val pending = keystores.filterNot { it.imported }
    val importedKeys = keystores.filter { it.imported }

    // Surface one-off notices (generation / import results) as a snackbar.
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
                title = { Text(s(R.string.keystore_management)) },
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
                text = { Text(s(R.string.new_keystore)) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        s(R.string.keystore_hint_new) +
                            s(R.string.keystore_hint_verify),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        filePicker.launch(arrayOf("*/*"))
                    }) {
                        Icon(Icons.Filled.FileOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s(R.string.import_jks))
                    }
                }
            }

            if (busy != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(busy ?: "", style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (keystores.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Key, null, Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(12.dp))
                        Text(s(R.string.no_keystore_yet), style = MaterialTheme.typography.bodyMedium)
                        Text(s(R.string.keystore_new_hint),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                LazyColumn(
                    state = keyListState,
                    modifier = Modifier.lazyScrollBar(keyListState),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (pending.isNotEmpty()) {
                        item {
                            Text(s(R.string.not_imported), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error)
                        }
                        items(items = pending, key = { "p-${it.name}" }) { info ->
                            KeystoreCard(
                                info = info,
                                onClick = { importTarget = info },
                                onLongClick = { actionTarget = info },
                            )
                        }
                    }
                    if (importedKeys.isNotEmpty()) {
                        item {
                            Text(s(R.string.imported), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        items(items = importedKeys, key = { "i-${it.name}" }) { info ->
                            KeystoreCard(
                                info = info,
                                // Already imported: no re-import dialog; show the action menu.
                                onClick = { actionTarget = info },
                                onLongClick = { actionTarget = info },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateKeystoreDialog(
            onDismiss = { showCreate = false },
            onConfirm = { name, sp, alias, kp, years, cn, ou, o, l, st, c ->
                showCreate = false
                vm.createKeystore(name, sp, alias, kp, years, cn, ou, o, l, st, c)
            },
        )
    }

    importTarget?.let { info ->
        ImportKeystoreDialog(
            info = info,
            onDismiss = { importTarget = null },
            onConfirm = { sp, alias, kp ->
                importTarget = null
                vm.importKeystore(info, sp, alias, kp)
            },
        )
    }

    // Per-key actions: import (only when not yet imported), export JKS anywhere, delete.
    actionTarget?.let { info ->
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
                    Text(info.name, style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (info.imported) s(R.string.imported_release)
                        else s(R.string.not_imported_verify),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(info.path, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(12.dp))
                    if (!info.imported) {
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                actionTarget = null
                                importTarget = info
                            },
                        ) {
                            Icon(Icons.Filled.Login, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s(R.string.import_verify))
                        }
                    }
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            actionTarget = null
                            exportTarget = info
                            exportLauncher.launch(info.name + ".jks")
                        },
                    ) {
                        Icon(Icons.Filled.FileUpload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s(R.string.export_jks))
                    }
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            actionTarget = null
                            deleteTarget = info
                        },
                    ) {
                        Icon(Icons.Filled.Delete, null, Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(s(R.string.delete_keystore), color = MaterialTheme.colorScheme.error)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { actionTarget = null }) {
                            Text(s(R.string.common_close))
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { info ->
        AppAlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(s(R.string.delete_signing_key)) },
            text = { Text(s(R.string.delete_key_hint, info.name)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteKeystore(info)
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
private fun KeystoreCard(
    info: KeystoreInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (info.imported) Icons.Filled.Verified else Icons.Filled.Key,
                null,
                tint = if (info.imported) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(info.name, style = MaterialTheme.typography.labelLarge)
                Text(
                    if (info.alias.isNotBlank()) s(R.string.alias_fmt, info.alias)
                    else s(R.string.alias_missing),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    if (info.imported) s(R.string.imported)
                    else s(R.string.not_imported_pending),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (info.imported) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                )
            }
            Icon(Icons.Filled.ChevronRight, null)
        }
    }
}

@Composable
private fun CreateKeystoreDialog(
    onDismiss: () -> Unit,
    onConfirm: (
        name: String, storePassword: String, alias: String, keyPassword: String,
        validityYears: Int, cn: String, ou: String, o: String, l: String, st: String, c: String,
    ) -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val detailScroll = rememberScrollState()
    var name by remember { mutableStateOf("") }
    var storePassword by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var keyPassword by remember { mutableStateOf("") }

    // s(R.string.common_more_options) expands the certificate distinguished name fields.
    var advanced by remember { mutableStateOf(false) }
    var validity by remember { mutableStateOf("25") }
    var cn by remember { mutableStateOf("") }
    var ou by remember { mutableStateOf("") }
    var o by remember { mutableStateOf("") }
    var l by remember { mutableStateOf("") }
    var st by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("CN") }

    val basicOk = name.isNotBlank() && storePassword.isNotBlank() &&
        alias.isNotBlank() && keyPassword.isNotBlank()
    val advancedOk = !advanced || (
        validity.toIntOrNull() != null && validity.toInt() in 1..1000 &&
            cn.isNotBlank() && ou.isNotBlank() && o.isNotBlank() &&
            l.isNotBlank() && st.isNotBlank() && c.isNotBlank()
        )

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s(R.string.new_keystore)) },
        text = {
            Column(Modifier.verticalScrollBar(detailScroll).verticalScroll(detailScroll)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(s(R.string.keystore_name)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = storePassword, onValueChange = { storePassword = it },
                    label = { Text(s(R.string.password)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = alias, onValueChange = { alias = it },
                    label = { Text(s(R.string.alias)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keyPassword, onValueChange = { keyPassword = it },
                    label = { Text(s(R.string.alias_password)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s(R.string.common_more_options), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f))
                    Switch(checked = advanced, onCheckedChange = { advanced = it })
                }

                if (advanced) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = validity, onValueChange = { validity = it },
                        label = { Text(s(R.string.validity_years)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = cn, onValueChange = { cn = it },
                        label = { Text(s(R.string.cn_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ou, onValueChange = { ou = it },
                        label = { Text(s(R.string.ou_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = o, onValueChange = { o = it },
                        label = { Text(s(R.string.o_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = l, onValueChange = { l = it },
                        label = { Text(s(R.string.l_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = st, onValueChange = { st = it },
                        label = { Text(s(R.string.st_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = c, onValueChange = { c = it },
                        label = { Text(s(R.string.c_name)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = basicOk && advancedOk,
                onClick = {
                    // With the advanced options off, fill sensible defaults for the dname.
                    val years = if (advanced) validity.toInt() else 25
                    val cnVal = if (advanced) cn else name
                    val ouVal = if (advanced) ou else "DroidBuild"
                    val oVal = if (advanced) o else name
                    val lVal = if (advanced) l else "Unknown"
                    val stVal = if (advanced) st else "Unknown"
                    val cVal = if (advanced) c else "CN"
                    onConfirm(name, storePassword, alias, keyPassword,
                        years, cnVal, ouVal, oVal, lVal, stVal, cVal)
                },
            ) { Text(s(R.string.common_generate)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s(R.string.common_cancel)) } },
    )
}

@Composable
private fun ImportKeystoreDialog(
    info: KeystoreInfo,
    onDismiss: () -> Unit,
    onConfirm: (storePassword: String, alias: String, keyPassword: String) -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var storePassword by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf(info.alias) }
    var keyPassword by remember { mutableStateOf("") }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s(R.string.import_keystore_fmt, info.name)) },
        text = {
            Column {
                Text(s(R.string.keystore_hint_input),
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = storePassword, onValueChange = { storePassword = it },
                    label = { Text(s(R.string.password)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = alias, onValueChange = { alias = it },
                    label = { Text(s(R.string.alias)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = keyPassword, onValueChange = { keyPassword = it },
                    label = { Text(s(R.string.alias_password)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = storePassword.isNotBlank() && alias.isNotBlank() && keyPassword.isNotBlank(),
                onClick = { onConfirm(storePassword, alias, keyPassword) },
            ) { Text(s(R.string.action_import)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s(R.string.common_cancel)) } },
    )
}
