package Shabaz.aura.ai.data.support

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.UploadTask
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class SupportStorageService(
    private val context: Context,
) {
    private val storage by lazy { FirebaseStorage.getInstance() }
    private val activeUploads = ConcurrentHashMap<String, UploadTask>()

    private val cacheDir: File
        get() = File(context.cacheDir, "support_attachments").apply { mkdirs() }

    private fun cachedFileFor(meta: SupportAttachmentMeta, messageId: String): File {
        val safeName = SupportAttachmentClassifier.sanitizeFileName(
            meta.fileName.ifBlank { "${messageId}.${meta.extension.ifBlank { "bin" }}" },
        )
        return File(cacheDir, "${messageId}_$safeName")
    }

    fun hasCachedFile(meta: SupportAttachmentMeta, messageId: String): File? {
        if (messageId.isBlank()) return null
        val target = cachedFileFor(meta, messageId)
        if (!target.isFile || target.length() <= 0L) return null
        if (meta.sizeBytes > 0L && target.length() != meta.sizeBytes) return null
        return target
    }

    suspend fun uploadAttachment(
        conversationId: String,
        messageId: String,
        inspected: SupportAttachmentClassifier.InspectedAttachment,
        onProgress: (Float) -> Unit = {},
    ): SupportAttachmentMeta = withContext(Dispatchers.IO) {
        val safeName = SupportAttachmentClassifier.sanitizeFileName(inspected.fileName)
        val storagePath = "support_attachments/$conversationId/$messageId/$safeName"
        val ref = storage.reference.child(storagePath)
        val metadata = StorageMetadata.Builder()
            .setContentType(inspected.mimeType.ifBlank { "application/octet-stream" })
            .build()

        val task = ref.putBytes(inspected.bytes, metadata)
        activeUploads[messageId] = task
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                task.addOnProgressListener { snap ->
                    val total = snap.totalByteCount.coerceAtLeast(1L)
                    val progress = (snap.bytesTransferred.toFloat() / total.toFloat()).coerceIn(0.02f, 0.99f)
                    onProgress(progress)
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
            SupportAttachmentMeta(
                storagePath = storagePath,
                fileName = safeName,
                mimeType = inspected.mimeType,
                extension = inspected.extension,
                sizeBytes = inspected.sizeBytes,
                durationMs = inspected.durationMs,
                width = inspected.width,
                height = inspected.height,
                sha256 = inspected.sha256,
            )
        } finally {
            activeUploads.remove(messageId, task)
        }
    }

    fun cancelUpload(messageId: String) {
        activeUploads.remove(messageId)?.cancel()
    }

    suspend fun deleteStorageObject(storagePath: String) = withContext(Dispatchers.IO) {
        if (storagePath.isBlank()) return@withContext
        runCatching {
            storage.reference.child(storagePath).delete().await()
        }
        Unit
    }

    suspend fun downloadAttachment(
        messageId: String,
        meta: SupportAttachmentMeta,
        onProgress: (Float) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        hasCachedFile(meta, messageId)?.let { cached ->
            onProgress(1f)
            return@withContext cached
        }
        require(meta.storagePath.isNotBlank()) { "Attachment storage path is missing." }
        val target = cachedFileFor(meta, messageId)
        val part = File(cacheDir, "${target.name}.part")
        part.delete()

        val task = storage.reference.child(meta.storagePath).getFile(part)
        suspendCancellableCoroutine<Unit> { cont ->
            task.addOnProgressListener { snap ->
                val total = snap.totalByteCount.takeIf { it > 0L } ?: meta.sizeBytes.coerceAtLeast(1L)
                val progress = (snap.bytesTransferred.toFloat() / total.toFloat()).coerceIn(0.05f, 0.99f)
                onProgress(progress)
            }
            task.addOnSuccessListener {
                if (cont.isActive) cont.resume(Unit)
            }
            task.addOnFailureListener { err ->
                part.delete()
                if (cont.isActive) cont.resumeWithException(err)
            }
            task.addOnCanceledListener {
                part.delete()
                if (cont.isActive) cont.cancel(CancellationException("Download cancelled"))
            }
            cont.invokeOnCancellation {
                task.cancel()
            }
        }
        target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        onProgress(1f)
        target
    }

    suspend fun saveImageToGallery(
        file: File,
        mimeType: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(file.isFile && file.length() > 0L) { "Image file is unavailable." }
            val resolvedMime = mimeType.ifBlank { "image/jpeg" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                    put(MediaStore.Images.Media.MIME_TYPE, resolvedMime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Aura Support")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create gallery entry.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    } ?: error("Could not write to gallery.")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
                "Saved image to gallery"
            } else {
                val picturesDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
                val dest = File(picturesDir, file.name)
                file.copyTo(dest, overwrite = true)
                "Saved image to ${dest.name}"
            }
        }
    }

    suspend fun saveFileToDownloads(
        file: File,
        mimeType: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(file.isFile && file.length() > 0L) { "File is unavailable." }
            val resolvedMime = mimeType.ifBlank { "application/octet-stream" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Aura Support")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Downloads entry.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    } ?: error("Could not write file to Downloads.")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                }
                "Saved ${file.name} to Downloads"
            } else {
                val downloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                val dest = File(downloadsDir, file.name)
                file.copyTo(dest, overwrite = true)
                "Saved ${dest.name}"
            }
        }
    }

    suspend fun openFileWithSystemViewer(
        file: File,
        mimeType: String,
    ): Result<Unit> = withContext(Dispatchers.Main) {
        runCatching {
            require(file.isFile && file.length() > 0L) { "File is unavailable." }
            val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
            val staged = File(sharedDir, file.name)
            withContext(Dispatchers.IO) {
                if (file.canonicalPath != staged.canonicalPath) {
                    file.copyTo(staged, overwrite = true)
                }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.update", staged)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
