package Shabaz.aura.ai.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.google.firebase.database.ServerValue
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Published app release metadata stored in Firebase Realtime Database at
 * `app_updates/latest` and `app_updates/releases/{id}`.
 */
data class AppUpdateRelease(
    val id: String,
    val versionCode: Long,
    val versionName: String,
    val changelog: String = "",
    val packageName: String = UpdateInstallPolicy.EXPECTED_PACKAGE_ID,
    val sha256: String,
    val signingCertSha256: String,
    val sizeBytes: Long,
    val minSdkVersion: Int = 24,
    val supportedAbis: List<String> = emptyList(),
    val storagePath: String,
    val downloadUrl: String,
    val mandatory: Boolean = false,
    val minSupportedVersionCode: Long = 0L,
    val enabled: Boolean = true,
    val publishedAt: Long = 0L,
    val publishedBy: String = "",
) {
    val displayVersion: String
        get() = "v$versionName (Build $versionCode)"

    fun isMandatoryFor(installedVersionCode: Long): Boolean =
        UpdateInstallPolicy.isUpdateMandatory(installedVersionCode, this)
}

/**
 * Local inspection result for an APK selected by the administrator before upload.
 */
data class InspectedApkInfo(
    val stagedFile: File,
    val fileName: String,
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val minSdkVersion: Int,
    val supportedAbis: List<String>,
    val sizeBytes: Long,
    val sha256: String,
    val signingCertSha256: String,
    val signingHistorySha256: Set<String>,
    val installedVersionCode: Long,
    val installedPackageName: String,
    val compatibleWithInstalled: Boolean,
    val compatibilityError: String? = null,
    val compatibilityWarning: String? = null,
)

/**
 * Pure Kotlin codec for Firebase RTDB release serialization and validation.
 */
internal object AppUpdateCodec {

    fun toRtdbMap(release: AppUpdateRelease, useServerTimestamp: Boolean = false): Map<String, Any?> = mapOf(
        "id" to release.id,
        "versionCode" to release.versionCode,
        "versionName" to release.versionName,
        "changelog" to release.changelog,
        "packageName" to release.packageName,
        "sha256" to release.sha256.lowercase(),
        "signingCertSha256" to release.signingCertSha256.lowercase(),
        "sizeBytes" to release.sizeBytes,
        "minSdkVersion" to release.minSdkVersion,
        "supportedAbis" to release.supportedAbis,
        "storagePath" to release.storagePath,
        "downloadUrl" to release.downloadUrl,
        "mandatory" to release.mandatory,
        "minSupportedVersionCode" to release.minSupportedVersionCode,
        "enabled" to release.enabled,
        "publishedAt" to if (useServerTimestamp) ServerValue.TIMESTAMP else release.publishedAt,
        "publishedBy" to release.publishedBy,
    )

    fun fromMap(idHint: String, raw: Map<String, Any?>?): AppUpdateRelease? {
        if (raw == null) return null
        val id = (raw["id"] as? String)?.trim().orEmpty().ifBlank { idHint.trim() }
        val versionCode = raw["versionCode"].asLong()
        val versionName = (raw["versionName"] as? String)?.trim().orEmpty()
        val packageName = (raw["packageName"] as? String)?.trim().orEmpty()
        val sha256 = (raw["sha256"] as? String)?.trim()?.lowercase().orEmpty()
        val signingCertSha256 = (raw["signingCertSha256"] as? String)?.trim()?.lowercase().orEmpty()
        val sizeBytes = raw["sizeBytes"].asLong()
        val storagePath = (raw["storagePath"] as? String)?.trim().orEmpty()
        val downloadUrl = (raw["downloadUrl"] as? String)?.trim().orEmpty()

        if (id.isBlank() || versionCode <= 0L || versionName.isBlank() || packageName.isBlank()) return null
        if (!SHA256_RE.matches(sha256) || !SHA256_RE.matches(signingCertSha256)) return null
        if (sizeBytes <= 0L || sizeBytes > UpdateInstallPolicy.MAX_APK_BYTES) return null
        if (!UpdateInstallPolicy.trustedFirebaseStoragePath(storagePath)) return null
        if (!UpdateInstallPolicy.trustedFirebaseDownloadUrl(downloadUrl)) return null

        val abis = (raw["supportedAbis"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()

        return AppUpdateRelease(
            id = id,
            versionCode = versionCode,
            versionName = versionName,
            changelog = (raw["changelog"] as? String).orEmpty(),
            packageName = packageName,
            sha256 = sha256,
            signingCertSha256 = signingCertSha256,
            sizeBytes = sizeBytes,
            minSdkVersion = raw["minSdkVersion"].asLong(24L).toInt().coerceAtLeast(1),
            supportedAbis = abis,
            storagePath = storagePath,
            downloadUrl = downloadUrl,
            mandatory = raw["mandatory"] as? Boolean ?: false,
            minSupportedVersionCode = raw["minSupportedVersionCode"].asLong(0L).coerceAtLeast(0L),
            enabled = raw["enabled"] as? Boolean ?: true,
            publishedAt = raw["publishedAt"].asLong(0L),
            publishedBy = (raw["publishedBy"] as? String)?.trim().orEmpty(),
        )
    }

    private fun Any?.asLong(default: Long = 0L): Long = when (this) {
        is Long -> this
        is Int -> toLong()
        is Double -> toLong()
        is Number -> toLong()
        is String -> toLongOrNull() ?: default
        else -> default
    }

    internal val SHA256_RE = Regex("^[0-9a-fA-F]{64}$")
}

/**
 * Inspects a picked APK file or Uri locally on device, computing SHA-256 and
 * verifying package ID, versionCode, ABI, and signing certificate compatibility
 * against the currently installed Aura build before upload is allowed.
 */
internal object ApkInspector {

    fun installedVersionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        packageVersionCode(info)
    }.getOrDefault(0L)

    fun packageVersionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()

    fun signerDigests(info: PackageInfo): Set<String> {
        val sigs: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return digestSignatures(sigs)
    }

    fun signerHistoryDigests(info: PackageInfo): Set<String> {
        val history: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return digestSignatures(history).ifEmpty { signerDigests(info) }
    }

    private fun digestSignatures(signatures: Array<Signature>?): Set<String> =
        signatures.orEmpty().mapNotNull { sig ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(sig.toByteArray())
                    .joinToString("") { b -> "%02x".format(b) }
            }.getOrNull()
        }.toSet()

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun inspectPickedUri(context: Context, uri: Uri): Result<InspectedApkInfo> = runCatching {
        val displayName = resolveFileName(context, uri).ifBlank { "aura-release.apk" }
        val stageDir = File(context.cacheDir, "apk_upload_stage").apply { mkdirs() }
        val stagedFile = File(stageDir, "staged_release.apk")
        stagedFile.delete()

        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        var checkedHeader = false

        val stream = context.contentResolver.openInputStream(uri)
            ?: error("Could not open the selected APK file.")

        stream.use { input ->
            FileOutputStream(stagedFile).use { output ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (!checkedHeader) {
                        require(n >= 4 && buf[0] == 0x50.toByte() && buf[1] == 0x4B.toByte()) {
                            "Selected file is not a valid Android APK package."
                        }
                        checkedHeader = true
                    }
                    totalBytes += n
                    require(totalBytes <= UpdateInstallPolicy.MAX_APK_BYTES) {
                        "APK exceeds the 512 MB maximum limit."
                    }
                    output.write(buf, 0, n)
                    digest.update(buf, 0, n)
                }
                output.fd.sync()
            }
        }
        require(totalBytes > 0L && checkedHeader) { "Selected APK file is empty or unreadable." }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }

        val abis: List<String>
        ZipFile(stagedFile).use { zip ->
            require(zip.getEntry("AndroidManifest.xml") != null) {
                "Selected archive does not contain AndroidManifest.xml and is not an APK."
            }
            abis = zip.entries().asSequence()
                .map { it.name }
                .filter { it.startsWith("lib/") && it.endsWith(".so") }
                .mapNotNull { it.split('/').getOrNull(1) }
                .distinct()
                .sorted()
                .toList()
        }

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidate = pm.getPackageArchiveInfo(stagedFile.absolutePath, flags)
            ?: error("Android PackageManager could not parse this APK.")
        candidate.applicationInfo?.let {
            it.sourceDir = stagedFile.absolutePath
            it.publicSourceDir = stagedFile.absolutePath
        }

        val installedPkg = installed.packageName.orEmpty()
        val candidatePkg = candidate.packageName.orEmpty()
        val installedVer = packageVersionCode(installed)
        val candidateVer = packageVersionCode(candidate)
        val candidateVerName = candidate.versionName.orEmpty().ifBlank { candidateVer.toString() }
        val minSdk = candidate.applicationInfo?.minSdkVersion ?: 24

        val installedSigners = signerDigests(installed)
        val candidateSigners = signerDigests(candidate)
        val candidateHistory = signerHistoryDigests(candidate)
        val primaryCertSha = candidateSigners.firstOrNull() ?: ""

        val signersMatch = installedSigners.isNotEmpty() && candidateSigners.isNotEmpty() &&
            if (installedSigners.size > 1 || candidateSigners.size > 1) {
                installedSigners == candidateSigners
            } else {
                installedSigners.all { it in candidateHistory }
            }

        val error = when {
            candidatePkg != installedPkg ->
                "Package ID mismatch: expected $installedPkg, got $candidatePkg."
            primaryCertSha.isBlank() || !signersMatch ->
                "Signing certificate mismatch: this APK is not signed with Aura's release/signing certificate."
            candidateVer < installedVer ->
                "Version downgrade blocked: APK build $candidateVer is older than installed build $installedVer."
            else -> null
        }

        val warning = when {
            error == null && candidateVer == installedVer ->
                "Build $candidateVer matches the version currently running on this device. Devices on older builds will update; devices on $candidateVer will treat it as up to date."
            else -> null
        }

        val safeFileName = if (displayName.endsWith(".apk", ignoreCase = true)) {
            displayName
        } else {
            "$displayName.apk"
        }

        InspectedApkInfo(
            stagedFile = stagedFile,
            fileName = safeFileName,
            packageName = candidatePkg,
            versionCode = candidateVer,
            versionName = candidateVerName,
            minSdkVersion = minSdk,
            supportedAbis = abis,
            sizeBytes = totalBytes,
            sha256 = sha256,
            signingCertSha256 = primaryCertSha,
            signingHistorySha256 = candidateHistory,
            installedVersionCode = installedVer,
            installedPackageName = installedPkg,
            compatibleWithInstalled = error == null,
            compatibilityError = error,
            compatibilityWarning = warning,
        )
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return File(uri.path.orEmpty()).name
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty()
    }
}
