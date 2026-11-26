package com.xiaoyumi.droidbuild.core

import com.xiaoyumi.droidbuild.data.EnvConfig
import java.io.File

/**
 * Runs shell commands inside the Termux prefix. The bootstrap's /bin/sh is used directly so that
 * bionic ELF binaries (java, aapt2, d8) resolve their loader and shared libraries correctly.
 */
class ShellExecutor(private val env: EnvManager) {

    fun exec(
        command: String,
        cfg: EnvConfig,
        workDir: File = env.root,
        onLine: (String) -> Unit,
    ): Int {
        require(env.isBootstrapReady()) { "Build environment is not installed" }
        val pb = ProcessBuilder(env.shell.absolutePath, "-c", command)
        pb.directory(workDir)
        pb.environment().apply {
            clear()
            putAll(env.environment(cfg))
        }
        pb.redirectErrorStream(true)
        val process = pb.start()
        process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { onLine(it) }
        }
        return process.waitFor()
    }

    /** Convenience for running a Gradle task in a generated project. */
    fun gradle(
        projectDir: File,
        tasks: String,
        cfg: EnvConfig,
        onLine: (String) -> Unit,
    ): Int {
        val gradle = File(env.gradleHomeFor(cfg.gradleVersion), "bin/gradle").absolutePath
        // Command-line -D is forwarded to the forked build JVM, guaranteeing the daemon uses
        // our writable tmp dir rather than the non-existent hardcoded Termux path.
        val cmd = "'$gradle' --no-daemon --stacktrace " +
            "-Djava.io.tmpdir='${env.tmp.absolutePath}' $tasks"
        return exec(cmd, cfg, projectDir, onLine)
    }
}
