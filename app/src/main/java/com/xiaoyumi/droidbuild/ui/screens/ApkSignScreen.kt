package com.xiaoyumi.droidbuild.ui.screens

import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.core.KeystoreManager
import com.xiaoyumi.droidbuild.data.KeystoreInfo
import com.xiaoyumi.droidbuild.ui.AppViewModel
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import com.xiaoyumi.droidbuild.ui.copyUriToFile
import com.xiaoyumi.droidbuild.ui.openDocumentIntent
import com.xiaoyumi.droidbuild.ui.openTreeIntent
import com.xiaoyumi.droidbuild.ui.viewFileIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val SIGN_SCHEME_OPTIONS = listOf(
    Triple("V1+V2+V3", true, true) to true,
    Triple("V1+V2", true, true) to false,
    Triple("V1+V3", true, false) to true,
    Triple("V1", true, false) to false,
    Triple("V2+V3", false, true) to true,
    Triple("V2", false, true) to false,
    Triple("V3", false, false) to true,
).map { (t, v3) -> KeystoreManager.SignSchemes(t.second, t.third, v3) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkSignScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onManageKeystores: () -> Unit,
) {
    val ctx = LocalContext.current
    val env = vm.envManager
    val keystores by vm.keystores.collectAsState()
    val usable = keystores.filter { it.imported }
    var keyName by remember { mutableStateOf("") }
    var inputFile by remember { mutableStateOf<File?>(null) }
    var inputName by remember { mutableStateOf("") }
    var schemeIndex by remember { mutableIntStateOf(0) }
    var treeUri by remember { mutableStateOf<Uri?>(null) }
    var treeLabel by remember { mutableStateOf("") }
    var signing by remember { mutableStateOf(false) }
    var resultUri by remember { mutableStateOf<Uri?>(null) }
    var resultName by remember { mutableStateOf("") }
    var showDone by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    val key = usable.firstOrNull { it.name == keyName } ?: usable.firstOrNull()

    val apkPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    copyUriToFile(ctx, uri, File(env.tmp, "to-sign.apk"))
                }
            }.onSuccess {
                inputFile = it
                inputName = uri.lastPathSegment?.substringAfterLast('/') ?: it.name
                error = null
            }.onFailure { error = it.message }
        }
    }

    val dirPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        treeUri = uri
        treeLabel = DocumentFile.fromTreeUri(ctx, uri)?.name ?: uri.lastPathSegment.orEmpty()
    }

    fun startSign() {
        val apk = inputFile ?: return
        val info = key ?: return
        if (signing) return
        signing = true
        error = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val base = apk.nameWithoutExtension.removeSuffix("-unsigned")
                    val signed = File(env.tmp, "${base}-signed.apk")
                    vm.keystoreManagerRef.sign(
                        vm.envConfig.value, apk, signed, info,
                        SIGN_SCHEME_OPTIONS[schemeIndex],
                    ).getOrThrow()
                    publish(ctx, vm, signed, treeUri)
                }
            }
            signing = false
            outcome.onSuccess { (uri, name) ->
                resultUri = uri
                resultName = name
                showDone = true
            }.onFailure { error = it.message }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sign_apk_title)) },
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
            SectionText(stringResource(R.string.sign_step_apk))
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (inputName.isBlank()) stringResource(R.string.sign_no_file)
                            else inputName,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Button(onClick = { apkPicker.launch(openDocumentIntent(arrayOf("*/*"))) }) {
                        Text(stringResource(R.string.sign_choose_apk))
                    }
                }
            }

            SectionText(stringResource(R.string.sign_scheme))
            SchemeDropdown(schemeIndex) { schemeIndex = it }

            SectionText(stringResource(R.string.sign_key))
            if (usable.isEmpty()) {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.sign_no_key))
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onManageKeystores) {
                            Text(stringResource(R.string.sign_go_keys))
                        }
                    }
                }
            } else {
                KeyDropdown(usable, key?.name ?: "") { keyName = it }
            }

            SectionText(stringResource(R.string.sign_output))
            OutlinedCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (treeLabel.isBlank()) stringResource(R.string.sign_default_output)
                            else treeLabel,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    TextButton(onClick = { dirPicker.launch(openTreeIntent()) }) {
                        Text(stringResource(R.string.sign_choose_dir))
                    }
                }
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            Button(
                onClick = { startSign() },
                enabled = inputFile != null && key != null && !signing,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) {
                if (signing) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.sign_signing))
                } else {
                    Text(stringResource(R.string.sign_start))
                }
            }
        }
    }

    if (showDone) {
        AppAlertDialog(
            onDismissRequest = { showDone = false },
            icon = { Icon(Icons.Filled.CheckCircle, null) },
            title = { Text(stringResource(R.string.sign_done_title)) },
            text = {
                Text(stringResource(R.string.sign_done_text, resultName))
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = resultUri
                    showDone = false
                    if (uri != null) {
                        runCatching {
                            ctx.startActivity(
                                viewFileIntent(ctx, uri, "application/vnd.android.package-archive")
                            )
                        }.onFailure {
                            scope.launch {
                                snackbar.showSnackbar(ctx.getString(R.string.sign_view_failed))
                            }
                        }
                    }
                }) { Text(stringResource(R.string.sign_view_file)) }
            },
            dismissButton = {
                TextButton(onClick = { showDone = false }) {
                    Text(stringResource(R.string.common_close))
                }
            },
        )
    }
}

/** Writes the signed APK into the chosen folder (or Documents/DroidBuild) and returns its URI. */
private suspend fun publish(
    ctx: android.content.Context,
    vm: AppViewModel,
    signed: File,
    treeUri: Uri?,
): Pair<Uri, String> = withContext(Dispatchers.IO) {
    val name = signed.name
    if (treeUri == null) {
        return@withContext vm.publishApkToDocuments(signed) to name
    }
    val dir = DocumentFile.fromTreeUri(ctx, treeUri)
        ?: throw IllegalStateException("无法写入所选目录")
    val doc = dir.createFile("application/vnd.android.package-archive", name)
        ?: throw IllegalStateException("无法在所选目录创建文件")
    ctx.contentResolver.openOutputStream(doc.uri)?.use { out ->
        signed.inputStream().use { it.copyTo(out, 64 * 1024) }
    } ?: throw IllegalStateException("无法写入所选目录")
    doc.uri to doc.name.orEmpty().ifBlank { name }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SchemeDropdown(index: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            value = SIGN_SCHEME_OPTIONS[index].label,
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            SIGN_SCHEME_OPTIONS.forEachIndexed { i, s ->
                DropdownMenuItem(
                    text = { Text(s.label) },
                    onClick = { onSelect(i); expanded = false },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeyDropdown(keys: List<KeystoreInfo>, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            keys.forEach { k ->
                DropdownMenuItem(
                    text = { Text(k.name) },
                    onClick = { onSelect(k.name); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun SectionText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}
