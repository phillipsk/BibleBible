import data.diagnostics.DebugLog
import kotlin.jvm.JvmStatic


internal object NapierLogger {
    @JvmStatic
    internal fun initIosNapierLogger() {
        DebugLog.ensureNapierInitialized()
    }
}
