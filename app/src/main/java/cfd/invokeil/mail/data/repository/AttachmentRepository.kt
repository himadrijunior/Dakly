package cfd.invokeil.mail.data.repository

import android.content.Context
import android.net.Uri
import cfd.invokeil.mail.data.local.AttachmentDir
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Attachment staging + blob downloads. Picked attachments are COPIED into
 * app-private storage immediately (stable across picker permission windows);
 * downloads land in the attachments cache dir.
 */
@Singleton
class AttachmentRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @AttachmentDir private val dir: File,
) : AttachmentReader {

    /** Stages a picked file (SAF) into the private attachments dir; returns its URI. */
    suspend fun stagePicked(uri: Uri, suggestedName: String): OutboxRepository.PendingAttachment =
        withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw java.io.IOException("Can't read the selected file.")
            val safe = suggestedName.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "attachment" }
            val f = File(dir, "pick-${System.currentTimeMillis()}-$safe")
            input.use { ins -> f.outputStream().use { ins.copyTo(it) } }
            val size = f.length()
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                ?: guessMime(safe)
            OutboxRepository.PendingAttachment(
                localUri = Uri.fromFile(f).toString(),
                name = safe,
                size = size,
                type = mime,
            )
        }

    /** AttachmentReader impl for the outbox pipeline. */
    override suspend fun read(localUri: String, name: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val f = if (localUri.startsWith("file://")) File(Uri.parse(localUri).path ?: return@runCatching null)
            else File(localUri)
            if (f.exists()) f.readBytes() else null
        }.getOrNull()
    }

    /** Downloads a blob to a file (viewer/worker path). Returns the local file. */
    suspend fun download(bytes: ByteArray, fileName: String): File = withContext(Dispatchers.IO) {
        val safe = fileName.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "download" }
        val f = File(dir, "dl-${System.currentTimeMillis()}-$safe")
        f.writeBytes(bytes)
        f
    }

    suspend fun readFile(f: File): ByteArray = withContext(Dispatchers.IO) { f.readBytes() }

    fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "txt" -> "text/plain"
            "html" -> "text/html"
            "json" -> "application/json"
            "zip" -> "application/zip"
            "doc", "docx" -> "application/msword"
            "xls", "xlsx" -> "application/vnd.ms-excel"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            else -> "application/octet-stream"
        }
    }

    /** Storage stats (screen 19). */
    data class StorageStats(val attachmentsBytes: Long, val attachmentsCount: Int)

    suspend fun storageStats(): StorageStats = withContext(Dispatchers.IO) {
        val files = dir.listFiles() ?: emptyArray()
        StorageStats(files.sumOf { it.length() }, files.size)
    }

    /** Free-up-space: delete downloaded/picked staging beyond retention. */
    suspend fun freeAttachmentCache(): Int = withContext(Dispatchers.IO) {
        val files = dir.listFiles() ?: emptyArray()
        var n = 0
        files.forEach { if (it.delete()) n++ }
        n
    }
}
