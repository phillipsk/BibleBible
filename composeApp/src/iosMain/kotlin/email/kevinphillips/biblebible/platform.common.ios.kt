package email.kevinphillips.biblebible

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import kotlin.experimental.ExperimentalNativeApi
import platform.UIKit.UIApplication
import platform.UIKit.UIColor

internal actual fun isDesktopPlatform(): Boolean {
    return false
}

internal actual fun getPlatformName(): String = "ios"

@OptIn(ExperimentalNativeApi::class)
internal actual fun isDebugBuild(): Boolean = kotlin.native.Platform.isDebugBinary

@Composable
internal actual fun SetSystemBarColor(darkColor: Color, isDarkTheme: Boolean) {
/*    val uiColor = UIColor.yellowColor()
    val keyWindow = UIApplication.sharedApplication.keyWindow
    keyWindow?.backgroundColor = uiColor

    // Optional: change the status bar appearance (iOS 13+)
    // This approach modifies the appearance of the top status bar.
    keyWindow?.rootViewController?.setNeedsStatusBarAppearanceUpdate()*/
}