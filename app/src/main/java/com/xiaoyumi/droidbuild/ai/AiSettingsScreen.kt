package com.xiaoyumi.droidbuild.ai

import com.xiaoyumi.droidbuild.ui.AppBasicAlertDialog

import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton

/** Settings > AI: master switch, plus two entries that open their own screens/dialogs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(onBack: () -> Unit, onSkills: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)

    val store = remember { AiConfigStore(ctx) }
    var cfg by remember { mutableStateOf(store.load()) }
    var enabled by remember { mutableStateOf(AiState.enabled) }
    var showModel by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AiSparkIcon(Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(s(R.string.ai_settings))
                    }
                },
                navigationIcon = {
                    TooltipIconButton(s(R.string.common_back_desc), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, s(R.string.common_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .imePadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(s(R.string.ai_enable), style = MaterialTheme.typography.titleMedium)
                    Text(
                        s(R.string.ai_enable_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        AiState.set(ctx, it)
                    },
                )
            }

            if (enabled) {
                HorizontalDivider()
                EntryRow(
                    title = s(R.string.ai_model_config),
                    subtitle = s(R.string.ai_model_config_desc),
                    onClick = { showModel = true },
                )
                HorizontalDivider()
                val total = AiToolCatalog.IDS.size
                val active = AiToolCatalog.IDS.count { cfg.toolEnabled(it) }
                EntryRow(
                    title = s(R.string.ai_skills_section),
                    subtitle = s(R.string.ai_skills_desc, active, total),
                    onClick = onSkills,
                )
                HorizontalDivider()
            }
        }
    }

    if (showModel) {
        ModelConfigDialog(
            config = cfg,
            onDismiss = { showModel = false },
            onSave = { updated ->
                cfg = updated
                store.save(updated)
                showModel = false
            },
        )
    }
}

@Composable
private fun EntryRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Edits the endpoint credentials in place; nothing is written until 保存 is pressed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelConfigDialog(
    config: AiConfig,
    onDismiss: () -> Unit,
    onSave: (AiConfig) -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)

    var apiKey by remember { mutableStateOf(config.apiKey) }
    var baseUrl by remember { mutableStateOf(config.baseUrl) }
    var model by remember { mutableStateOf(config.model) }

    AppBasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(s(R.string.ai_model_config), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    apiKey,
                    { apiKey = it },
                    label = { Text(s(R.string.ai_api_key)) },
                    placeholder = { Text("sk-...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    baseUrl,
                    { baseUrl = it },
                    label = { Text(s(R.string.ai_base_url)) },
                    placeholder = { Text(AiConfig.PUBLIC_BASE_URL) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    model,
                    { model = it },
                    label = { Text(s(R.string.ai_model)) },
                    placeholder = { Text(AiConfig.DEFAULT_MODEL) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(s(R.string.common_cancel)) }
                    TextButton(onClick = {
                        onSave(
                            config.apply {
                                this.apiKey = apiKey.trim()
                                this.baseUrl = baseUrl.trim().ifEmpty { AiConfig.PUBLIC_BASE_URL }
                                this.model = model.trim().ifEmpty { AiConfig.DEFAULT_MODEL }
                            }
                        )
                    }) {
                        Text(s(R.string.ai_save))
                    }
                }
            }
        }
    }
}
