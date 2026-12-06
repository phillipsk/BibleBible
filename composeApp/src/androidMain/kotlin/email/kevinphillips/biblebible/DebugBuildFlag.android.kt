package email.kevinphillips.biblebible

import android.content.pm.ApplicationInfo
import email.kevinphillips.biblebible.cache.DriverFactory

internal actual fun platformIsDebugBuild(): Boolean =
    runCatching {
        val ctx = DriverFactory.context.applicationContext
        (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }.getOrDefault(false)
