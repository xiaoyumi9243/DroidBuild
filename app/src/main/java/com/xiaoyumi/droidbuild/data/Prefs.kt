package com.xiaoyumi.droidbuild.data

import android.content.Context
import org.json.JSONArray

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("droidbuild", Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ environments

    /** Legacy keys are reused for the default environment so upgrades keep their config. */
    private fun k(id: String, key: String) =
        if (id == EnvironmentInfo.DEFAULT_ID) key else "$id.$key"

    fun loadEnvironments(): List<EnvironmentInfo> {
        val raw = sp.getString("environments", null) ?: return listOf(
            EnvironmentInfo(EnvironmentInfo.DEFAULT_ID, "默认环境")
        )
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { EnvironmentInfo.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(listOf(EnvironmentInfo(EnvironmentInfo.DEFAULT_ID, "默认环境")))
    }

    fun saveEnvironments(list: List<EnvironmentInfo>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        sp.edit().putString("environments", arr.toString()).apply()
    }

    fun activeEnvId(): String = sp.getString("active_env", EnvironmentInfo.DEFAULT_ID)!!
    fun saveActiveEnvId(id: String) = sp.edit().putString("active_env", id).apply()

    /**
     * Per-environment install marker. Set when a toolchain download starts and only cleared
     * when it finishes, so a process killed mid-install can be detected on the next launch.
     */
    fun setInstallInProgress(id: String, value: Boolean) =
        sp.edit().putBoolean(k(id, "install_in_progress"), value).apply()
    fun isInstallInProgress(id: String): Boolean =
        sp.getBoolean(k(id, "install_in_progress"), false)

    fun language(): String = sp.getString("app_language", "system")!!
    fun saveLanguage(code: String) =
        sp.edit().putString("app_language", code).apply()

    // ------------------------------------------------------------------ appearance / theme

    fun themeMode(): String = sp.getString("theme_mode", "system")!!
    fun saveThemeMode(mode: String) =
        sp.edit().putString("theme_mode", mode).apply()

    fun dynamicColor(): Boolean =
        sp.getBoolean("dynamic_color", android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
    fun saveDynamicColor(enabled: Boolean) =
        sp.edit().putBoolean("dynamic_color", enabled).apply()

    fun seedColor(): String = sp.getString("seed_color", "blue")!!
    fun saveSeedColor(seed: String) =
        sp.edit().putString("seed_color", seed).apply()

    // ------------------------------------------------------------------ AI

    /** Master switch: when off no AI entry point is rendered anywhere. */
    fun aiEnabled(): Boolean = sp.getBoolean("ai_enabled", true)
    fun saveAiEnabled(value: Boolean) =
        sp.edit().putBoolean("ai_enabled", value).apply()

    fun safHintHidden(): Boolean = sp.getBoolean("saf_hide_hint", false)
    fun setSafHintHidden(value: Boolean) =
        sp.edit().putBoolean("saf_hide_hint", value).apply()

    fun saveEnv(id: String, c: EnvConfig) = sp.edit().apply {
        putBoolean(k(id, "installed"), c.installed)
        putString(k(id, "gradle"), c.gradleVersion)
        putString(k(id, "agp"), c.agpVersion)
        putString(k(id, "jdk"), c.jdkVersion)
        putInt(k(id, "sdk"), c.sdkApi)
        putString(k(id, "sdks"), c.sdkApis.joinToString(","))
        putBoolean(k(id, "aapt2"), c.includeAapt2)
        putBoolean(k(id, "ndk"), c.includeNdk)
        putString(k(id, "region"), c.sourceRegion)
        putString(k(id, "path"), c.installPath)
    }.apply()

    fun loadEnv(id: String = EnvironmentInfo.DEFAULT_ID): EnvConfig = EnvConfig(
        installed = sp.getBoolean(k(id, "installed"), false),
        gradleVersion = sp.getString(k(id, "gradle"), "8.9")!!,
        agpVersion = sp.getString(k(id, "agp"), "8.7.3")!!,
        jdkVersion = sp.getString(k(id, "jdk"), "17")!!,
        sdkApis = sp.getString(k(id, "sdks"), null)
            ?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.isNotEmpty() }
            ?: listOf(sp.getInt(k(id, "sdk"), 36)),
        includeAapt2 = sp.getBoolean(k(id, "aapt2"), true),
        includeNdk = sp.getBoolean(k(id, "ndk"), false),
        sourceRegion = sp.getString(k(id, "region"), "us")!!,
        installPath = sp.getString(k(id, "path"), "")!!,
    )

    fun saveProjects(id: String, list: List<ProjectInfo>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        sp.edit().putString(k(id, "projects"), arr.toString()).apply()
    }

    fun loadProjects(id: String): List<ProjectInfo> {
        val raw = sp.getString(k(id, "projects"), null) ?: return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { ProjectInfo.fromJson(arr.getJSONObject(it)) }
    }

    // ------------------------------------------------------------------ signing keystores

    fun saveKeystores(id: String, list: List<KeystoreInfo>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        sp.edit().putString(k(id, "keystores"), arr.toString()).apply()
    }

    fun loadKeystores(id: String): List<KeystoreInfo> {
        val raw = sp.getString(k(id, "keystores"), null) ?: return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { KeystoreInfo.fromJson(arr.getJSONObject(it)) }
    }
}
