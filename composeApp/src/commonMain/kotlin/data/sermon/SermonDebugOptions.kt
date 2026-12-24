package data.sermon

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import email.kevinphillips.biblebible.DebugBuildFlag

/**
 * Runtime debug toggle controlled from the Sign-In entry prompt (or Account dialog) in Debug/V3
 * builds. Defaults to OFF so Debug/V3 builds exercise real-world production behavior unless toggled.
 */
internal object SermonDebugOptions {
    private var enabledState by mutableStateOf(false)

    val enabled: Boolean
        get() = enabledState

    val isEffectiveDebugMode: Boolean
        get() = DebugBuildFlag.isDebug && enabledState

    fun setEnabled(value: Boolean) {
        enabledState = DebugBuildFlag.isDebug && value
    }

    fun resetForTesting() {
        enabledState = false
    }
}
