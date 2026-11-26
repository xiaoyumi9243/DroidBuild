package com.xiaoyumi.droidbuild.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Mutable appearance state held at the activity root so theme changes recompose the whole
 * composition immediately. Persisted separately through Prefs.
 */
class ThemeState(
    mode: String,
    dynamic: Boolean,
    seed: String,
) {
    /** "system" / "light" / "dark". */
    var mode by mutableStateOf(mode)

    /** Material You dynamic color. Only meaningful on Android 12 (API 31) and above. */
    var dynamic by mutableStateOf(dynamic)

    /** Seed palette key: "blue" / "green" / "brown" / "red". */
    var seed by mutableStateOf(seed)
}
