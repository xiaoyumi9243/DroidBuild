package com.xiaoyumi.droidbuild.data

/** A selectable toolchain component shown on the environment setup screen. */
data class ToolOption(
    val id: String,
    val label: String,
    val description: String,
    val sizeMb: Int,
    val locked: Boolean = false, // Gradle is mandatory and cannot be removed
)

/** The user's chosen environment, persisted after a successful install. */
data class EnvConfig(
    val installed: Boolean = false,
    val gradleVersion: String = "8.9",
    val agpVersion: String = "8.7.3",
    val jdkVersion: String = "17",          // 8 | 17 | 21
    // Android SDK platforms installed in this environment; several may coexist (21..37).
    val sdkApis: List<Int> = listOf(36),
    val includeAapt2: Boolean = true,
    // Install the Termux-adapted Android NDK plus clang/CMake/Ninja for C/C++ builds.
    val includeNdk: Boolean = false,
    // Download source region: "us" = direct official sources; "cn" = proxied GitHub and
    // China mirrors (TUNA / USTC / SJTU ...) first.
    val sourceRegion: String = "us",
    val installPath: String = "",
) : java.io.Serializable {
    /** Highest installed platform: used for ANDROID_PLATFORM and build-tools selection. */
    val sdkApi: Int get() = sdkApis.maxOrNull() ?: 36
}

/**
 * An isolated build environment. Each one owns its own directory (files/<id>) with its own
 * Termux prefix, JDK, Gradle and Android SDK, so toolchains never interfere.
 */
data class EnvironmentInfo(
    val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun toJson() = org.json.JSONObject().apply {
        put("id", id); put("name", name); put("createdAt", createdAt)
    }

    companion object {
        const val DEFAULT_ID = "env"

        fun fromJson(o: org.json.JSONObject) = EnvironmentInfo(
            id = o.getString("id"),
            name = o.optString("name", o.getString("id")),
            createdAt = o.optLong("createdAt", 0L),
        )
    }
}

/** A JKS signing key managed by the app. */
data class KeystoreInfo(
    val name: String,
    val path: String,
    val alias: String,
    val storePassword: String,
    val keyPassword: String,
    val dname: String,
    val createdAt: Long = System.currentTimeMillis(),
    // true once the credentials were verified by `keytool -list` (i.e. actually imported).
    val imported: Boolean = false,
) {
    fun toJson() = org.json.JSONObject().apply {
        put("name", name); put("path", path); put("alias", alias)
        put("storePassword", storePassword); put("keyPassword", keyPassword)
        put("dname", dname); put("createdAt", createdAt); put("imported", imported)
    }

    companion object {
        fun fromJson(o: org.json.JSONObject) = KeystoreInfo(
            name = o.getString("name"),
            path = o.getString("path"),
            alias = o.getString("alias"),
            storePassword = o.optString("storePassword", ""),
            keyPassword = o.optString("keyPassword", ""),
            dname = o.optString("dname", ""),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            imported = o.optBoolean("imported", false),
        )
    }
}

/** A created Android project. */
data class ProjectInfo(
    val name: String,
    val packageName: String,
    val minSdk: Int,
    val compileSdk: Int,
    val targetSdk: Int = compileSdk,
    val path: String,
    val language: String,        // java | kotlin
    val useCompose: Boolean,
    val empty: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun toJson() = org.json.JSONObject().apply {
        put("name", name); put("packageName", packageName)
        put("minSdk", minSdk); put("compileSdk", compileSdk)
        put("targetSdk", targetSdk)
        put("path", path); put("language", language)
        put("useCompose", useCompose); put("empty", empty)
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: org.json.JSONObject) = ProjectInfo(
            name = o.getString("name"),
            packageName = o.getString("packageName"),
            minSdk = o.getInt("minSdk"),
            compileSdk = o.getInt("compileSdk"),
            targetSdk = o.optInt("targetSdk", o.getInt("compileSdk")),
            path = o.getString("path"),
            language = o.getString("language"),
            useCompose = o.getBoolean("useCompose"),
            empty = o.optBoolean("empty", false),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        )
    }
}
