package Shabaz.aura.ai.data.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * In-app updater backed exclusively by Firebase Realtime Database (`app_updates/latest`)
 * and Firebase Storage (`app_releases/...`).
 *
 * Flow:
 * 1. Check RTDB for the latest published release and compare `versionCode` against
 *    the installed app's `longVersionCode`.
 * 2. Show an optional or mandatory update prompt (with Markdown release notes).
 * 3. Download the APK via Firebase Storage SDK with real progress and verify SHA-256,
 *    package ID (`shabaz.aura.com`), and signing certificate compatibility.
 * 4. Hand off to Root / Shizuku (if configured) or Android's package installer.
 * 5. Recheck installed `versionCode` on Activity resume / user recheck.
 */
class UpdateManager(
    private val context: Context,
    private val access: Shabaz.aura.ai.data.env.DeviceAccessManager,
    val repository: FirebaseAppUpdateRepository = FirebaseAppUpdateRepository(context),
) {
    enum class Phase { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, INSTALLING, DONE, ERROR }

    data class LatestRelease(
        val releaseId: String,
        val versionCode: Long,
        val versionName: String,
        val tag: String,
        val name: String,
        val body: String,
        val storagePath: String,
        val downloadUrl: String,
        val apkName: String,
        val apkBytes: Long,
        val apkSha256: String,
        val signingCertSha256: String,
        val minSdkVersion: Int = 24,
        val supportedAbis: List<String> = emptyList(),
        val mandatory: Boolean = false,
        val minSupportedVersionCode: Long = 0L,
        val publishedAt: Long = 0L,
    ) {
        fun toModel(): AppUpdateRelease = AppUpdateRelease(
            id = releaseId,
            versionCode = versionCode,
            versionName = versionName,
            changelog = body,
            packageName = UpdateInstallPolicy.EXPECTED_PACKAGE_ID,
            sha256 = apkSha256,
            signingCertSha256 = signingCertSha256,
            sizeBytes = apkBytes,
            minSdkVersion = minSdkVersion,
            supportedAbis = supportedAbis,
            storagePath = storagePath,
            downloadUrl = downloadUrl,
            mandatory = mandatory,
            minSupportedVersionCode = minSupportedVersionCode,
            enabled = true,
            publishedAt = publishedAt,
        )

        fun isMandatoryFor(installedVersionCode: Long): Boolean =
            mandatory || (minSupportedVersionCode > 0L && installedVersionCode < minSupportedVersionCode)
    }

    sealed interface Step {
        data object Idle : Step
        data object Checking : Step
        data class UpToDate(val current: String) : Step
        data class Available(val release: LatestRelease) : Step
        data class Downloading(val release: LatestRelease, val percent: Int, val mb: Float, val totalMb: Float) : Step
        data class Installing(val release: LatestRelease, val viaShizuku: Boolean, val viaRoot: Boolean = false) : Step
        data class Done(val viaShizuku: Boolean, val viaRoot: Boolean = false) : Step
        data class Error(val message: String, val release: LatestRelease? = null) : Step
    }

    private val _step = MutableStateFlow<Step>(Step.Idle)
    val step: StateFlow<Step> = _step.asStateFlow()

    private val operation = Mutex()
    private val cancelled = AtomicBoolean(false)
    @Volatile private var dismissedOptionalReleaseId: String? = null
    @Volatile private var lastObservedRelease: LatestRelease? = null

    private val preferences = context.getSharedPreferences("update-installation", Context.MODE_PRIVATE)
    private val mutableMethod = MutableStateFlow(
        runCatching { UpdateInstallMethod.valueOf(preferences.getString("method", "AUTO")!!) }
            .getOrDefault(UpdateInstallMethod.AUTO),
    )
    val installMethod = mutableMethod.asStateFlow()

    fun setInstallMethod(method: UpdateInstallMethod) {
        if (_step.value is Step.Downloading || _step.value is Step.Installing) return
        preferences.edit().putString("method", method.name).apply()
        mutableMethod.value = method
    }

    /** Where downloads stage: shared external files dir (shell-uid & FileProvider readable). */
    private val updateDir: File
        get() = File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "update",
        ).apply { mkdirs() }

    private fun stagedApkFile(): File = File(updateDir, "pending-update.apk")

    private val foregroundChecks = ForegroundUpdateChecks()

    fun installedVersionCode(): Long = ApkInspector.installedVersionCode(context)

    fun installedVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    suspend fun checkOnForeground() = foregroundChecks.run { check(manual = false) }

    /**
     * Manual checks always report their outcome; automatic failures stay quiet and retry.
     * Unauthenticated startup checks skip quietly until Firebase Auth completes.
     */
    suspend fun check(manual: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (_step.value is Step.Downloading || _step.value is Step.Installing) return@withContext true
        if (manual) dismissedOptionalReleaseId = null
        if (FirebaseAuth.getInstance().currentUser == null) {
            if (manual) {
                _step.value = Step.Error("Sign in with your account to check for Aura updates.")
            }
            return@withContext false
        }
        operation.withLock {
            val state = _step.value
            if (state is Step.Downloading || state is Step.Installing ||
                !manual && (state is Step.Available || (state is Step.Error && state.release != null))
            ) {
                return@withLock true
            }
            val installedCode = installedVersionCode()
            val currentName = installedVersionName().ifBlank { installedCode.toString() }
            try {
                _step.value = Step.Checking
                val remote = repository.fetchLatestRelease()
                val release = remote?.takeIf {
                    UpdateInstallPolicy.isUpdateAvailable(installedCode, it) &&
                        UpdateInstallPolicy.supportsDeviceAbi(it.supportedAbis, Build.SUPPORTED_ABIS.toList())
                }?.toLatestRelease()
                lastObservedRelease = release
                _step.value = when {
                    release == null -> {
                        if (manual) Step.UpToDate("v$currentName (Build $installedCode)") else Step.Idle
                    }
                    !manual && !release.isMandatoryFor(installedCode) && release.releaseId == dismissedOptionalReleaseId -> Step.Idle
                    else -> Step.Available(release)
                }
                true
            } catch (e: CancellationException) {
                _step.value = Step.Idle
                throw e
            } catch (e: Exception) {
                if (!manual) android.util.Log.w("AppUpdater", "Automatic Firebase update check failed", e)
                _step.value = if (manual) Step.Error(e.message ?: "Update check failed") else Step.Idle
                false
            }
        }
    }

    /**
     * Called by [RealtimeAppUpdateObserver] whenever `app_updates/latest` changes in RTDB.
     */
    internal fun onRealtimeReleaseChanged(remote: AppUpdateRelease?) {
        val installedCode = installedVersionCode()
        val state = _step.value
        if (remote == null || !UpdateInstallPolicy.isUpdateAvailable(installedCode, remote) ||
            !UpdateInstallPolicy.supportsDeviceAbi(remote.supportedAbis, Build.SUPPORTED_ABIS.toList())
        ) {
            lastObservedRelease = null
            if (state is Step.Available || (state is Step.Error && state.release != null)) {
                _step.value = Step.Idle
            }
            return
        }

        val mapped = remote.toLatestRelease()
        lastObservedRelease = mapped
        if (state is Step.Downloading || state is Step.Installing) return

        val mandatory = mapped.isMandatoryFor(installedCode)
        if (!mandatory && mapped.releaseId == dismissedOptionalReleaseId && state !is Step.Available) {
            return
        }
        if (state is Step.Idle || state is Step.UpToDate || state is Step.Available) {
            _step.value = Step.Available(mapped)
        }
    }

    /**
     * Rechecks installed `versionCode` after returning from Android's package installer
     * or unknown-sources settings. Clears prompt & staged APK once installed, or restores
     * mandatory update prompt if the user backed out of the installer.
     */
    fun recheckAfterInstall() {
        val installedCode = installedVersionCode()
        val state = _step.value
        val activeRelease = when (state) {
            is Step.Available -> state.release
            is Step.Downloading -> state.release
            is Step.Installing -> state.release
            is Step.Error -> state.release
            else -> lastObservedRelease
        }
        if (activeRelease != null && installedCode >= activeRelease.versionCode) {
            runCatching { stagedApkFile().delete() }
            lastObservedRelease = null
            dismissedOptionalReleaseId = null
            _step.value = Step.Idle
            return
        }
        if (activeRelease != null && (state is Step.Installing || state is Step.Done)) {
            if (activeRelease.isMandatoryFor(installedCode)) {
                _step.value = Step.Available(activeRelease)
            } else if (state is Step.Installing) {
                _step.value = Step.Available(activeRelease)
            }
        }
    }

    fun dismiss() {
        val current = _step.value
        if (current is Step.Installing) return
        val targetRelease = when (current) {
            is Step.Available -> current.release
            is Step.Downloading -> current.release
            is Step.Error -> current.release
            else -> null
        }
        val installedCode = installedVersionCode()
        val isMandatory = targetRelease?.isMandatoryFor(installedCode) == true

        if (isMandatory) {
            if (current is Step.Downloading) {
                cancelled.set(true)
                repository.cancelActiveDownload()
                _step.value = Step.Available(current.release)
            }
            // Mandatory updates cannot be dismissed to Idle.
            return
        }

        if (current is Step.Available || (current is Step.Error && targetRelease != null)) {
            dismissedOptionalReleaseId = targetRelease?.releaseId
        }
        cancelled.set(true)
        repository.cancelActiveDownload()
        _step.value = Step.Idle
    }

    private suspend fun download(release: LatestRelease): File {
        val out = stagedApkFile()
        val partial = File(updateDir, "pending-update.apk.part")
        return repository.downloadReleaseApk(
            release = release.toModel(),
            outFile = out,
            partFile = partial,
            onProgress = { pct, mb, totalMb ->
                if (!cancelled.get()) {
                    _step.value = Step.Downloading(release, pct, mb, totalMb)
                }
            },
        )
    }

    internal fun validateApk(apk: File, release: LatestRelease) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val current = pm.getPackageInfo(context.packageName, flags)
        val candidate = requireNotNull(pm.getPackageArchiveInfo(apk.absolutePath, flags)) {
            "The downloaded file is not a valid APK."
        }
        candidate.applicationInfo?.let {
            it.sourceDir = apk.absolutePath
            it.publicSourceDir = apk.absolutePath
        }
        val currentVer = ApkInspector.packageVersionCode(current)
        val candidateVer = ApkInspector.packageVersionCode(candidate)
        val installedSigners = ApkInspector.signerDigests(current)
        val newSigners = ApkInspector.signerDigests(candidate)
        val history = ApkInspector.signerHistoryDigests(candidate)
        val computedSha256 = ApkInspector.computeSha256(apk)

        val verifyResult = UpdateInstallPolicy.verifyDownloadedRelease(
            installedPackage = current.packageName.orEmpty(),
            installedVersion = currentVer,
            currentSigners = installedSigners,
            candidatePackage = candidate.packageName.orEmpty(),
            candidateVersion = candidateVer,
            candidateSigners = newSigners,
            candidateHistory = history,
            downloadedSha256 = computedSha256,
            release = release.toModel(),
        )
        require(verifyResult.isSuccess) {
            verifyResult.exceptionOrNull()?.message ?: "APK verification failed."
        }
        require((candidate.applicationInfo?.minSdkVersion ?: 1) <= Build.VERSION.SDK_INT) {
            "This update requires a newer Android version."
        }
        ZipFile(apk).use { zip ->
            val abis = zip.entries().asSequence()
                .map { it.name }
                .filter { it.startsWith("lib/") && it.endsWith(".so") }
                .mapNotNull { it.split('/').getOrNull(1) }
                .toSet()
            require(abis.isEmpty() || Build.SUPPORTED_ABIS.any { it in abis }) {
                "This APK does not support this device architecture."
            }
        }
    }

    suspend fun startUpdate(
        release: LatestRelease,
        onOpenSystemInstaller: (File) -> Unit,
        onOpenUnknownSourcesSettings: () -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        if (!operation.tryLock()) return@withContext
        cancelled.set(false)
        try {
            _step.value = Step.Downloading(release, 0, 0f, release.apkBytes / 1_048_576f)
            val apk = download(release)
            currentCoroutineContext().ensureActive()
            if (cancelled.get()) return@withContext
            validateApk(apk, release)
            val method = installMethod.value
            if (method != UpdateInstallMethod.SYSTEM) {
                val backend = when (method) {
                    UpdateInstallMethod.ROOT -> Shabaz.aura.ai.data.env.DeviceBackend.ROOT
                    UpdateInstallMethod.SHIZUKU -> Shabaz.aura.ai.data.env.DeviceBackend.SHIZUKU
                    else -> null
                }
                val attempt = access.installUpdate(apk, backend) { selected ->
                    _step.value = Step.Installing(
                        release,
                        viaShizuku = selected == Shabaz.aura.ai.data.env.DeviceBackend.SHIZUKU,
                        viaRoot = selected == Shabaz.aura.ai.data.env.DeviceBackend.ROOT,
                    )
                }
                if (attempt != null) {
                    val (selected, result) = attempt
                    if (UpdateInstallPolicy.succeeded(result.exitCode, result.timedOut, result.output)) {
                        _step.value = Step.Done(
                            viaShizuku = selected == Shabaz.aura.ai.data.env.DeviceBackend.SHIZUKU,
                            viaRoot = selected == Shabaz.aura.ai.data.env.DeviceBackend.ROOT,
                        )
                        apk.delete()
                    } else {
                        _step.value = Step.Error(
                            "Installation was not confirmed. Check the app version before retrying.",
                            release,
                        )
                    }
                    return@withContext
                }
                check(method == UpdateInstallMethod.AUTO) {
                    "The selected install method is unavailable. Connect it in device access settings, or choose Android installer."
                }
            }
            _step.value = Step.Installing(release, viaShizuku = false)
            if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                _step.value = Step.Error(NEED_INSTALL_PERMISSION, release)
                withContext(Dispatchers.Main) { onOpenUnknownSourcesSettings() }
            } else {
                withContext(Dispatchers.Main) { onOpenSystemInstaller(apk) }
            }
        } catch (e: CancellationException) {
            val installedCode = installedVersionCode()
            _step.value = if (release.isMandatoryFor(installedCode)) Step.Available(release) else Step.Idle
            throw e
        } catch (e: Exception) {
            if (!cancelled.get()) {
                _step.value = Step.Error(e.message ?: "Update failed", release)
            }
        } finally {
            operation.unlock()
        }
    }

    suspend fun continueSystemInstall(release: LatestRelease, apk: File, onOpenSystemInstaller: (File) -> Unit) {
        withContext(Dispatchers.IO) { validateApk(apk, release) }
        _step.value = Step.Installing(release, viaShizuku = false)
        withContext(Dispatchers.Main) { onOpenSystemInstaller(apk) }
    }

    private fun AppUpdateRelease.toLatestRelease(): LatestRelease {
        val fileName = storagePath.substringAfterLast('/', "aura-v$versionName.apk")
        return LatestRelease(
            releaseId = id,
            versionCode = versionCode,
            versionName = versionName,
            tag = "v$versionName",
            name = "Aura v$versionName (Build $versionCode)",
            body = changelog,
            storagePath = storagePath,
            downloadUrl = downloadUrl,
            apkName = fileName,
            apkBytes = sizeBytes,
            apkSha256 = sha256,
            signingCertSha256 = signingCertSha256,
            minSdkVersion = minSdkVersion,
            supportedAbis = supportedAbis,
            mandatory = mandatory,
            minSupportedVersionCode = minSupportedVersionCode,
            publishedAt = publishedAt,
        )
    }

    companion object {
        const val NEED_INSTALL_PERMISSION =
            "Allow installs from this source to continue. Grant it, then tap Update again."
    }
}
