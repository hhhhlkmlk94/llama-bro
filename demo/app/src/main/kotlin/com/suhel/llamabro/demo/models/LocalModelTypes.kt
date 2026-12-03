package com.suhel.llamabro.demo.models

import android.content.ContentResolver
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.suhel.llamabro.hub.HfModel
import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream

/** Metadata persisted for an imported local GGUF model. */
@Serializable
data class LocalModelMeta(
    val id: String,
    val key: String,
    val name: String,
    val fileName: String,
    val sizeBytes: Long,
    val mmprojFileName: String? = null,
    val mmprojBytes: Long = 0L,
    val architecture: String? = null,
    val hasChatTemplate: Boolean = true,
    val takesImages: Boolean = false,
    val takesAudio: Boolean = false,
    val thinks: Boolean = false,
    val parameters: Long? = null,
    val sampling: LocalSamplingDto? = null,
    val isEmbedder: Boolean = false,
    val importedAt: Long = 0L,
) {
    val totalBytes: Long get() = sizeBytes + mmprojBytes

    fun hfModel(): HfModel = HfModel.parse(key)
}

/** Progress while copying an imported GGUF file into app storage. */
data class ImportProgress(val fileName: String, val bytesCopied: Long, val totalBytes: Long?) {
    val fraction: Float? get() = totalBytes?.takeIf { it > 0 }?.let { (bytesCopied.toFloat() / it).coerceIn(0f, 1f) }
}

/** Raised when a picked local file cannot be imported (wrong format, insufficient space, read failure). */
class LocalImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Platform abstraction for reading a picked file URI and checking available disk space. */
interface LocalImportSource {
    fun displayNameAndSize(uri: Uri): Pair<String, Long?>

    fun openInputStream(uri: Uri): InputStream?

    fun availableBytes(dir: File): Long
}

/** Production [LocalImportSource] backed by Android's [ContentResolver] and [StatFs]. */
class AndroidImportSource(private val resolver: ContentResolver) : LocalImportSource {
    override fun displayNameAndSize(uri: Uri): Pair<String, Long?> {
        var name: String? = null
        var size: Long? = null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                name = it.getString(0)?.takeIf { s -> s.isNotBlank() }
                val sizeCol = it.getColumnIndex(OpenableColumns.SIZE)
                if (sizeCol >= 0 && !it.isNull(sizeCol)) size = it.getLong(sizeCol).takeIf { v -> v > 0 }
            }
        }
        val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: DEFAULT_NAME
        return (name ?: fallbackName) to size
    }

    override fun openInputStream(uri: Uri): InputStream? = resolver.openInputStream(uri)

    override fun availableBytes(dir: File): Long {
        dir.mkdirs()
        return StatFs(dir.path).availableBytes
    }

    private companion object {
        const val DEFAULT_NAME = "model.gguf"
    }
}
