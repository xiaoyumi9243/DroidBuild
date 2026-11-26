package com.xiaoyumi.droidbuild.ui.screens
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PermissionScreen(alreadyInstalled: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    val formScroll = rememberScrollState()
    val perms = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            add(Manifest.permission.POST_NOTIFICATIONS)
        // targetSdk is 28, so the legacy storage permission is still honoured and grants
        // broad external-storage access even on Android 13+ devices.
        if (Build.VERSION.SDK_INT >= 23)
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q)
            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }.toTypedArray()

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onDone() }

    // If the environment is actually usable, never strand the user on this screen.
    LaunchedEffect(alreadyInstalled) { if (alreadyInstalled) onDone() }

    Scaffold { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(24.dp)
                .verticalScrollBar(formScroll).verticalScroll(formScroll),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(Icons.Filled.Android, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text(s(R.string.welcome), style = MaterialTheme.typography.titleLarge)
            Text(s(R.string.permission_intro))

            PermissionItem(Icons.Filled.CloudDownload, s(R.string.common_network), s(R.string.download_toolchain))
            PermissionItem(Icons.Filled.Notifications, s(R.string.common_notification), s(R.string.background_install))
            PermissionItem(Icons.Filled.Folder, s(R.string.common_storage), s(R.string.save_project_apk))

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { if (perms.isEmpty()) onDone() else launcher.launch(perms) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(s(R.string.grant_permission)) }
            if (alreadyInstalled) {
                TextButton(onClick = onDone, Modifier.fillMaxWidth()) { Text(s(R.string.common_skip)) }
            }
        }
    }
}

@Composable
private fun PermissionItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String) {
    Surface(
        tonalElevation = 1.dp,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.labelLarge)
                Text(sub, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
