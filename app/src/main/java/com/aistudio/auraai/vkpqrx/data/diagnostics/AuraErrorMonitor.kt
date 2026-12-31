package Shabaz.aura.ai.data.diagnostics

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.Log
import Shabaz.aura.ai.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.system.exitProcess

/**
 * Centralized global error monitoring & crash reporting engine for Aura AI.
 *
 * Maintains two completely separate representations:
 * 1. Full original technical diagnostic report (sanitized ONLY for secrets)
 *    saved durably on disk, queued offline if needed, and delivered to Aura Command.
 * 2. Clean, friendly Aura-branded [UserErrorEvent] shown in the user popup with
 *    zero raw exceptions, stack traces, file paths, or internal names.
 */
object AuraErrorMonitor {
    private const val TAG = "AuraErrorMonitor"
    private const val QUEUE_FILE = "aura_diagnostic_queue.json"
    private const val INSTALL_ID_FILE = "aura_install_id.txt"
    private const val EXIT_REASON_MARK = "aura_last_exit_ts.txt"
    private const val MAX_BREADCRUMBS = 40
    private const val MAX_QUEUE_SIZE = 30

    private val installed = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val queueLock = Any()
    private val breadcrumbLock = Any()
    private val breadcrumbs = ArrayDeque<DiagnosticBreadcrumb>(MAX_BREADCRUMBS)
    private val seenNonFatalSignatures = LinkedHashMap<String, Long>()

    @Volatile private var appContext: Context? = null
    @Volatile private var appState: String = "starting"
    @Volatile private var installationId: String = ""
    @Volatile private var userProvider: (() -> Triple<String, String, String>)? = null
    @Volatile private var repositoryFactory: () -> AuraDiagnosticRepository = { AuraDiagnosticRepository() }

    private val _activeUserError = MutableStateFlow<UserErrorEvent?>(null)
    val activeUserError: StateFlow<UserErrorEvent?> = _activeUserError.asStateFlow()

    private val _pendingReportCount = MutableStateFlow(0)
    val pendingReportCount: StateFlow<Int> = _pendingReportCount.asStateFlow()

    fun install(
        application: Application,
        currentUserProvider: () -> Triple<String, String, String>,
    ) {
        if (!installed.compareAndSet(false, true)) return
        appContext = application.applicationContext
        userProvider = currentUserProvider
        installationId = loadOrCreateInstallationId(application.applicationContext)
        recordBreadcrumb("App", "Application started", "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")

        // Track foreground / background state safely without retaining Activity references.
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var startedCount = 0
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                recordBreadcrumb("Lifecycle", "Created", activity.localClassName.substringAfterLast('.'))
            }
            override fun onActivityStarted(activity: Activity) {
                startedCount++
                appState = "foreground"
            }
            override fun onActivityResumed(activity: Activity) {
                appState = "foreground"
            }
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) {
                startedCount = (startedCount - 1).coerceAtLeast(0)
                if (startedCount == 0) appState = "background"
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        if (previousHandler !is GlobalUncaughtHandler) {
            Thread.setDefaultUncaughtExceptionHandler(GlobalUncaughtHandler(previousHandler))
        }

        // Check Android 11+ native/system historical exit reasons & flush any offline queue.
        scope.launch {
            collectHistoricalNativeExits()
            flushQueue()
        }
    }

    fun setRepositoryForTest(factory: () -> AuraDiagnosticRepository) {
        repositoryFactory = factory
    }

    fun recordBreadcrumb(component: String, event: String, detail: String = "") {
        synchronized(breadcrumbLock) {
            if (breadcrumbs.size >= MAX_BREADCRUMBS) breadcrumbs.removeFirst()
            breadcrumbs.addLast(
                DiagnosticBreadcrumb(
                    timestampMs = System.currentTimeMillis(),
                    component = component.take(48),
                    event = event.take(80),
                    detail = AuraErrorSanitizer.redact(detail).take(160),
                )
            )
        }
    }

    fun dismissUserError() {
        _activeUserError.value = null
    }

    /**
     * Captures a recoverable or fatal exception, persists the full original
     * technical report safely, submits it asynchronously, and optionally
     * surfaces a clean Aura-branded popup to the user.
     */
    fun reportError(
        error: Throwable,
        component: String,
        severity: ErrorSeverity = ErrorSeverity.MEDIUM,
        extraContext: Map<String, String> = emptyMap(),
        showUserPopup: Boolean = false,
        canRetry: Boolean = false,
        onRetry: (() -> Unit)? = null,
        fatal: Boolean = false,
    ): DiagnosticReport {
        val report = buildReport(
            error = error,
            threadName = Thread.currentThread().name,
            component = component,
            severity = severity,
            extraContext = extraContext,
            fatal = fatal,
            recoverable = !fatal,
        )
        recordBreadcrumb(component, "Exception captured", report.exceptionClass)

        // Avoid spamming identical non-fatal popups/writes inside a 30-second window.
        val now = System.currentTimeMillis()
        val throttled = !fatal && !showUserPopup && synchronized(seenNonFatalSignatures) {
            val prev = seenNonFatalSignatures[report.signature]
            seenNonFatalSignatures[report.signature] = now
            if (seenNonFatalSignatures.size > 60) {
                val oldest = seenNonFatalSignatures.entries.first().key
                seenNonFatalSignatures.remove(oldest)
            }
            prev != null && now - prev < 30_000L
        }
        if (throttled) return report

        enqueueReportSync(report)

        if (showUserPopup) {
            _activeUserError.value = UserErrorEvent(
                reportId = report.reportId,
                title = "Something went wrong",
                message = "Aura encountered an unexpected problem. We're sorry for the interruption. Our team has been notified and is working to improve your experience.",
                deliveryStatus = DeliveryStatus.PENDING,
                canRetry = canRetry && onRetry != null,
                fatal = fatal,
                onRetry = onRetry,
            )
        }

        if (!fatal) {
            scope.launch {
                val confirmed = trySubmitSingle(report)
                if (showUserPopup && _activeUserError.value?.reportId == report.reportId) {
                    _activeUserError.value = _activeUserError.value?.copy(
                        deliveryStatus = if (confirmed) DeliveryStatus.SUBMITTED else DeliveryStatus.QUEUED_OFFLINE,
                    )
                }
            }
        }
        return report
    }

    /** Retries all queued offline diagnostic reports safely. */
    fun flushQueue() {
        val ctx = appContext ?: return
        val items = readQueue(ctx)
        _pendingReportCount.value = items.size
        if (items.isEmpty()) return
        scope.launch {
            items.forEach { report ->
                trySubmitSingle(report)
            }
        }
    }

    /** Shows the user popup for a pending fatal crash recovered on next launch. */
    fun surfacePendingFatalReportOnLaunch(): DiagnosticReport? {
        val ctx = appContext ?: return null
        val fatal = readQueue(ctx).lastOrNull { it.fatal } ?: return null
        return fatal
    }

    fun buildReport(
        error: Throwable,
        threadName: String,
        component: String,
        severity: ErrorSeverity,
        extraContext: Map<String, String> = emptyMap(),
        fatal: Boolean = false,
        recoverable: Boolean = !fatal,
    ): DiagnosticReport {
        val rawTrace = StringWriter().also { sw ->
            PrintWriter(sw).use { error.printStackTrace(it) }
        }.toString()
        val redactedTrace = AuraErrorSanitizer.redact(rawTrace)
        val redactedMessage = AuraErrorSanitizer.redact(error.message).ifBlank { "(no exception message)" }
        val missingLib = AuraErrorSanitizer.extractMissingLibrary(redactedMessage, redactedTrace)
        val primary = AuraErrorSanitizer.primaryFrame(error)
        val exceptionClass = error::class.java.name
        val sourceFile = primary?.fileName.orEmpty()
        val className = primary?.className.orEmpty()
        val methodName = primary?.methodName.orEmpty()
        val lineNumber = primary?.lineNumber ?: -1
        val signature = AuraErrorSanitizer.computeSignature(exceptionClass, sourceFile, methodName, missingLib)
        val title = AuraErrorSanitizer.inferTitle(exceptionClass, redactedMessage, missingLib, component)
        val (uid, name, email) = runCatching { userProvider?.invoke() }.getOrNull() ?: Triple("", "", "")
        val now = System.currentTimeMillis()
        val safeContext = AuraErrorSanitizer.redactMap(
            buildMap {
                putAll(extraContext)
                if (missingLib.isNotBlank()) put("missing_library", missingLib)
                put("supported_abis", Build.SUPPORTED_ABIS.joinToString(","))
            }
        )
        val crumbs = synchronized(breadcrumbLock) { breadcrumbs.toList() }
        val affected = listOfNotNull(uid.ifBlank { installationId.ifBlank { "anonymous" } })
        val jniError = if (exceptionClass.contains("UnsatisfiedLinkError") || missingLib.isNotBlank()) {
            redactedMessage
        } else {
            ""
        }

        return DiagnosticReport(
            reportId = AuraErrorSanitizer.generateReportId(),
            signature = signature,
            errorTitle = title,
            severity = severity.key,
            exceptionClass = exceptionClass,
            originalMessage = redactedMessage,
            originalStackTrace = redactedTrace,
            causeChain = AuraErrorSanitizer.buildCauseChain(error),
            nativeBacktrace = "",
            nativeSignal = "",
            jniError = jniError,
            missingLibrary = missingLib,
            component = component,
            module = "app",
            sourceFile = sourceFile,
            className = className,
            methodName = methodName,
            lineNumber = lineNumber,
            threadName = threadName,
            userId = uid,
            userName = name,
            userEmail = email,
            appVersion = BuildConfig.VERSION_NAME,
            buildNumber = BuildConfig.VERSION_CODE,
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            manufacturer = Build.MANUFACTURER.orEmpty(),
            deviceModel = Build.MODEL.orEmpty(),
            architecture = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            installationId = installationId,
            appState = appState,
            createdAt = now,
            firstSeen = now,
            lastSeen = now,
            occurrenceCount = 1L,
            affectedUsers = affected,
            status = BugStatus.NEW.key,
            deliveryStatus = DeliveryStatus.QUEUED_OFFLINE.key,
            internalContext = safeContext,
            breadcrumbs = crumbs,
            fatal = fatal,
            recoverable = recoverable,
        )
    }

    private suspend fun trySubmitSingle(report: DiagnosticReport): Boolean {
        val ctx = appContext ?: return false
        return try {
            repositoryFactory().submitReport(report)
            removeFromQueue(ctx, report.reportId)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Diagnostic report ${report.reportId} queued for retry: ${e.message}")
            false
        }
    }

    /**
     * Captures Android 11+ (API 30+) native crashes, ANRs, and unexpected process
     * terminations from the OS exit reasons archive so native signals like SIGSEGV
     * or SIGABRT are recovered automatically on next launch.
     */
    private fun collectHistoricalNativeExits() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val ctx = appContext ?: return
        runCatching {
            val markFile = File(ctx.filesDir, EXIT_REASON_MARK)
            val lastProcessed = if (markFile.isFile) markFile.readText().trim().toLongOrNull() ?: 0L else 0L
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val reasons = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5)
            var newest = lastProcessed
            for (reason in reasons) {
                if (reason.timestamp <= lastProcessed) continue
                if (reason.timestamp > newest) newest = reason.timestamp
                val isNative = reason.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
                val isCrash = reason.reason == android.app.ApplicationExitInfo.REASON_CRASH
                val isAnr = reason.reason == android.app.ApplicationExitInfo.REASON_ANR
                if (!isNative && !isAnr && !isCrash) continue

                val traceText = runCatching {
                    reason.traceInputStream?.bufferedReader()?.use { it.readText().take(24_000) }.orEmpty()
                }.getOrDefault("")
                val description = AuraErrorSanitizer.redact(reason.description ?: "Unexpected termination")
                val signal = when {
                    isNative -> "NATIVE_STATUS_${reason.status}"
                    isAnr -> "ANR"
                    else -> "EXIT_STATUS_${reason.status}"
                }
                val exClass = when {
                    isNative -> "NativeCrash ($signal)"
                    isAnr -> "ApplicationNotResponding"
                    else -> "ProcessCrash"
                }
                val (uid, name, email) = runCatching { userProvider?.invoke() }.getOrNull() ?: Triple("", "", "")
                val missingLib = AuraErrorSanitizer.extractMissingLibrary(description, traceText)
                val sig = AuraErrorSanitizer.computeSignature(exClass, "native", reason.processName.orEmpty(), missingLib)
                val report = DiagnosticReport(
                    reportId = AuraErrorSanitizer.generateReportId(),
                    signature = sig,
                    errorTitle = when {
                        isNative -> "Native crash ($signal)"
                        isAnr -> "App stopped responding (ANR)"
                        else -> "Unexpected termination: ${description.take(48)}"
                    },
                    severity = ErrorSeverity.CRITICAL.key,
                    exceptionClass = exClass,
                    originalMessage = description,
                    originalStackTrace = AuraErrorSanitizer.redact(traceText).ifBlank { description },
                    nativeBacktrace = if (isNative) AuraErrorSanitizer.redact(traceText) else "",
                    nativeSignal = signal,
                    missingLibrary = missingLib,
                    component = if (isNative) "NativeRuntime" else "SystemProcess",
                    module = "native",
                    threadName = reason.processName.orEmpty(),
                    userId = uid,
                    userName = name,
                    userEmail = email,
                    appVersion = BuildConfig.VERSION_NAME,
                    buildNumber = BuildConfig.VERSION_CODE,
                    androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    manufacturer = Build.MANUFACTURER.orEmpty(),
                    deviceModel = Build.MODEL.orEmpty(),
                    architecture = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
                    installationId = installationId,
                    appState = "terminated",
                    createdAt = reason.timestamp,
                    firstSeen = reason.timestamp,
                    lastSeen = reason.timestamp,
                    affectedUsers = listOf(uid.ifBlank { installationId.ifBlank { "anonymous" } }),
                    status = BugStatus.NEW.key,
                    deliveryStatus = DeliveryStatus.QUEUED_OFFLINE.key,
                    fatal = true,
                    recoverable = false,
                )
                enqueueReportSync(report)
            }
            if (newest > lastProcessed) {
                markFile.writeText(newest.toString())
            }
        }.onFailure {
            Log.w(TAG, "Unable to inspect historical exit reasons: ${it.message}")
        }
    }

    private fun enqueueReportSync(report: DiagnosticReport) {
        val ctx = appContext ?: return
        synchronized(queueLock) {
            val current = readQueue(ctx).toMutableList()
            current.removeAll { it.reportId == report.reportId }
            current.add(report)
            val trimmed = current.takeLast(MAX_QUEUE_SIZE)
            writeQueueSync(ctx, trimmed)
            _pendingReportCount.value = trimmed.size
        }
    }

    private fun removeFromQueue(ctx: Context, reportId: String) {
        synchronized(queueLock) {
            val remaining = readQueue(ctx).filterNot { it.reportId == reportId }
            writeQueueSync(ctx, remaining)
            _pendingReportCount.value = remaining.size
        }
    }

    private fun readQueue(ctx: Context): List<DiagnosticReport> {
        val file = File(ctx.filesDir, QUEUE_FILE)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<DiagnosticReport>>(file.readText())
        }.getOrDefault(emptyList())
    }

    private fun writeQueueSync(ctx: Context, items: List<DiagnosticReport>) {
        val file = File(ctx.filesDir, QUEUE_FILE)
        runCatching {
            val encoded = json.encodeToString(items).toByteArray(Charsets.UTF_8)
            FileOutputStream(file).use { out ->
                out.write(encoded)
                out.fd.sync()
            }
        }.onFailure {
            Log.e(TAG, "Could not persist diagnostic queue: ${it.message}")
        }
    }

    private fun loadOrCreateInstallationId(ctx: Context): String {
        val file = File(ctx.filesDir, INSTALL_ID_FILE)
        if (file.isFile) {
            val saved = runCatching { file.readText().trim() }.getOrNull()
            if (!saved.isNullOrBlank()) return saved
        }
        val created = "inst_" + UUID.randomUUID().toString().replace("-", "").take(16)
        runCatching { file.writeText(created) }
        return created
    }

    private class GlobalUncaughtHandler(
        private val delegate: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            runCatching {
                val report = buildReport(
                    error = error,
                    threadName = thread.name,
                    component = "UncaughtException",
                    severity = ErrorSeverity.CRITICAL,
                    fatal = true,
                    recoverable = false,
                )
                enqueueReportSync(report)
            }
            if (delegate != null) {
                delegate.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }
}
