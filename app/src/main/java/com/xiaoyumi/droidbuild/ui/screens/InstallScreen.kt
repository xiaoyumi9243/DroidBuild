package com.xiaoyumi.droidbuild.ui.screens
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.core.DownloadService
import com.xiaoyumi.droidbuild.ui.AppViewModel

@Composable
fun InstallScreen(vm: AppViewModel, onFinished: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val state by DownloadService.state.collectAsState()
    val log by DownloadService.logs.collectAsState()
    var stage by remember { mutableStateOf(s(R.string.preparing)) }
    var item by remember { mutableStateOf("") }
    var fraction by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf<String?>(null) }
    val logScroll = rememberScrollState()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        // After a rotation/process restart this screen may be re-entered while the static
        // service state is Idle (no live service). Restart it so the console never stalls.
        if (DownloadService.state.value is DownloadService.InstallUiState.Idle) {
            DownloadService.start(context, vm.envConfig.value)
        }
    }
    LaunchedEffect(state) {
        when (val s = state) {
            is DownloadService.InstallUiState.Update -> {
                stage = s.stage; item = s.item; fraction = s.fraction
            }
            is DownloadService.InstallUiState.Done -> {
                vm.persistEnv(vm.envConfig.value.copy(installed = true))
                vm.clearInstallInProgress()
                onFinished()
            }
            is DownloadService.InstallUiState.Failed -> failed = s.message
            else -> {}
        }
    }
    LaunchedEffect(log) { logScroll.scrollTo(logScroll.maxValue) }

    Scaffold { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(20.dp),
        ) {
            // Status header.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (failed == null) CircularProgressIndicator(Modifier.size(28.dp))
                Spacer(Modifier.width(16.dp))
                Text(stage, style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(12.dp))
            if (item.isNotEmpty()) {
                Text(item, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
            }
            if (failed == null && fraction > 0f) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${(fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium)
            }

            failed?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Row {
                    Button(onClick = {
                        // Resume: markers and partial archives keep everything already finished.
                        failed = null
                        DownloadService.start(context, vm.envConfig.value)
                    }) { Text(s(R.string.common_retry)) }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(onClick = onFinished) { Text(s(R.string.common_back)) }
                }
            }

            // Live command-line console.
            Text(s(R.string.install_log),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFF101418), MaterialTheme.shapes.medium)
                    .padding(12.dp),
            ) {
                Text(
                    log.ifEmpty { s(R.string.waiting_output) },
                    color = if (log.isEmpty()) Color(0xFF6B7682) else Color(0xFFD6E2EA),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.verticalScrollBar(logScroll).verticalScroll(logScroll),
                )
            }
        }
    }
}
