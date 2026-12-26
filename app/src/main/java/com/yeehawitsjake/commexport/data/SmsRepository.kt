package com.yeehawitsjake.commexport.data

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony
import com.yeehawitsjake.commexport.model.Message
import com.yeehawitsjake.commexport.model.MmsPart
import com.yeehawitsjake.commexport.model.SmsThread
import java.io.InputStream

/**
 * Reads SMS + MMS from the system Telephony providers. Read-only; requires READ_SMS.
 */
class SmsRepository(
    private val context: Context,
    private val contacts: ContactsRepository,
) {

    private val cr get() = context.contentResolver

    // ---- Threads -----------------------------------------------------------

    private val conversationsUri: Uri =
        Uri.parse("content://mms-sms/conversations?simple=true")

    private val canonicalAddressesUri: Uri =
        Uri.parse("content://mms-sms/canonical-addresses")

    /** List all conversation threads, newest first. */
    fun listThreads(): List<SmsThread> {
        val addressMap = loadCanonicalAddresses()
        val out = ArrayList<SmsThread>()
        cr.query(conversationsUri, null, null, null, "date DESC")?.use { c ->
            val idIdx = c.getColumnIndex(Telephony.Threads._ID).orElse(c, "_id")
            val dateIdx = c.getColumnIndex(Telephony.Threads.DATE)
            val countIdx = c.getColumnIndex(Telephony.Threads.MESSAGE_COUNT)
            val recipIdx = c.getColumnIndex(Telephony.Threads.RECIPIENT_IDS)
            val snippetIdx = c.getColumnIndex(Telephony.Threads.SNIPPET)
            val archivedIdx = c.getColumnIndex("archived")
            while (c.moveToNext()) {
                val threadId = if (idIdx >= 0) c.getLong(idIdx) else continue
                val recipIds = if (recipIdx >= 0) c.getString(recipIdx).orEmpty() else ""
                val addresses = recipIds.split(" ")
                    .mapNotNull { it.trim().toLongOrNull() }
                    .mapNotNull { addressMap[it] }
                out += SmsThread(
                    threadId = threadId,
                    addresses = addresses,
                    messageCount = if (countIdx >= 0) c.getInt(countIdx) else 0,
                    snippet = if (snippetIdx >= 0) c.getString(snippetIdx) else null,
                    lastDate = if (dateIdx >= 0) c.getLong(dateIdx) else 0L,
                    archived = archivedIdx >= 0 && c.getInt(archivedIdx) == 1,
                    contactNames = addresses.map { contacts.nameFor(it) },
                )
            }
        }
        return out
    }

    private fun loadCanonicalAddresses(): Map<Long, String> {
        val map = HashMap<Long, String>()
        cr.query(canonicalAddressesUri, null, null, null, null)?.use { c ->
            val idIdx = c.getColumnIndex("_id")
            val addrIdx = c.getColumnIndex("address")
            while (c.moveToNext()) {
                if (idIdx >= 0 && addrIdx >= 0) {
                    map[c.getLong(idIdx)] = c.getString(addrIdx).orEmpty()
                }
            }
        }
        return map
    }

    // ---- Messages ----------------------------------------------------------

    /**
     * All messages (SMS + MMS) for a thread, sorted by date ascending, optionally
     * filtered to [startMs, endMs] (inclusive; use null for open-ended).
     */
    fun messagesForThread(threadId: Long, startMs: Long?, endMs: Long?): List<Message> {
        val list = ArrayList<Message>()
        list += readSms(threadId, startMs, endMs)
        list += readMms(threadId, startMs, endMs)
        list.sortBy { it.date }
        return list
    }

    private fun inRange(dateMs: Long, startMs: Long?, endMs: Long?): Boolean {
        if (startMs != null && dateMs < startMs) return false
        if (endMs != null && dateMs > endMs) return false
        return true
    }

    private fun readSms(threadId: Long, startMs: Long?, endMs: Long?): List<Message> {
        val out = ArrayList<Message>()
        cr.query(
            Telephony.Sms.CONTENT_URI, null,
            "${Telephony.Sms.THREAD_ID}=?", arrayOf(threadId.toString()),
            "${Telephony.Sms.DATE} ASC"
        )?.use { c ->
            val idIdx = c.getColumnIndex(Telephony.Sms._ID)
            val addrIdx = c.getColumnIndex(Telephony.Sms.ADDRESS)
            val dateIdx = c.getColumnIndex(Telephony.Sms.DATE)
            val dateSentIdx = c.getColumnIndex(Telephony.Sms.DATE_SENT)
            val bodyIdx = c.getColumnIndex(Telephony.Sms.BODY)
            val typeIdx = c.getColumnIndex(Telephony.Sms.TYPE)
            val readIdx = c.getColumnIndex(Telephony.Sms.READ)
            val seenIdx = c.getColumnIndex(Telephony.Sms.SEEN)
            val statusIdx = c.getColumnIndex(Telephony.Sms.STATUS)
            val subIdx = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)
            val scIdx = c.getColumnIndex(Telephony.Sms.SERVICE_CENTER)
            val protoIdx = c.getColumnIndex(Telephony.Sms.PROTOCOL)
            while (c.moveToNext()) {
                val date = if (dateIdx >= 0) c.getLong(dateIdx) else 0L
                if (!inRange(date, startMs, endMs)) continue
                val type = if (typeIdx >= 0) c.getInt(typeIdx) else 0
                val address = if (addrIdx >= 0) c.getString(addrIdx) else null
                val outgoing = type == Telephony.Sms.MESSAGE_TYPE_SENT ||
                    type == Telephony.Sms.MESSAGE_TYPE_OUTBOX ||
                    type == Telephony.Sms.MESSAGE_TYPE_QUEUED
                out += Message(
                    id = if (idIdx >= 0) c.getLong(idIdx) else 0L,
                    threadId = threadId,
                    isMms = false,
                    address = address,
                    contactName = contacts.nameFor(address),
                    fromNumber = if (outgoing) null else address,
                    toNumbers = if (outgoing) listOfNotNull(address) else emptyList(),
                    typeLabel = smsTypeLabel(type),
                    outgoing = outgoing,
                    date = date,
                    dateSent = if (dateSentIdx >= 0) c.getLong(dateSentIdx) else 0L,
                    body = if (bodyIdx >= 0) c.getString(bodyIdx) else null,
                    subject = null,
                    read = readIdx >= 0 && c.getInt(readIdx) == 1,
                    seen = seenIdx >= 0 && c.getInt(seenIdx) == 1,
                    subscriptionId = if (subIdx >= 0) c.getInt(subIdx) else -1,
                    serviceCenter = if (scIdx >= 0) c.getString(scIdx) else null,
                    status = if (statusIdx >= 0) c.getInt(statusIdx) else -1,
                    protocol = if (protoIdx >= 0) c.getInt(protoIdx) else null,
                    mmsMessageBox = null,
                    parts = emptyList(),
                )
            }
        }
        return out
    }

    private fun readMms(threadId: Long, startMs: Long?, endMs: Long?): List<Message> {
        val out = ArrayList<Message>()
        cr.query(
            Telephony.Mms.CONTENT_URI, null,
            "${Telephony.Mms.THREAD_ID}=?", arrayOf(threadId.toString()),
            "${Telephony.Mms.DATE} ASC"
        )?.use { c ->
            val idIdx = c.getColumnIndex(Telephony.Mms._ID)
            val dateIdx = c.getColumnIndex(Telephony.Mms.DATE)         // seconds
            val dateSentIdx = c.getColumnIndex(Telephony.Mms.DATE_SENT) // seconds
            val boxIdx = c.getColumnIndex(Telephony.Mms.MESSAGE_BOX)
            val subjIdx = c.getColumnIndex(Telephony.Mms.SUBJECT)
            val readIdx = c.getColumnIndex(Telephony.Mms.READ)
            val seenIdx = c.getColumnIndex(Telephony.Mms.SEEN)
            val statusIdx = c.getColumnIndex(Telephony.Mms.STATUS)
            val subIdx = c.getColumnIndex(Telephony.Mms.SUBSCRIPTION_ID)
            while (c.moveToNext()) {
                val mmsId = if (idIdx >= 0) c.getLong(idIdx) else continue
                val dateMs = (if (dateIdx >= 0) c.getLong(dateIdx) else 0L) * 1000L
                if (!inRange(dateMs, startMs, endMs)) continue
                val box = if (boxIdx >= 0) c.getInt(boxIdx) else 0
                val outgoing = box == Telephony.Mms.MESSAGE_BOX_SENT ||
                    box == Telephony.Mms.MESSAGE_BOX_OUTBOX
                val addrs = readMmsAddresses(mmsId)
                val primaryAddress = addrs.from ?: addrs.to.firstOrNull()
                val parts = readMmsParts(mmsId)
                val textBody = parts.filter { !it.isMedia && !it.text.isNullOrEmpty() }
                    .joinToString("\n") { it.text!! }
                    .takeIf { it.isNotEmpty() }
                out += Message(
                    id = mmsId,
                    threadId = threadId,
                    isMms = true,
                    address = primaryAddress,
                    contactName = contacts.nameFor(primaryAddress),
                    fromNumber = addrs.from,
                    toNumbers = addrs.to,
                    typeLabel = mmsBoxLabel(box),
                    outgoing = outgoing,
                    date = dateMs,
                    dateSent = (if (dateSentIdx >= 0) c.getLong(dateSentIdx) else 0L) * 1000L,
                    body = textBody,
                    subject = if (subjIdx >= 0) c.getString(subjIdx) else null,
                    read = readIdx >= 0 && c.getInt(readIdx) == 1,
                    seen = seenIdx >= 0 && c.getInt(seenIdx) == 1,
                    subscriptionId = if (subIdx >= 0) c.getInt(subIdx) else -1,
                    serviceCenter = null,
                    status = if (statusIdx >= 0) c.getInt(statusIdx) else -1,
                    protocol = null,
                    mmsMessageBox = box,
                    parts = parts,
                )
            }
        }
        return out
    }

    private data class MmsAddresses(val from: String?, val to: List<String>)

    private fun readMmsAddresses(mmsId: Long): MmsAddresses {
        var from: String? = null
        val to = ArrayList<String>()
        val uri = Uri.parse("content://mms/$mmsId/addr")
        cr.query(uri, arrayOf("address", "type"), null, null, null)?.use { c ->
            val addrIdx = c.getColumnIndex("address")
            val typeIdx = c.getColumnIndex("type")
            while (c.moveToNext()) {
                val addr = if (addrIdx >= 0) c.getString(addrIdx) else null
                val type = if (typeIdx >= 0) c.getInt(typeIdx) else -1
                if (addr.isNullOrBlank() || addr == "insert-address-token") continue
                when (type) {
                    PDU_FROM -> from = addr
                    PDU_TO, PDU_CC -> to += addr
                }
            }
        }
        return MmsAddresses(from, to)
    }

    /** Reads MMS parts. Media file names are assigned here for on-disk export. */
    private fun readMmsParts(mmsId: Long): List<MmsPart> {
        val out = ArrayList<MmsPart>()
        val uri = Uri.parse("content://mms/part")
        cr.query(uri, null, "mid=?", arrayOf(mmsId.toString()), null)?.use { c ->
            val idIdx = c.getColumnIndex("_id")
            val ctIdx = c.getColumnIndex("ct")
            val nameIdx = c.getColumnIndex("name")
            val fnIdx = c.getColumnIndex("fn")
            val clIdx = c.getColumnIndex("cl")
            val textIdx = c.getColumnIndex("text")
            while (c.moveToNext()) {
                val partId = if (idIdx >= 0) c.getLong(idIdx) else continue
                val ct = (if (ctIdx >= 0) c.getString(ctIdx) else null).orEmpty()
                if (ct == "application/smil") continue // layout metadata, not content
                val isText = ct.startsWith("text/")
                val suggested = sequenceOf(
                    fnIdx.takeIf { it >= 0 }?.let { c.getString(it) },
                    nameIdx.takeIf { it >= 0 }?.let { c.getString(it) },
                    clIdx.takeIf { it >= 0 }?.let { c.getString(it) },
                ).firstOrNull { !it.isNullOrBlank() }
                out += if (isText) {
                    MmsPart(
                        id = partId,
                        contentType = ct,
                        name = suggested,
                        text = if (textIdx >= 0) c.getString(textIdx) else null,
                        fileName = null,
                        isMedia = false,
                    )
                } else {
                    MmsPart(
                        id = partId,
                        contentType = ct,
                        name = suggested,
                        text = null,
                        fileName = mediaFileName(partId, ct, suggested),
                        isMedia = true,
                    )
                }
            }
        }
        return out
    }

    /** Opens the raw bytes of a media part for copying into the export media folder. */
    fun openPart(partId: Long): InputStream? =
        cr.openInputStream(Uri.parse("content://mms/part/$partId"))

    private fun mediaFileName(partId: Long, contentType: String, suggested: String?): String {
        val safe = suggested?.substringAfterLast('/')?.trim()?.takeIf { it.isNotBlank() }
        if (safe != null) return "${partId}_$safe"
        val ext = when {
            contentType.contains("jpeg") -> "jpg"
            contentType.contains("jpg") -> "jpg"
            contentType.contains("png") -> "png"
            contentType.contains("gif") -> "gif"
            contentType.contains("webp") -> "webp"
            contentType.contains("3gpp") -> "3gp"
            contentType.contains("mp4") -> "mp4"
            contentType.contains("amr") -> "amr"
            contentType.contains("mpeg") -> "mp3"
            contentType.contains("ogg") -> "ogg"
            contentType.contains("vcard") || contentType.contains("vcf") -> "vcf"
            else -> "bin"
        }
        return "part_$partId.$ext"
    }

    private fun smsTypeLabel(type: Int): String = when (type) {
        Telephony.Sms.MESSAGE_TYPE_INBOX -> "inbox"
        Telephony.Sms.MESSAGE_TYPE_SENT -> "sent"
        Telephony.Sms.MESSAGE_TYPE_DRAFT -> "draft"
        Telephony.Sms.MESSAGE_TYPE_OUTBOX -> "outbox"
        Telephony.Sms.MESSAGE_TYPE_FAILED -> "failed"
        Telephony.Sms.MESSAGE_TYPE_QUEUED -> "queued"
        else -> "unknown"
    }

    private fun mmsBoxLabel(box: Int): String = when (box) {
        Telephony.Mms.MESSAGE_BOX_INBOX -> "inbox"
        Telephony.Mms.MESSAGE_BOX_SENT -> "sent"
        Telephony.Mms.MESSAGE_BOX_DRAFTS -> "draft"
        Telephony.Mms.MESSAGE_BOX_OUTBOX -> "outbox"
        else -> "unknown"
    }

    private fun Int.orElse(c: Cursor, altName: String): Int =
        if (this >= 0) this else c.getColumnIndex(altName)

    companion object {
        private const val PDU_FROM = 137
        private const val PDU_TO = 151
        private const val PDU_CC = 130
    }
}
