package com.xiaoyumi.droidbuild.ai

import java.util.concurrent.ConcurrentHashMap

/**
 * One-shot hand-off from the build log button to the full-screen chat.
 * The log text is held here instead of being stuffed into a navigation argument.
 */
internal object AiPending {

    private val logAnalyses = ConcurrentHashMap<String, String>()

    fun requestLogAnalysis(projectPath: String, buildLog: String, emptyText: String) {
        val body = buildLog.ifBlank { emptyText }.take(12_000)
        logAnalyses[projectPath] = body
    }

    /** Returns and clears the queued log for this project. */
    fun takeLogAnalysis(projectPath: String): String? = logAnalyses.remove(projectPath)
}
