package Shabaz.aura.ai.local

import Shabaz.aura.ai.BuildConfig
import androidx.annotation.Keep
import Shabaz.aura.ai.data.diagnostics.AuraErrorMonitor
import Shabaz.aura.ai.data.diagnostics.ErrorSeverity
import java.util.concurrent.atomic.AtomicBoolean

@Keep
object LocalNative {
    const val UNAVAILABLE_MESSAGE = "On-device models aren't available in this build."

    private val attempted = AtomicBoolean(false)
    @Volatile private var loaded = false
    @Volatile private var reportedFailure = false
    @Volatile var loadFailure: Throwable? = null
        private set

    val isAvailable: Boolean
        get() = ensureLoaded()

    fun ensureLoaded(): Boolean {
        if (!BuildConfig.NATIVE_MODELS_SUPPORTED) {
            loadFailure = UnsupportedOperationException("Native model support was not included in this build.")
            return false
        }
        if (loaded) return true
        if (attempted.get()) return false
        synchronized(this) {
            if (loaded) return true
            if (attempted.get()) return false
            attempted.set(true)
            AuraErrorMonitor.recordBreadcrumb("LocalNative", "Loading libharness_local.so")
            return try {
                System.loadLibrary("harness_local")
                if (android.os.Process.is64Bit()) {
                    check(loadBackend("libggml-cpu.so")) { "CPU inference backend could not load." }
                }
                loaded = true
                AuraErrorMonitor.recordBreadcrumb("LocalNative", "libharness_local.so loaded")
                true
            } catch (e: UnsatisfiedLinkError) {
                loadFailure = e
                reportUnavailableOnce(e)
                false
            } catch (e: Throwable) {
                loadFailure = e
                reportUnavailableOnce(e)
                false
            }
        }
    }

    fun requireAvailable() {
        if (!ensureLoaded()) {
            throw IllegalStateException(UNAVAILABLE_MESSAGE, loadFailure)
        }
    }

    private fun reportUnavailableOnce(error: Throwable) {
        if (reportedFailure) return
        reportedFailure = true
        AuraErrorMonitor.reportError(
            error = error,
            component = "LocalNative",
            severity = ErrorSeverity.HIGH,
            extraContext = mapOf(
                "library_name" to "libharness_local.so",
                "native_module" to "harness_local",
                "optional_feature" to "true",
                "reason" to "On-device inference native library unavailable in APK",
            ),
            showUserPopup = false,
            fatal = false,
        )
    }

    external fun loadBackend(path: String): Boolean
    external fun gpuDevice(): String
    external fun releaseCachedModel()
    external fun isModelCached(path: ByteArray): Boolean
    external fun cachedModelPath(): String
    external fun loadModel(handle: Long, path: ByteArray, gpu: Boolean)
    external fun benchmark(handle: Long, path: ByteArray, gpu: Boolean, threads: Int, promptThreads: Int, callback: BenchmarkCallback, prompt: ByteArray = "What is 17 + 25? Reply with only the number.".toByteArray(Charsets.UTF_8)): ByteArray
    external fun create(): Long
    external fun isCancelled(handle: Long): Boolean
    external fun cancel(handle: Long)
    external fun destroy(handle: Long)
    external fun generateChat(handle: Long, path: ByteArray, projector: ByteArray, request: ByteArray,
        images: Array<ByteArray>, context: Int, input: Int, output: Int, threads: Int, promptThreads: Int, gpu: Boolean, cacheKey: ByteArray, callback: ChatCallback): ByteArray
    external fun convertSafetensors(handle: Long, directory: ByteArray, output: ByteArray, threads: Int)
    external fun generate(
        handle: Long,
        path: ByteArray,
        roles: Array<String>,
        contents: Array<ByteArray>,
        context: Int,
        input: Int,
        output: Int,
        threads: Int,
        callback: Callback,
    ): IntArray

    @Keep
    interface Callback {
        fun onToken(bytes: ByteArray): Boolean
    }

    @Keep
    interface ChatCallback {
        fun onEvent(bytes: ByteArray): Boolean
        fun onWarning(bytes: ByteArray): Boolean
    }
    @Keep
    interface BenchmarkCallback {
        fun onOutput(bytes: ByteArray): Boolean = true
        fun onProgress(phase: String, tokens: Int, seconds: Double): Boolean
    }
}
