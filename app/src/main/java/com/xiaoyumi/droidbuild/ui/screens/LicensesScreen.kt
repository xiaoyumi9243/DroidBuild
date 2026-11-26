package com.xiaoyumi.droidbuild.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.xiaoyumi.droidbuild.R
import com.xiaoyumi.droidbuild.ui.components.TooltipIconButton

private class LicenseEntry(val name: String, val license: String)

/**
 * Open-source notices: libraries compiled into the APK, plus the toolchain the user downloads
 * on demand inside the app (nothing from those packages ships with the APK itself).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun s(id: Int, vararg args: Any?): String = ctx.getString(id, *args)

    val appLibraries = listOf(
        LicenseEntry("Kotlin / kotlin-stdlib", "Apache-2.0"),
        LicenseEntry("kotlinx.coroutines", "Apache-2.0"),
        LicenseEntry("AndroidX Core (core-ktx)", "Apache-2.0"),
        LicenseEntry("AndroidX Activity (activity-compose)", "Apache-2.0"),
        LicenseEntry("AndroidX Lifecycle (runtime / viewmodel-compose)", "Apache-2.0"),
        LicenseEntry("AndroidX Navigation (navigation-compose)", "Apache-2.0"),
        LicenseEntry("AndroidX DocumentFile", "Apache-2.0"),
        LicenseEntry("Jetpack Compose UI / Foundation / Runtime", "Apache-2.0"),
        LicenseEntry("Jetpack Compose Material 3", "Apache-2.0"),
        LicenseEntry("Material Icons Extended", "Apache-2.0"),
        LicenseEntry("org.json (Android platform)", "JSON License"),
    )

    val toolchain = listOf(
        LicenseEntry("Termux bootstrap 及其中各软件包", "GPL-3.0 / LGPL 等各自许可证"),
        LicenseEntry("OpenJDK", "GPL-2.0 with Classpath Exception"),
        LicenseEntry("Gradle", "Apache-2.0"),
        LicenseEntry("Android SDK Platform", "Android SDK Terms"),
        LicenseEntry("Android Build-Tools（aapt2 / d8 / apksigner / zipalign）", "Android SDK Terms / Apache-2.0"),
        LicenseEntry("Android NDK（lzhiyong/termux-ndk aarch64 适配）", "Apache-2.0 / LLVM Release License"),
        LicenseEntry("CMake / Ninja", "Apache-2.0"),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s(R.string.about_licenses)) },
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
                .padding(horizontal = 20.dp),
        ) {
            Text(
                s(R.string.licenses_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )

            Group(s(R.string.licenses_group_app), appLibraries)
            Spacer(Modifier.height(16.dp))
            Text(
                s(R.string.licenses_toolchain_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Group(s(R.string.licenses_group_toolchain), toolchain)

            Spacer(Modifier.height(20.dp))
            Text(
                s(R.string.licenses_footer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun Group(title: String, entries: List<LicenseEntry>) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(6.dp))
    HorizontalDivider()
    entries.forEach { entry ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                entry.license,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        HorizontalDivider()
    }
}
