package com.xiaoyumi.droidbuild.ui.screens
import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.R

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.data.Prefs
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: Prefs,
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onTheme: () -> Unit,
    onAi: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var languageDialog by remember { mutableStateOf(false) }
    val languageState = com.xiaoyumi.droidbuild.ui.rememberLanguageState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s(R.string.settings)) },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, s(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SettingsRow(
                icon = Icons.Filled.Language,
                title = s(R.string.language),
                value = when (languageState.code) {
                    "zh" -> "中文"
                    "en" -> "English"
                    else -> s(R.string.language_system)
                },
                onClick = { languageDialog = true },
            )
            SettingsRow(
                icon = Icons.Filled.Palette,
                title = s(R.string.theme),
                value = null,
                onClick = onTheme,
            )
            SettingsRowPainter(
                icon = androidx.compose.ui.res.painterResource(R.drawable.ic_ai),
                title = s(R.string.ai_settings),
                value = if (com.xiaoyumi.droidbuild.ai.AiState.enabled) null
                else s(R.string.ai_off),
                onClick = onAi,
            )
            SettingsRow(
                icon = Icons.Filled.Info,
                title = s(R.string.about),
                value = null,
                onClick = onAbout,
            )
        }
    }

    if (languageDialog) {
        var selected by remember { mutableStateOf(languageState.code) }
        AppAlertDialog(
            onDismissRequest = { languageDialog = false },
            title = { Text(s(R.string.language)) },
            text = {
                Column {
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = "system" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == "system", onClick = { selected = "system" })
                        Spacer(Modifier.width(8.dp))
                        Text(s(R.string.language_system))
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = "zh" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == "zh", onClick = { selected = "zh" })
                        Spacer(Modifier.width(8.dp))
                        Text("中文")
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = "en" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == "en", onClick = { selected = "en" })
                        Spacer(Modifier.width(8.dp))
                        Text("English")
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    prefs.saveLanguage(selected)
                    languageState.code = selected
                    languageDialog = false
                }) { Text(s(R.string.common_confirm)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { languageDialog = false }) {
                    Text(s(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsRowPainter(
    icon: androidx.compose.ui.graphics.painter.Painter,
    title: String,
    value: String?,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String?,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
