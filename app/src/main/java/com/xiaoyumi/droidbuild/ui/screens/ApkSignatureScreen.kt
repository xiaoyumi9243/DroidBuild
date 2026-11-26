package com.xiaoyumi.droidbuild.ui.screens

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
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.core.KeystoreManager
import com.xiaoyumi.droidbuild.ui.AppViewModel
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import com.xiaoyumi.droidbuild.ui.copyUriToFile
import com.xiaoyumi.droidbuild.ui.openDocumentIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "查看签名": picks an APK through SAF, copies it locally and asks apksigner to verify every
 * scheme it carries. An unsigned APK is reported as such; a badly signed one lists which of
 * V1 / V2 / V3 fail verification.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkSignatureScreen(vm: AppViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val env = vm.envManager
    var pickedName by remember { mutableStateOf("") }
    var file by remember { mutableStateOf<File?>(null) }
    var report by remember { mutableStateOf<KeystoreManager.SignatureReport?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        scope.launch {
            loading = true
            report = null
            error = null
            val local = runCatching {
                withContext(Dispatchers.IO) {
                    copyUriToFile(ctx, uri, File(env.tmp, "sig-inspect.apk"))
                }
            }.getOrElse {
                error = it.message
                loading = false
                return@launch
            }
            pickedName = uri.lastPathSegment?.substringAfterLast('/') ?: local.name
            file = local
            val result = withContext(Dispatchers.IO) {
                vm.keystoreManagerRef.inspectSignature(vm.envConfig.value, local)
            }
            loading = false
            result.fold(
                onSuccess = { report = it },
                onFailure = { error = it.message },
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sign_view_title)) },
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
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.sign_pick_apk), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (pickedName.isBlank()) stringResource(R.string.sign_no_file)
                        else pickedName,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { picker.launch(openDocumentIntent(arrayOf("*/*"))) }) {
                        Icon(Icons.Filled.FolderOpen, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.sign_choose_apk))
                    }
                }
            }

            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.sign_analyzing))
                }
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            report?.let { r ->
                if (!r.signed) {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text(
                                stringResource(R.string.sign_unsigned),
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(R.string.sign_unsigned_hint))
                        }
                    }
                } else {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (r.verified) Icons.Filled.Verified else Icons.Filled.Error,
                                    null,
                                    tint = if (r.verified) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.error,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(
                                        if (r.verified) R.string.sign_valid else R.string.sign_invalid
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            SchemeRow("V1", r.v1)
                            SchemeRow("V2", r.v2)
                            SchemeRow("V3", r.v3)
                            if (r.v31 || !r.verified) SchemeRow("V3.1", r.v31)
                            if (r.v4) SchemeRow("V4", r.v4)
                            if (r.signer.isNotBlank()) {
                                Text(
                                    stringResource(R.string.sign_signer, r.signer),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
                if (r.log.isNotBlank()) {
                    var expanded by remember { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(
                            stringResource(
                                if (expanded) R.string.sign_hide_log else R.string.sign_show_log
                            )
                        )
                    }
                    if (expanded) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                r.log,
                                Modifier.padding(12.dp),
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
private fun SchemeRow(name: String, passed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(56.dp))
        Text(
            stringResource(
                when {
                    passed -> R.string.sign_scheme_pass
                    else -> R.string.sign_scheme_fail
                }
            ),
            color = if (passed) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
