package Shabaz.aura.ai.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * Saves generated files to the phone's normal Downloads folder via
 * MediaStore.Downloads (Android 10+, no permission, no Android/data path).
 * Older devices fall back to the public Downloads directory.
 *
 * Never overwrites an existing file: collisions get " (1)", " (2)", ...
 */
object Downloads {

    data class Saved(
        val uri: Uri,
        val displayName: String,
        val message: String,
    )

    /** Picks [name] or the first free "name (n).ext" so nothing is overwritten. */
    fun uniqueName(existing: (String) -> Boolean, name: String): String {
        if (!existing(name)) return name
        val base = name.substringBeforeLast('.', name)
        val ext = if ('.' in name) name.substringAfter('.', "") else ""
        var n = 1
        while (true) {
            val candidate = if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext"
            if (!existing(candidate)) return candidate
            n++
        }
    }

    suspend fun save(
        context: Context,
        displayName: String,
        mimeType: String,
        bytes: ByteArray,
        onProgress: (Int) -> Unit = {},
    ): Saved {
        val resolver = context.contentResolver
        val name = uniqueName({ exists(resolver, it) }, displayName)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Could not create a file in Downloads")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    onProgress(100)
                } ?: throw IllegalStateException("Could not write the Downloads file")
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                Saved(uri, name, "Saved to Downloads as $name")
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, name)
            file.writeBytes(bytes)
            Saved(
                FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file),
                name,
                "Saved to Downloads as $name",
            )
        }
    }

    /** Creates a pending Downloads entry and returns its Uri (for streaming exports). */
    fun pendingUri(context: Context, displayName: String, mimeType: String): Uri {
        val resolver = context.contentResolver
        val name = uniqueName({ exists(resolver, it) }, displayName)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Could not create a file in Downloads")
        return uri
    }

    private fun exists(resolver: android.content.ContentResolver, name: String): Boolean {
        val collection =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Downloads.EXTERNAL_CONTENT_URI
            else MediaStore.Files.getContentUri("external")
        val cursor = resolver.query(collection, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null) ?: return false
        cursor.use {
            while (it.moveToNext()) {
                if (it.getString(0) == name) return true
            }
        }
        return false
    }

    /** Opens a saved file, falling back to a share sheet if no app can view it. */
    fun openOrShare(context: Context, saved: Saved) {
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(saved.uri, "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(view) }
            .onFailure {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_STREAM, saved.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(share, "Open or share")) }
            }
    }
}
