package com.xiaoyumi.droidbuild.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.xiaoyumi.droidbuild.data.Prefs
import java.util.Locale

/** Holds the in-app language code ("zh" / "en") and survives configuration changes. */
class LanguageState(initial: String) {
    var code: String by mutableStateOf(initial)
}

private val LocalLanguageState = androidx.compose.runtime.staticCompositionLocalOf {
    LanguageState("zh")
}

/**
 * Overrides the resources configuration for the whole composition so stringResource() resolves
 * against the user-selected language without recreating the activity.
 */
@Composable
fun LanguageRoot(
    prefs: Prefs,
    content: @Composable () -> Unit,
) {
    val state = remember { LanguageState(prefs.language()) }
    val context = LocalContext.current
    val ambientConfig = LocalConfiguration.current
    val effective = remember(state.code) { resolveLanguage(state.code) }
    val locale = remember(effective) {
        if (effective == "en") Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
    }
    // Rebuild whenever the language or the system configuration (orientation, screen size)
    // changes, so we never hand the composition a context frozen in an old configuration.
    val localized = remember(effective, ambientConfig) {
        val configuration = android.content.res.Configuration(ambientConfig)
        configuration.setLocale(locale)
        context.createConfigurationContext(configuration)
    }
    // Compose dialogs are hosted in their own window whose resources come from the Activity
    // (system locale), not from the LocalContext override above. Push the chosen locale into
    // the Activity/Application resources as well so AlertDialog slots resolve the same language
    // as the rest of the UI.
    val activity = remember(context) { context.findActivity() }
    LaunchedEffect(effective, activity) {
        val targets = listOfNotNull(activity?.resources, context.applicationContext?.resources)
        for (res in targets) {
            val current = res.configuration.locales[0]
            if (current != locale) {
                val configuration = android.content.res.Configuration(res.configuration)
                configuration.setLocale(locale)
                @Suppress("DEPRECATION")
                res.updateConfiguration(configuration, res.displayMetrics)
            }
        }
    }
    // The configuration context is not an Activity, so the platform's owner lookup can no
    // longer resolve an ActivityResultRegistryOwner. Re-provide the real Activity owner
    // explicitly so rememberLauncherForActivityResult keeps working inside this subtree.
    // If no owner can be resolved we simply leave the ambient value untouched instead of
    // throwing: a missing SAF launcher must never take the whole app down.
    val registryOwner = remember(context) {
        context.findActivity() as? androidx.activity.result.ActivityResultRegistryOwner
    }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalLanguageState provides state,
    ) {
        if (registryOwner != null) {
            CompositionLocalProvider(
                androidx.activity.compose.LocalActivityResultRegistryOwner provides registryOwner,
            ) {
                Box(Modifier.fillMaxSize()) { content() }
            }
        } else {
            Box(Modifier.fillMaxSize()) { content() }
        }
    }
}

@Composable
fun rememberLanguageState(): LanguageState = LocalLanguageState.current


/** Maps a stored preference ("system" / "zh" / "en") to a concrete language code. */
fun resolveLanguage(code: String): String = when (code) {
    "zh", "en" -> code
    else -> if (Locale.getDefault().language == "zh") "zh" else "en"
}

/**
 * Walks the ContextWrapper chain back to the hosting Activity.
 *
 * LanguageRoot swaps LocalContext for a configuration context, which is not an Activity, so any
 * call that needs a window (startActivity, ActivityResultRegistryOwner, dialogs) must resolve the
 * real Activity explicitly instead of trusting LocalContext.
 */
fun android.content.Context.findActivity(): android.app.Activity? {
    var node: android.content.Context? = this
    while (node != null) {
        if (node is android.app.Activity) return node
        node = (node as? android.content.ContextWrapper)?.baseContext
    }
    return null
}

/** Convenience alias for screens that already hold a LocalContext value. */
fun findActivityOf(context: android.content.Context): android.app.Activity? = context.findActivity()


/** Builds a context whose resources resolve against the in-app language code. */
fun localizedContext(base: Context, code: String): Context {
    val locale = if (resolveLanguage(code) == "en") Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
    val configuration = android.content.res.Configuration(base.resources.configuration)
    configuration.setLocale(locale)
    return base.createConfigurationContext(configuration)
}

/** The current context re-scoped to the selected in-app language. */
@Composable
fun rememberLocalizedContext(): Context {
    val state = rememberLanguageState()
    val base = LocalContext.current
    return remember(state.code, base) { localizedContext(base, state.code) }
}
