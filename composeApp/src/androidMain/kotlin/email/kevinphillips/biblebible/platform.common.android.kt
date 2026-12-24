package email.kevinphillips.biblebible

import androidx.compose.ui.graphics.toArgb
import android.app.Activity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.Composable

internal actual fun isDesktopPlatform(): Boolean {
    return false
}

internal actual fun getPlatformName(): String = "android"

@Composable
internal actual fun SetSystemBarColor(darkColor: Color, isDarkTheme: Boolean) {
    val activity = LocalContext.current as Activity
    activity.window.apply {
        navigationBarColor = darkColor.toArgb()

        WindowInsetsControllerCompat(this, this.decorView).apply {
            isAppearanceLightNavigationBars = !isDarkTheme
            isAppearanceLightStatusBars = !isDarkTheme
        }
    }
}