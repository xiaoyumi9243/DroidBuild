package com.xiaoyumi.droidbuild.core

import android.content.Context
import com.xiaoyumi.droidbuild.data.EnvConfig
import java.io.File

/**
 * Owns the on-disk layout of one embedded build environment.
 *
 * Every environment is a fully self-contained directory (files/<id>): own Termux prefix, JDK,
 * Gradle, Android SDK and projects, so switching environments never mixes toolchains.
 */
class EnvManager(context: Context, val id: String = "env") {

    val root: File = File(context.filesDir, id).apply { mkdirs() }
    val cache: File = File(context.cacheDir, "dl").apply { mkdirs() }

    // Persistent (not cache-backed) storage for downloaded archives and per-component markers.
    val archives: File = File(root, "archives").apply { mkdirs() }
    val markers: File = File(root, "markers").apply { mkdirs() }

    fun isDone(key: String): Boolean = File(markers, key).exists()
    fun markDone(key: String) {
        File(markers, key).writeText(System.currentTimeMillis().toString())
    }
    fun clearMarker(key: String) { File(markers, key).delete() }

    // Termux bootstrap root (contains usr/bin/sh, usr/bin/dpkg ...).
    val prefix: File = File(root, "usr")
    val shell: File = File(prefix, "bin/sh")
    val dpkg: File = File(prefix, "bin/dpkg")

    val jdkHome: File = File(prefix, "lib/jvm/java-17-openjdk")
    fun gradleHomeFor(gradleVersion: String): File =
        File(root, "tools/gradle-$gradleVersion")
    val gradleHome: File get() = gradleHomeFor(ToolManifest.GRADLE_VERSION)
    val androidSdk: File = File(root, "android-sdk")
    val platformsDir: File = File(androidSdk, "platforms")
    val buildToolsDir: File = File(androidSdk, "build-tools")
    // AGP auto-installs missing SDK components only when the licences are accepted here.
    val licensesDir: File = File(androidSdk, "licenses")
    // Installed NDK revisions live in the standard SDK layout (ndk/<revision>/).
    val ndkRoot: File = File(androidSdk, "ndk")

    /** Newest installed NDK revision, or null when NDK was not enabled. */
    fun ndkHome(): File? = ndkRoot.listFiles()
        ?.filter { it.isDirectory && File(it, "source.properties").exists() }
        ?.maxByOrNull { File(it, "source.properties").let { f -> f.lastModified() } }

    fun ndkToolchainFile(): File? = ndkHome()?.let {
        File(it, "build/cmake/android.toolchain.cmake")
    }

    fun buildToolsDirFor(api: Int): File =
        File(buildToolsDir, ToolManifest.buildToolsVersion(api))
    val projectsRoot: File = File(root, "projects").apply { mkdirs() }
    // Dedicated writable temp directory. The Termux OpenJDK build hardcodes java.io.tmpdir to
    // the upstream /data/data/com.termux/files/usr/tmp, which we cannot create, so the JVM is
    // explicitly pointed here via -Djava.io.tmpdir (see environment()).
    val tmp: File = File(root, "tmp").apply { mkdirs() }

    // Wrappers for scripts whose shebang hardcodes the upstream Termux path. Each wrapper runs
    // the script through the matching interpreter inside our private prefix, and is prepended
    // to PATH so commands like `pkg` work from the interactive terminal.
    val wrappersDir: File = File(root, "wrappers").apply { mkdirs() }

    fun isBootstrapReady() = shell.exists() && dpkg.exists()

    fun jdkHomeFor(jdk: String): File = when (jdk) {
        "8" -> File(prefix, "lib/jvm/java-8-openjdk")
        "21" -> File(prefix, "lib/jvm/java-21-openjdk")
        "25" -> File(prefix, "lib/jvm/java-25-openjdk")
        else -> File(prefix, "lib/jvm/java-17-openjdk")
    }

    /** Environment exported to every build command. */
    fun environment(cfg: EnvConfig): Map<String, String> {
        val jh = jdkHomeFor(cfg.jdkVersion)
        val gh = gradleHomeFor(cfg.gradleVersion)
        val path = listOf(
            wrappersDir.absolutePath,
            File(jh, "bin").absolutePath,
            File(gh, "bin").absolutePath,
            File(prefix, "bin").absolutePath,
            File(prefix, "bin/applets").absolutePath,
        ).joinToString(":")
        // Upstream Termux binaries carry RUNPATH=/data/data/com.termux/files/usr/lib, which does
        // not exist in our sandbox. LD_LIBRARY_PATH is searched first, so point it at our prefix.
        val libPath = listOf(
            File(prefix, "lib").absolutePath,
            File(jh, "lib").absolutePath,
            File(jh, "lib/server").absolutePath,
        ).joinToString(":")
        val ndk = ndkHome()
        val base = mutableMapOf(
            "HOME" to root.absolutePath,
            "PREFIX" to prefix.absolutePath,
            // apt uses this file instead of its compiled-in Termux sysconfdir.
            "APT_CONFIG" to File(prefix, "etc/apt/droid-apt.conf").absolutePath,
            "JAVA_HOME" to jh.absolutePath,
            "GRADLE_HOME" to gh.absolutePath,
            "ANDROID_HOME" to androidSdk.absolutePath,
            "ANDROID_SDK_ROOT" to androidSdk.absolutePath,
            "ANDROID_PLATFORM" to "android-${cfg.sdkApi}",
            "PATH" to path,
            "LD_LIBRARY_PATH" to libPath,
            "LANG" to "en_US.UTF-8",
            "TMPDIR" to tmp.absolutePath,
            // Override the JDK's hardcoded java.io.tmpdir and user.home: Gradle's metrics use
            // user.home for its .android settings, and the compiled value is the Termux path.
            "JAVA_OPTS" to "-Djava.io.tmpdir=${tmp.absolutePath} -Duser.home=${root.absolutePath}",
            "GRADLE_OPTS" to "-Djava.io.tmpdir=${tmp.absolutePath} -Duser.home=${root.absolutePath}",
            // Gradle/AGP running inside the app userland.
            "GRADLE_USER_HOME" to File(root, "gradle-user-home").absolutePath,
        )
        if (ndk != null) {
            base["ANDROID_NDK_HOME"] = ndk.absolutePath
            base["ANDROID_NDK_ROOT"] = ndk.absolutePath
            // CMake and Ninja from the Termux packages are already on PATH via $PREFIX/bin.
            base["CMAKE_TOOLCHAIN_FILE"] = File(ndk, "build/cmake/android.toolchain.cmake")
                .absolutePath
        }
        return base
    }

    fun platformJar(api: Int): File =
        File(platformsDir, "android-$api/android.jar")
}
