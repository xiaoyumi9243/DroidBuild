package com.xiaoyumi.droidbuild.ai

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xiaoyumi.droidbuild.data.Prefs

/**
 * Process-wide AI master switch. Every AI entry point renders only while this is true,
 * so turning it off removes the AI icon from every screen except the settings row itself.
 */
object AiState {

    var enabled by mutableStateOf(true)
        private set

    fun load(context: Context) {
        enabled = Prefs(context.applicationContext).aiEnabled()
    }

    fun set(context: Context, value: Boolean) {
        enabled = value
        Prefs(context.applicationContext).saveAiEnabled(value)
    }
}
