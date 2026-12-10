package data.diagnostics

import email.kevinphillips.biblebible.BuildKonfig
import email.kevinphillips.biblebible.DebugBuildFlag
import io.github.aakira.napier.DebugAntilog
import io.github.aakira.napier.Napier

internal object DebugLog {
    private var napierInstalled = false

    val isEnabled: Boolean
        get() = DebugBuildFlag.isDebug || BuildKonfig.ENABLE_DIAGNOSTIC_LOGGING

    fun ensureNapierInitialized(): Boolean {
        if (!isEnabled) return false
        if (napierInstalled) return true
        return runCatching {
            Napier.base(DebugAntilog())
            napierInstalled = true
            true
        }.getOrDefault(false)
    }

    fun format(domain: String, event: String, vararg fields: Pair<String, Any?>): String {
        val cleanDomain = domain.trim().ifEmpty { "App" }
        val cleanEvent = event.trim().ifEmpty { "event" }
        if (fields.isEmpty()) return "[BB][$cleanDomain] $cleanEvent"
        val suffix = fields.joinToString(" ") { (key, value) ->
            val cleanVal = value?.toString()?.replace('\n', ' ')?.replace('\r', ' ')?.trim() ?: "null"
            "${key.trim()}=$cleanVal"
        }
        return "[BB][$cleanDomain] $cleanEvent $suffix"
    }

    fun d(domain: String, event: String, vararg fields: Pair<String, Any?>) {
        if (!isEnabled) return
        ensureNapierInitialized()
        Napier.d(
            message = format(domain, event, *fields),
            tag = "BB.${domain.trim().ifEmpty { "App" }}",
        )
    }

    fun w(
        domain: String,
        event: String,
        vararg fields: Pair<String, Any?>,
        throwable: Throwable? = null,
    ) {
        if (!isEnabled) return
        ensureNapierInitialized()
        Napier.w(
            message = format(domain, event, *fields),
            throwable = throwable,
            tag = "BB.${domain.trim().ifEmpty { "App" }}",
        )
    }

    fun e(
        domain: String,
        event: String,
        vararg fields: Pair<String, Any?>,
        throwable: Throwable? = null,
    ) {
        if (!isEnabled) return
        ensureNapierInitialized()
        Napier.e(
            message = format(domain, event, *fields),
            throwable = throwable,
            tag = "BB.${domain.trim().ifEmpty { "App" }}",
        )
    }

    fun redactUid(uid: String?): String {
        val clean = uid?.trim().orEmpty()
        if (clean.isEmpty()) return "none"
        return if (clean.length <= 6) clean else "${clean.take(6)}..."
    }

    fun redactEmail(email: String?): String {
        val clean = email?.trim().orEmpty()
        if (clean.isEmpty()) return "none"
        val atIdx = clean.indexOf('@')
        if (atIdx <= 0) return "***"
        val local = clean.substring(0, atIdx)
        val domain = clean.substring(atIdx + 1)
        return "${local.first()}***@$domain"
    }
}
