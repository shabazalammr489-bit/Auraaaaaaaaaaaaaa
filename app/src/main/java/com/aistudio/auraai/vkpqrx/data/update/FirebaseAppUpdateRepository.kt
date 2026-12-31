package Shabaz.aura.ai.data.update

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FileDownloadTask
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.UploadTask
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import Shabaz.aura.ai.data.cloud.AuraRealtimeDatabase
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class FirebaseAppUpdateRepository(
    @Suppress("unused") private val context: Context,
) {
    sealed interface UploadStage {
        data object Idle : UploadStage
        data class Uploading(val percent: Int, val uploadedMb: Float, val totalMb: Float) : UploadStage
        data object Verifying : UploadStage
        data object Publishing : UploadStage
        data class Completed(val release: AppUpdateRelease) : UploadStage
        data class Failed(val message: String) : UploadStage
    }

    private val storage by lazy { FirebaseStorage.getInstance() }
    private val activeUpload = AtomicReference<UploadTask?>(null)
    private val activeDownload = AtomicReference<FileDownloadTask?>(null)

    fun observeLatestRelease(): Flow<AppUpdateRelease?> =
        AuraRealtimeDatabase.observe(PATH_LATEST).map { raw ->
            AppUpdateCodec.fromMap("latest", raw)
        }

    fun observeAllReleases(): Flow<List<AppUpdateRelease>> =
        AuraRealtimeDatabase.observeSnapshot(PATH_RELEASES).map { snapshot ->
            snapshot.children.mapNotNull { child ->
                val id = child.key ?: return@mapNotNull null
                val map = (child.value as? Map<*, *>)
                    ?.entries
                    ?.mapNotNull { (k, v) -> (k as? String)?.let { it to v } }
                    ?.toMap()
                AppUpdateCodec.fromMap(id, map)
            }.sortedWith(
                compareByDescending<AppUpdateRelease> { it.versionCode }
                    .thenByDescending { it.publishedAt },
            )
        }

    suspend fun fetchLatestRelease(): AppUpdateRelease? = withContext(Dispatchers.IO) {
        val raw = AuraRealtimeDatabase.read(PATH_LATEST)
        AppUpdateCodec.fromMap("latest", raw)
    }

    fun cancelActiveUpload() {
        activeUpload.getAndSet(null)?.cancel()
    }

    fun cancelActiveDownload() {
        activeDownload.getAndSet(null)?.cancel()
    }

    suspend fun downloadReleaseApk(
        release: AppUpdateRelease,
        outFile: File,
        partFile: File,
        onProgress: (Int, Float, Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        require(UpdateInstallPolicy.trustedFirebaseStoragePath(release.storagePath)) {
            "Untrusted Firebase Storage release path."
        }
        outFile.parentFile?.mkdirs()
        partFile.parentFile?.mkdirs()
        partFile.delete()

        val task = storage.reference.child(release.storagePath).getFile(partFile)
        activeDownload.set(task)
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                task.addOnProgressListener { snap ->
                    val total = snap.totalByteCount.takeIf { it > 0L } ?: release.sizeBytes.coerceAtLeast(1L)
                    val transferred = snap.bytesTransferred.coerceAtLeast(0L)
                    val pct = ((transferred * 100L) / total).toInt().coerceIn(0, 100)
                    onProgress(pct, transferred / 1_048_576f, total / 1_048_576f)
                }
                task.addOnSuccessListener {
                    if (cont.isActive) cont.resume(Unit)
                }
                task.addOnFailureListener { err ->
                    partFile.delete()
                    if (cont.isActive) cont.resumeWithException(err)
                }
                task.addOnCanceledListener {
                    partFile.delete()
                    if (cont.isActive) cont.cancel(CancellationException("Download cancelled"))
                }
                cont.invokeOnCancellation {
                    task.cancel()
                }
            }
            outFile.delete()
            if (!partFile.renameTo(outFile)) {
                partFile.copyTo(outFile, overwrite = true)
                partFile.delete()
            }
            outFile
        } finally {
            activeDownload.compareAndSet(task, null)
        }
    }

    suspend fun uploadAndPublishRelease(
        apk: InspectedApkInfo,
        changelog: String,
        mandatory: Boolean,
        minSupportedVersionCode: Long,
        publishAsLatest: Boolean,
        onStage: (UploadStage) -> Unit,
    ): Result<AppUpdateRelease> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            val releaseId = "v${apk.versionCode}_$now"
            val sanitizedName = apk.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
            val storagePath = "app_releases/$releaseId/$sanitizedName"
            require(UpdateInstallPolicy.trustedFirebaseStoragePath(storagePath)) {
                "Invalid release storage path: $storagePath"
            }

            val ref = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType("application/vnd.android.package-archive")
                .build()

            val totalMb = (apk.sizeBytes / 1_048_576f).coerceAtLeast(0.01f)
            onStage(UploadStage.Uploading(0, 0f, totalMb))

            val task = ref.putFile(android.net.Uri.fromFile(apk.stagedFile), metadata)
            activeUpload.set(task)
            try {
                suspendCancellableCoroutine<Unit> { cont ->
                    task.addOnProgressListener { snap ->
                        val total = snap.totalByteCount.takeIf { it > 0L } ?: apk.sizeBytes.coerceAtLeast(1L)
                        val transferred = snap.bytesTransferred.coerceAtLeast(0L)
                        val pct = ((transferred * 100L) / total).toInt().coerceIn(0, 100)
                        onStage(UploadStage.Uploading(pct, transferred / 1_048_576f, total / 1_048_576f))
                    }
                    task.addOnSuccessListener {
                        if (cont.isActive) cont.resume(Unit)
                    }
                    task.addOnFailureListener { err ->
                        if (cont.isActive) cont.resumeWithException(err)
                    }
                    task.addOnCanceledListener {
                        if (cont.isActive) cont.cancel(CancellationException("Upload cancelled"))
                    }
                    cont.invokeOnCancellation {
                        task.cancel()
                    }
                }
            } finally {
                activeUpload.compareAndSet(task, null)
            }

            onStage(UploadStage.Verifying)
            val downloadUrl = ref.downloadUrl.await().toString()
            require(UpdateInstallPolicy.trustedFirebaseDownloadUrl(downloadUrl)) {
                "Unexpected download URL returned by Firebase Storage."
            }

            val publisher = FirebaseAuth.getInstance().currentUser?.email.orEmpty()
            val release = AppUpdateRelease(
                id = releaseId,
                versionCode = apk.versionCode,
                versionName = apk.versionName,
                changelog = changelog.trim(),
                packageName = apk.packageName,
                sha256 = apk.sha256.lowercase(),
                signingCertSha256 = apk.signingCertSha256.lowercase(),
                sizeBytes = apk.sizeBytes,
                minSdkVersion = apk.minSdkVersion,
                supportedAbis = apk.supportedAbis,
                storagePath = storagePath,
                downloadUrl = downloadUrl,
                mandatory = mandatory,
                minSupportedVersionCode = minSupportedVersionCode.coerceAtLeast(0L),
                enabled = true,
                publishedAt = now,
                publishedBy = publisher,
            )

            onStage(UploadStage.Publishing)
            val payload = AppUpdateCodec.toRtdbMap(release, useServerTimestamp = true)
            val updates = buildMap<String, Any?> {
                put("$PATH_RELEASES/$releaseId", payload)
                if (publishAsLatest) {
                    put(PATH_LATEST, payload)
                }
            }
            AuraRealtimeDatabase.updateMultiPath(updates)
            onStage(UploadStage.Completed(release))
            release
        }.onFailure { err ->
            if (err !is CancellationException) {
                onStage(UploadStage.Failed(err.message ?: "Release upload failed"))
            }
        }
    }

    suspend fun updateReleasePolicy(
        release: AppUpdateRelease,
        enabled: Boolean,
        mandatory: Boolean,
        minSupportedVersionCode: Long,
        alsoUpdateLatestIfMatches: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val updated = release.copy(
                enabled = enabled,
                mandatory = mandatory,
                minSupportedVersionCode = minSupportedVersionCode.coerceAtLeast(0L),
            )
            val payload = AppUpdateCodec.toRtdbMap(updated, useServerTimestamp = false)
            val updates = buildMap<String, Any?> {
                put("$PATH_RELEASES/${release.id}", payload)
                if (alsoUpdateLatestIfMatches) {
                    put(PATH_LATEST, payload)
                }
            }
            AuraRealtimeDatabase.updateMultiPath(updates)
        }
    }

    suspend fun promoteToLatest(release: AppUpdateRelease): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = AppUpdateCodec.toRtdbMap(release, useServerTimestamp = false)
            AuraRealtimeDatabase.replace(PATH_LATEST, payload)
        }
    }

    suspend fun deleteRelease(
        release: AppUpdateRelease,
        isCurrentLatest: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (release.storagePath.isNotBlank()) {
                try {
                    storage.reference.child(release.storagePath).delete().await()
                } catch (e: StorageException) {
                    if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) throw e
                }
            }
            val updates = buildMap<String, Any?> {
                put("$PATH_RELEASES/${release.id}", null)
                if (isCurrentLatest) {
                    put(PATH_LATEST, null)
                }
            }
            AuraRealtimeDatabase.updateMultiPath(updates)
        }
    }

    companion object {
        private const val PATH_LATEST = "app_updates/latest"
        private const val PATH_RELEASES = "app_updates/releases"
    }
}
