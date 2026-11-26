package com.xiaoyumi.droidbuild.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import com.xiaoyumi.droidbuild.ui.components.verticalScrollBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolboxScreen(
    onBack: () -> Unit,
    onSign: () -> Unit,
    onCleanup: () -> Unit,
) {
    val scroll = rememberScrollState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.toolbox)) },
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
            ToolEntry(
                icon = Icons.Filled.AppShortcut,
                title = stringResource(R.string.tool_sign),
                subtitle = stringResource(R.string.tool_sign_desc),
                onClick = onSign,
            )
            ToolEntry(
                icon = Icons.Filled.DeleteSweep,
                title = stringResource(R.string.tool_cleanup),
                subtitle = stringResource(R.string.tool_cleanup_desc),
                onClick = onCleanup,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignToolsScreen(
    onBack: () -> Unit,
    onViewSignature: () -> Unit,
    onSignApk: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tool_sign)) },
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
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ToolEntry(
                icon = Icons.Filled.FactCheck,
                title = stringResource(R.string.sign_view_title),
                subtitle = stringResource(R.string.sign_view_desc),
                onClick = onViewSignature,
            )
            ToolEntry(
                icon = Icons.Filled.Draw,
                title = stringResource(R.string.sign_apk_title),
                subtitle = stringResource(R.string.sign_apk_desc),
                onClick = onSignApk,
            )
        }
    }
}

@Composable
private fun ToolEntry(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
        }
    }
}
