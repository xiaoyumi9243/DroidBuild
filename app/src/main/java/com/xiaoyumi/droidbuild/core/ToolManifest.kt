package com.xiaoyumi.droidbuild.core

import com.xiaoyumi.droidbuild.I18n
import com.xiaoyumi.droidbuild.R

/**
 * Central catalogue of downloadable components.
 *
 * The on-device userland is Termux (bionic/libc, aarch64). Native ELF binaries therefore come
 * from the Termux package repository as .deb files. Package file names and dependency sets
 * change over time, so they are resolved at install time from the repository's Packages
 * index (see [TermuxRepo]) instead of being hard-coded here.
 * Pure-JVM / portable artefacts (Gradle, the platform android.jar) come from upstream.
 */
object ToolManifest {

    // Termux bootstrap (provides usr/bin/dash/sh, dpkg-deb, tar, xz for bionic aarch64).
    // The '+' in the tag must be percent-encoded as %2B in the URL.
    const val BOOTSTRAP_URL =
        "https://github.com/termux/termux-packages/releases/download/" +
            "bootstrap-2026.02.12-r1%2Bapt.android-7/bootstrap-aarch64.zip"

    /** GitHub proxy used for the China region. */
    const val GITHUB_PROXY = "https://gh-proxy.org/"

    /** Prefix a GitHub URL with the proxy only when the region is China. */
    fun githubUrl(url: String, region: String): String =
        if (region == "cn") GITHUB_PROXY + url else url

    /**
     * Termux apt repository bases, ordered by region. China prefers TUNA / USTC / SJTU mirrors;
     * the US region goes straight to the official CDN. The later entries act as fallbacks if an
     * earlier base stalls (the downloader rotates after 15s with no data).
     */
    private val CN_MIRRORS = listOf(
        "https://mirrors.tuna.tsinghua.edu.cn/termux/apt/termux-main",
        "https://mirrors.ustc.edu.cn/termux/apt/termux-main",
        "https://mirror.sjtu.edu.cn/termux/apt/termux-main",
    )
    private const val OFFICIAL_REPO = "https://packages.termux.dev/apt/termux-main"

    fun repoBases(region: String): List<String> =
        if (region == "cn") CN_MIRRORS + OFFICIAL_REPO
        else listOf(OFFICIAL_REPO) + CN_MIRRORS

    const val INDEX_PATH = "dists/stable/main/binary-aarch64/Packages"

    // Package names for each toolchain component (resolved against the index at install time).
    fun jdkPackage(jdk: String): String = when (jdk) {
        "21" -> "openjdk-21"
        "25" -> "openjdk-25"
        else -> "openjdk-17"
    }

    val NATIVE_PACKAGES = listOf("aapt2", "d8", "apksigner")

    // ------------------------------------------------------------------ NDK (optional)

    /**
     * Google's official NDK ships x86_64 Linux host binaries and cannot run on Android/aarch64.
     * The community-maintained lzhiyong/termux-ndk project repacks the same NDK revision with
     * statically linked aarch64 clang (Zig/musl), so ndk-build and CMake toolchains work inside
     * Termux. This is the standard way NDK builds are done on-device.
     */
    const val NDK_VERSION_LABEL = "r29"

    private const val NDK_ASSET_URL =
        "https://github.com/lzhiyong/termux-ndk/releases/download/android-ndk/" +
            "android-ndk-r29-aarch64.tar.xz"

    /** GitHub proxy first for the China region, direct URL otherwise. */
    fun ndkUrls(region: String): List<String> {
        val direct = NDK_ASSET_URL
        return if (region == "cn") {
            listOf(GITHUB_PROXY + direct, direct)
        } else {
            listOf(direct, GITHUB_PROXY + direct)
        }
    }

    /** Termux host-side tools used together with the NDK (CMake + Ninja + make). */
    val NDK_PACKAGES = listOf("cmake", "ninja", "make", "xz-utils", "libandroid-support")

    // AGP versions offered in the setup wizard, including the 9.x line and older lines.
    // Each AGP release requires a minimum Gradle version; the chosen Gradle is derived from
    // the selected AGP so the two are always compatible.
    data class AgpChoice(val agp: String, val gradle: String, val noteRes: Int)

    val AGP_CHOICES = listOf(
        // AGP 9 refuses to run on anything older than Gradle 9.1.
        AgpChoice("9.0.0", "9.1.0", com.xiaoyumi.droidbuild.R.string.agp_note_9),
        AgpChoice("8.7.3", "8.9", com.xiaoyumi.droidbuild.R.string.agp_note_87),
        AgpChoice("8.1.4", "8.0", com.xiaoyumi.droidbuild.R.string.agp_note_81),
        AgpChoice("7.4.2", "7.5", com.xiaoyumi.droidbuild.R.string.agp_note_74),
        AgpChoice("7.0.4", "7.0.2", com.xiaoyumi.droidbuild.R.string.agp_note_70),
        AgpChoice("4.2.2", "6.7.1", com.xiaoyumi.droidbuild.R.string.agp_note_42),
    )

    const val GRADLE_VERSION = "8.13"
    fun gradleUrl(version: String) =
        "https://services.gradle.org/distributions/gradle-$version-bin.zip"

    /** Region-aware Gradle candidates: China goes to Tencent/Aliyun mirrors first. */
    fun gradleUrls(version: String, region: String): List<String> {
        val official = gradleUrl(version)
        val cn = listOf(
            "https://mirrors.cloud.tencent.com/gradle/gradle-$version-bin.zip",
            "https://mirrors.aliyun.com/macports/distfiles/gradle/gradle-$version-bin.zip",
        )
        return if (region == "cn") cn + official else listOf(official) + cn
    }
    val GRADLE_URL: String get() = gradleUrl(GRADLE_VERSION)

    data class DownloadItem(
        val key: String,
        val url: String,
        val displayName: String,
    )

    // Exact archive filename per API, taken from Google's repository2-3.xml. Platform zips
    // carry a revision suffix (_rNN); older APIs use the "android-" prefix and a few have an
    // SDK-extension infix. Hardcoding platform-<api>.zip 404s, so the real names are mapped.
    private val PLATFORM_ARCHIVE: Map<Int, String> = mapOf(
        21 to "android-21_r02.zip",
        22 to "android-22_r02.zip",
        23 to "platform-23_r03.zip",
        24 to "platform-24_r02.zip",
        25 to "platform-25_r03.zip",
        26 to "platform-26_r02.zip",
        27 to "platform-27_r03.zip",
        28 to "platform-28_r06.zip",
        29 to "platform-29_r05.zip",
        30 to "platform-30_r03.zip",
        31 to "platform-31_r01.zip",
        32 to "platform-32_r01.zip",
        33 to "platform-33-ext3_r03.zip",
        34 to "platform-34-ext7_r02.zip",
        35 to "platform-35_r02.zip",
        36 to "platform-36_r02.zip",
        37 to "platform-37.0_r02.zip",
    )

    fun platformUrl(api: Int): String =
        "https://dl.google.com/android/repository/" +
            (PLATFORM_ARCHIVE[api] ?: error(I18n.s(R.string.unsupported_api, api)))

    /**
     * Build-tools version + archive per API, from repository2-3.xml. AGP needs build-tools for
     * d8/apksigner/zipalign; without them (and without accepted SDK licences) it tries to
     * download the default build-tools and fails, so the matching tools are installed eagerly.
     */
    private val BUILD_TOOLS: Map<Int, Pair<String, String>> = mapOf(
        21 to ("21.1.2" to "build-tools_r21.1.2-linux.zip"),
        22 to ("22.0.1" to "build-tools_r22.0.1-linux.zip"),
        23 to ("23.0.3" to "build-tools_r23.0.3-linux.zip"),
        24 to ("24.0.3" to "build-tools_r24.0.3-linux.zip"),
        25 to ("25.0.3" to "build-tools_r25.0.3-linux.zip"),
        26 to ("26.0.3" to "build-tools_r26.0.3-linux.zip"),
        27 to ("27.0.3" to "build-tools_r27.0.3-linux.zip"),
        28 to ("28.0.3" to "build-tools_r28.0.3-linux.zip"),
        29 to ("29.0.3" to "build-tools_r29.0.3-linux.zip"),
        30 to ("30.0.3" to "build-tools_r30.0.3-linux.zip"),
        31 to ("31.0.0" to "build-tools_r31-linux.zip"),
        32 to ("32.0.0" to "build-tools_r32-linux.zip"),
        33 to ("33.0.3" to "build-tools_r33.0.3-linux.zip"),
        34 to ("34.0.0" to "build-tools_r34-linux.zip"),
        35 to ("35.0.1" to "build-tools_r35.0.1_linux.zip"),
        36 to ("36.1.0" to "build-tools_r36.1_linux.zip"),
        37 to ("37.0.0" to "build-tools_r37_linux.zip"),
    )

    fun buildToolsVersion(api: Int): String =
        BUILD_TOOLS[api]?.first ?: "34.0.0"

    fun buildToolsUrl(api: Int): String =
        "https://dl.google.com/android/repository/" +
            (BUILD_TOOLS[api]?.second ?: "build-tools_r34-linux.zip")

    // Selectable API levels offered in the setup wizard (37, 36, ... down to 21).
    val SUPPORTED_APIS: List<Int> = (37 downTo 21).toList()

    // Termux no longer ships JDK 8; 17/21/25 are the available aarch64 builds.
    val JDK_CHOICES = listOf("17", "21", "25")
}
