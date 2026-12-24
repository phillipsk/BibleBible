package email.kevinphillips.biblebible

internal expect fun platformIsDebugBuild(): Boolean

internal object DebugBuildFlag {
    var overrideForTesting: Boolean? = null

    val isDebug: Boolean
        get() = overrideForTesting ?: platformIsDebugBuild()
}
