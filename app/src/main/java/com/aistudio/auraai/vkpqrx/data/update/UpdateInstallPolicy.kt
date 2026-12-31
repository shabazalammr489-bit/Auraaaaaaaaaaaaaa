package Shabaz.aura.ai.data.update

import java.io.File

/** Values are displayed in settings; AUTO still obeys the configured device-access policy. */
enum class UpdateInstallMethod { AUTO, ROOT, SHIZUKU, SYSTEM }

internal object UpdateInstallPolicy {
    const val EXPECTED_PACKAGE_ID = "shabaz.aura.com"
    const val MAX_APK_BYTES = 512L * 1024 * 1024
    private val STORAGE_PATH_RE = Regex("^app_releases/[A-Za-z0-9._-]+/[A-Za-z0-9._-]+\\.apk$")

    fun command(apk: File, user: Int): Array<String> {
        require(apk.isFile && apk.length() in 1..MAX_APK_BYTES && user >= 0) { "Update APK is unavailable." }
        val path = "'" + apk.absolutePath.replace("'", "'\\''") + "'"
        // A pipe is required: Android can reject a shared-storage file descriptor sent over Binder.
        return arrayOf("/system/bin/sh", "-c", "/system/bin/cat $path | /system/bin/pm install -r --user $user -S ${apk.length()}")
    }

    fun succeeded(exit: Int, timedOut: Boolean, output: String) =
        exit == 0 && !timedOut && output.lineSequence().any { it.trim() == "Success" }

    fun trustedFirebaseStoragePath(path: String): Boolean =
        !path.contains("..") && STORAGE_PATH_RE.matches(path.trim())

    fun trustedFirebaseDownloadUrl(url: String): Boolean = runCatching {
        val uri = java.net.URI(url.trim())
        val host = uri.host?.lowercase().orEmpty()
        uri.scheme == "https" &&
            uri.port in listOf(-1, 443) &&
            uri.userInfo == null &&
            (
                host == "firebasestorage.googleapis.com" ||
                    host.endsWith(".firebasestorage.app") ||
                    host.endsWith(".appspot.com")
                )
    }.getOrDefault(false)

    fun isUpdateAvailable(
        installedVersionCode: Long,
        release: AppUpdateRelease?,
        expectedPackageId: String = EXPECTED_PACKAGE_ID,
    ): Boolean =
        release != null &&
            release.enabled &&
            release.packageName == expectedPackageId &&
            release.versionCode > installedVersionCode

    fun isUpdateMandatory(
        installedVersionCode: Long,
        release: AppUpdateRelease?,
        expectedPackageId: String = EXPECTED_PACKAGE_ID,
    ): Boolean =
        isUpdateAvailable(installedVersionCode, release, expectedPackageId) &&
            release != null &&
            (release.mandatory || (release.minSupportedVersionCode > 0L && installedVersionCode < release.minSupportedVersionCode))

    fun supportsDeviceAbi(releaseAbis: List<String>, deviceAbis: List<String>): Boolean =
        releaseAbis.isEmpty() || deviceAbis.any { it in releaseAbis }

    fun compatible(
        installedPackage: String,
        candidatePackage: String,
        installedVersion: Long,
        candidateVersion: Long,
        currentSigners: Set<String>,
        candidateSigners: Set<String>,
        candidateHistory: Set<String>,
    ): Boolean =
        installedPackage == candidatePackage && candidateVersion >= installedVersion && currentSigners.isNotEmpty() &&
            if (currentSigners.size > 1 || candidateSigners.size > 1) currentSigners == candidateSigners
            else candidateSigners.isNotEmpty() && currentSigners.all { it in candidateHistory }

    fun verifyDownloadedRelease(
        installedPackage: String,
        installedVersion: Long,
        currentSigners: Set<String>,
        candidatePackage: String,
        candidateVersion: Long,
        candidateSigners: Set<String>,
        candidateHistory: Set<String>,
        downloadedSha256: String,
        release: AppUpdateRelease,
    ): Result<Unit> {
        if (candidatePackage != installedPackage || candidatePackage != release.packageName) {
            return Result.failure(IllegalArgumentException("Package identity mismatch ($candidatePackage)."))
        }
        if (candidateVersion < release.versionCode || candidateVersion <= installedVersion) {
            return Result.failure(IllegalArgumentException("Downloaded APK build ($candidateVersion) is not newer than installed build ($installedVersion)."))
        }
        if (!downloadedSha256.equals(release.sha256, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("SHA-256 checksum verification failed. Please retry download."))
        }
        if (release.signingCertSha256.isNotBlank() && release.signingCertSha256.lowercase() !in candidateSigners.map { it.lowercase() } &&
            release.signingCertSha256.lowercase() !in candidateHistory.map { it.lowercase() }
        ) {
            return Result.failure(IllegalArgumentException("APK signing certificate does not match the published release signature."))
        }
        if (!compatible(installedPackage, candidatePackage, installedVersion, candidateVersion, currentSigners, candidateSigners, candidateHistory)) {
            return Result.failure(IllegalArgumentException("APK signing certificate is incompatible with the installed app."))
        }
        return Result.success(Unit)
    }
}
