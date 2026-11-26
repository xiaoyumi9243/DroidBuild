package com.xiaoyumi.droidbuild.ui.screens

import com.xiaoyumi.droidbuild.ui.AppAlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.data.Prefs
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton
import com.xiaoyumi.droidbuild.ui.theme.SeedColor
import com.xiaoyumi.droidbuild.ui.theme.ThemeState

/**
 * Appearance settings: dark mode (system / light / dark), Material You dynamic color (API 31+
 * only) and a fixed set of seed palettes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    prefs: Prefs,
    themeState: ThemeState,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)
    var modeDialog by remember { mutableStateOf(false) }
    val supportsDynamic = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s(R.string.theme)) },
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
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // ------------------------------------------------------------ dark mode row
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { modeDialog = true }
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s(R.string.theme_mode), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(
                    when (themeState.mode) {
                        "light" -> s(R.string.theme_light)
                        "dark" -> s(R.string.theme_dark)
                        else -> s(R.string.theme_system)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ------------------------------------------------------------ dynamic color
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(s(R.string.dynamic_color), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        s(
                            if (supportsDynamic) R.string.dynamic_color_hint
                            else R.string.dynamic_color_unsupported
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = themeState.dynamic && supportsDynamic,
                    enabled = supportsDynamic,
                    onCheckedChange = { enabled ->
                        themeState.dynamic = enabled
                        prefs.saveDynamicColor(enabled)
                        // Turning dynamic off returns to the default seed palette.
                        if (!enabled) {
                            themeState.seed = SeedColor.BLUE.key
                            prefs.saveSeedColor(SeedColor.BLUE.key)
                        }
                    },
                )
            }

            // ------------------------------------------------------------ seed colors
            val seedEnabled = !themeState.dynamic || !supportsDynamic
            // The whole section is dimmed in the disabled state so users can see the controls
            // are unavailable instead of silently ignoring taps.
            Text(
                s(R.string.theme_seed_color),
                style = MaterialTheme.typography.labelLarge,
                color = if (seedEnabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .alpha(if (seedEnabled) 1f else 0.45f)
                    .padding(top = 8.dp, bottom = 8.dp),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(if (seedEnabled) 1f else 0.38f)
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                SeedColor.entries.forEach { seed ->
                    val swatch = Color.hsl(seed.hue, seed.saturation, 0.45f)
                    val selected = themeState.seed == seed.key
                    Surface(
                        shape = CircleShape,
                        color = swatch,
                        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface)
                        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .size(44.dp)
                            .then(
                                if (seedEnabled) Modifier.clickable {
                                    themeState.seed = seed.key
                                    prefs.saveSeedColor(seed.key)
                                } else Modifier
                            ),
                    ) {}
                }
            }
            if (!seedEnabled) {
                Text(
                    s(R.string.seed_disabled_dynamic),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    // ------------------------------------------------------------ mode picker dialog
    if (modeDialog) {
        var selected by remember { mutableStateOf(themeState.mode) }
        AppAlertDialog(
            onDismissRequest = { modeDialog = false },
            title = { Text(s(R.string.theme_mode)) },
            text = {
                Column {
                    listOf(
                        "system" to R.string.theme_system,
                        "light" to R.string.theme_light,
                        "dark" to R.string.theme_dark,
                    ).forEach { (key, labelRes) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { selected = key }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected == key, onClick = { selected = key })
                            Spacer(Modifier.width(8.dp))
                            Text(s(labelRes))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    themeState.mode = selected
                    prefs.saveThemeMode(selected)
                    modeDialog = false
                }) { Text(s(R.string.common_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { modeDialog = false }) { Text(s(R.string.common_cancel)) }
            },
        )
    }
}
