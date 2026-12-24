package email.kevinphillips.biblebible

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal actual fun isDesktopPlatform(): Boolean {
    return true
}

internal actual fun getPlatformName(): String = "desktop"

internal actual fun isDebugBuild(): Boolean = true

@Composable
internal actual fun SetSystemBarColor(darkColor: Color, isDarkTheme: Boolean) {
}