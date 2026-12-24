package email.kevinphillips.biblebible

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal expect fun isDesktopPlatform(): Boolean

internal expect fun getPlatformName(): String

internal expect fun isDebugBuild(): Boolean

@Composable
internal expect fun SetSystemBarColor(darkColor: Color, isDarkTheme: Boolean = true)