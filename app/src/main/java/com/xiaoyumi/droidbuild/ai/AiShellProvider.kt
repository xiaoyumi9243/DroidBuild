package com.xiaoyumi.droidbuild.ai

import com.xiaoyumi.droidbuild.core.EnvManager
import java.io.File

/**
 * Connects the AI bash tool to the app's embedded Termux environment so the agent runs
 * `bash`, `gradle` and `pkg` exactly like the build pipeline does.
 */
class AiShellProvider(private val env: EnvManager, private val envVars: Map<String, String>) : AiShell {

    override fun newShell(command: String, workDir: File): ProcessBuilder {
        val bash = File(env.prefix, "bin/bash").let { if (it.exists()) it else env.shell }
        val pb = ProcessBuilder(bash.absolutePath, "-c", command)
        pb.directory(workDir)
        pb.environment().apply {
            putAll(envVars)
            put("PWD", workDir.absolutePath)
        }
        pb.redirectErrorStream(false)
        return pb
    }
}
