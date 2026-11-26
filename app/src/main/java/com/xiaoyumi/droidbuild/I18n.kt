package com.xiaoyumi.droidbuild

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import com.xiaoyumi.droidbuild.data.Prefs
import java.util.Locale

/**
 * Language-aware string lookup for code that runs outside the Compose tree: build logs,
 * foreground-service notifications and the toolchain installer.
 *
 * The Activity's resources follow the system locale, which is wrong as soon as the user picks
 * a language in Settings. Every call therefore resolves [R.string] against a context pinned to
 * the stored language, and the context is reused until that language changes.
 */
object I18n {

    @Volatile private var appContext: Context? = null
    @Volatile private var prefs: Prefs? = null
    @Volatile private var cached: Pair<String, Context>? = null

    /** Called once from Application.onCreate, before any service or installer can run. */
    fun init(context: Context, prefs: Prefs) {
        appContext = context.applicationContext
        this.prefs = prefs
    }

    /** Concrete language code ("zh" / "en") for the stored preference ("system" / "zh" / "en"). */
    fun languageCode(): String = when (val stored = prefs?.language()) {
        "zh", "en" -> stored
        else -> if (Locale.getDefault().language == "zh") "zh" else "en"
    }

    fun s(@StringRes id: Int, vararg args: Any): String {
        // Without an Application there is nothing to resolve against; this only happens in
        // tests or if a component is created before Application.onCreate, never in the app.
        val context = appContext ?: return id.toString()
        val code = languageCode()
        cached?.let { if (it.first == code) return it.second.getString(id, *args) }
        val locale = if (code == "en") Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        val localized = context.createConfigurationContext(configuration)
        cached = code to localized
        return localized.getString(id, *args)
    }
}
