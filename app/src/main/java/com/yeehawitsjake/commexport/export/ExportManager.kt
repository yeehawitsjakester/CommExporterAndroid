package com.yeehawitsjake.commexport.export

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.yeehawitsjake.commexport.data.ContactsRepository
import com.yeehawitsjake.commexport.data.SmsRepository
import com.yeehawitsjake.commexport.model.CallEntry
import com.yeehawitsjake.commexport.model.ExportFormat
import com.yeehawitsjake.commexport.model.Message
import com.yeehawitsjake.commexport.model.SmsThread

/** Outcome summary shown to the user after an export run. */
data class ExportResult(
    val filesWritten: Int,
    val mediaCopied: Int,
    val vcardsWritten: Int,
    val threadsExported: Int,
    val callsExported: Int,
    val warnings: List<String>,
    val rootLabel: String,
) {
    val ok get() = filesWritten > 0 || warnings.isEmpty()
}

/**
 * Writes exports under a user-chosen SAF tree. Layout:
 *   cea/sms/<address>/export.{csv,json,xml,html}
 *   cea/sms/<address>/media/<attachments>
 *   cea/calls/calls.{csv,json,xml,html}
 */
class ExportManager(
    private val context: Context,
    private val smsRepo: SmsRepository,
    private val contacts: ContactsRepository,
) {
    private val warnings = ArrayList<String>()
    private var filesWritten = 0
    private var mediaCopied = 0
    private var vcardsWritten = 0

    private fun reset() {
        warnings.clear(); filesWritten = 0; mediaCopied = 0; vcardsWritten = 0
    }

    private fun root(treeUri: Uri): DocumentFile? =
        DocumentFile.fromTreeUri(context, treeUri)

    // ---- public entry points ----------------------------------------------

    fun exportCalls(
        treeUri: Uri,
        calls: List<CallEntry>,
        formats: Set<ExportFormat>,
        includeVCard: Boolean,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExportResult {
        reset()
        val base = root(treeUri)
        if (base == null) {
            warnings += "Could not open the selected folder."
            return summary(0, 0)
        }
        val cea = ensureDir(base, "cea")
        val callsDir = cea?.let { ensureDir(it, "calls") }
        if (callsDir == null) {
            warnings += "Could not create cea/calls folder."
            return summary(0, 0)
        }
        val total = formats.size + (if (includeVCard) 1 else 0)
        var done = 0
        for (f in formats) {
            val content = when (f) {
                ExportFormat.CSV -> Formatters.callsCsv(calls)
                ExportFormat.JSON -> Formatters.callsJson(calls)
                ExportFormat.XML -> Formatters.callsXml(calls)
                ExportFormat.HTML -> Formatters.callsHtml(calls)
            }
            writeText(callsDir, "calls.${f.ext}", mimeFor(f), content)
            onProgress(++done, total)
        }
        if (includeVCard) {
            val numbers = calls.mapNotNull { it.number }.distinct()
            writeVCards(callsDir, numbers, "contacts.vcf")
            onProgress(++done, total)
        }
        return summary(threads = 0, calls = calls.size)
    }

    fun exportThreads(
        treeUri: Uri,
        threads: List<Pair<SmsThread, List<Message>>>,
        formats: Set<ExportFormat>,
        includeMedia: Boolean,
        includeVCard: Boolean,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExportResult {
        reset()
        val base = root(treeUri)
        if (base == null) {
            warnings += "Could not open the selected folder."
            return summary(0, 0)
        }
        val cea = ensureDir(base, "cea")
        val smsRoot = cea?.let { ensureDir(it, "sms") }
        if (smsRoot == null) {
            warnings += "Could not create cea/sms folder."
            return summary(0, 0)
        }
        val total = threads.size
        var done = 0
        for ((thread, messages) in threads) {
            // Folder name stays the raw number so the number is preserved on disk.
            val folderName = sanitize(thread.displayAddress).ifBlank { "thread_${thread.threadId}" }
            val threadDir = ensureDir(smsRoot, folderName)
            if (threadDir == null) {
                warnings += "Could not create folder for $folderName."
                onProgress(++done, total)
                continue
            }
            for (f in formats) {
                val content = when (f) {
                    ExportFormat.CSV -> Formatters.messagesCsv(messages)
                    ExportFormat.JSON -> Formatters.messagesJson(thread, messages)
                    ExportFormat.XML -> Formatters.messagesXml(thread, messages)
                    ExportFormat.HTML -> Formatters.messagesHtml(thread, messages)
                }
                writeText(threadDir, "export.${f.ext}", mimeFor(f), content)
            }
            if (includeMedia) copyMedia(threadDir, messages)
            if (includeVCard) writeVCards(threadDir, thread.addresses, "contact.vcf")
            onProgress(++done, total)
        }
        return summary(threads = threads.size, calls = 0)
    }

    /** Writes a single .vcf containing the vCards of every matched number. */
    private fun writeVCards(dir: DocumentFile, numbers: List<String>, fileName: String) {
        val cards = numbers.mapNotNull { contacts.vCardFor(it) }
        if (cards.isEmpty()) return
        try {
            deleteIfExists(dir, fileName)
            val file = dir.createFile("text/vcard", fileName)
            if (file == null) {
                warnings += "Could not create $fileName."
                return
            }
            context.contentResolver.openOutputStream(file.uri)?.use { out ->
                cards.forEachIndexed { i, bytes ->
                    out.write(bytes)
                    // Ensure a separator between concatenated vCards.
                    if (i < cards.size - 1 && bytes.isNotEmpty() && bytes.last() != '\n'.code.toByte()) {
                        out.write('\n'.code)
                    }
                }
                vcardsWritten += cards.size
                filesWritten++
            } ?: run { warnings += "Could not write $fileName." }
        } catch (t: Throwable) {
            warnings += "$fileName failed: ${t.message}"
        }
    }

    // ---- helpers -----------------------------------------------------------

    private fun copyMedia(threadDir: DocumentFile, messages: List<Message>) {
        val media = messages.flatMap { it.parts }.filter { it.isMedia && it.fileName != null }
        if (media.isEmpty()) return
        val mediaDir = ensureDir(threadDir, "media") ?: run {
            warnings += "Could not create media folder for ${threadDir.name}."
            return
        }
        for (part in media) {
            val name = part.fileName ?: continue
            try {
                val input = smsRepo.openPart(part.id)
                if (input == null) {
                    warnings += "Attachment $name was unreadable."
                    continue
                }
                input.use { stream ->
                    deleteIfExists(mediaDir, name)
                    val file = mediaDir.createFile(part.contentType, name)
                    if (file == null) {
                        warnings += "Could not create attachment $name."
                        return@use
                    }
                    context.contentResolver.openOutputStream(file.uri)?.use { out ->
                        stream.copyTo(out)
                        mediaCopied++
                    } ?: run { warnings += "Could not write attachment $name." }
                }
            } catch (t: Throwable) {
                warnings += "Attachment $name failed: ${t.message}"
            }
        }
    }

    private fun writeText(dir: DocumentFile, name: String, mime: String, content: String) {
        try {
            deleteIfExists(dir, name)
            val file = dir.createFile(mime, name)
            if (file == null) {
                warnings += "Could not create $name."
                return
            }
            context.contentResolver.openOutputStream(file.uri)?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                filesWritten++
            } ?: run { warnings += "Could not write $name." }
        } catch (t: Throwable) {
            warnings += "$name failed: ${t.message}"
        }
    }

    private fun ensureDir(parent: DocumentFile, name: String): DocumentFile? {
        val existing = parent.findFile(name)
        if (existing != null && existing.isDirectory) return existing
        if (existing != null) existing.delete()
        return parent.createDirectory(name)
    }

    private fun deleteIfExists(dir: DocumentFile, name: String) {
        dir.findFile(name)?.delete()
    }

    private fun mimeFor(f: ExportFormat): String = when (f) {
        ExportFormat.CSV -> "text/csv"
        ExportFormat.JSON -> "application/json"
        ExportFormat.XML -> "text/xml"
        ExportFormat.HTML -> "text/html"
    }

    /** Make an address safe to use as a folder name while staying recognizable. */
    private fun sanitize(raw: String): String =
        raw.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_").take(80)

    private fun summary(threads: Int, calls: Int) = ExportResult(
        filesWritten = filesWritten,
        mediaCopied = mediaCopied,
        vcardsWritten = vcardsWritten,
        threadsExported = threads,
        callsExported = calls,
        warnings = warnings.toList(),
        rootLabel = "cea/",
    )
}
