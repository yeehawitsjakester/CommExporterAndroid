package com.yeehawitsjake.commexport.data

import android.content.Context
import android.provider.CallLog
import com.yeehawitsjake.commexport.model.CallEntry
import com.yeehawitsjake.commexport.model.SimInfo

/** Reads the system call log. Read-only; requires READ_CALL_LOG. */
class CallLogRepository(
    private val context: Context,
    private val contacts: ContactsRepository,
) {

    private val cr get() = context.contentResolver

    fun listCalls(startMs: Long?, endMs: Long?, sims: Map<Int, SimInfo>): List<CallEntry> {
        val selection = buildString {
            if (startMs != null) append("${CallLog.Calls.DATE}>=? ")
            if (startMs != null && endMs != null) append("AND ")
            if (endMs != null) append("${CallLog.Calls.DATE}<=? ")
        }.trim().ifEmpty { null }
        val args = buildList {
            if (startMs != null) add(startMs.toString())
            if (endMs != null) add(endMs.toString())
        }.toTypedArray().takeIf { it.isNotEmpty() }

        val out = ArrayList<CallEntry>()
        cr.query(
            CallLog.Calls.CONTENT_URI, null, selection, args,
            "${CallLog.Calls.DATE} DESC"
        )?.use { c ->
            val idIdx = c.getColumnIndex(CallLog.Calls._ID)
            val numIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
            val normIdx = c.getColumnIndex(CallLog.Calls.CACHED_NORMALIZED_NUMBER)
            val viaIdx = c.getColumnIndex(CallLog.Calls.VIA_NUMBER)
            val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
            val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
            val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
            val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
            val subIdx = c.getColumnIndex("subscription_id")
            val acctIdx = c.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
            val readIdx = c.getColumnIndex(CallLog.Calls.IS_READ)
            val isoIdx = c.getColumnIndex(CallLog.Calls.COUNTRY_ISO)
            val geoIdx = c.getColumnIndex(CallLog.Calls.GEOCODED_LOCATION)
            val featIdx = c.getColumnIndex(CallLog.Calls.FEATURES)
            val presIdx = c.getColumnIndex(CallLog.Calls.NUMBER_PRESENTATION)

            while (c.moveToNext()) {
                val type = if (typeIdx >= 0) c.getInt(typeIdx) else -1
                val duration = if (durIdx >= 0) c.getLong(durIdx) else 0L
                val features = if (featIdx >= 0) c.getInt(featIdx) else 0
                val subId = if (subIdx >= 0) c.getInt(subIdx) else -1
                val acct = if (acctIdx >= 0) c.getString(acctIdx) else null
                val simLabel = sims[subId]?.label()
                    ?: acct?.let { "Account $it" }
                val number = if (numIdx >= 0) c.getString(numIdx) else null
                val cachedName = (if (nameIdx >= 0) c.getString(nameIdx) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: contacts.nameFor(number) // fall back to live contact lookup; number kept
                out += CallEntry(
                    id = if (idIdx >= 0) c.getLong(idIdx) else 0L,
                    number = number,
                    normalizedNumber = if (normIdx >= 0) c.getString(normIdx) else null,
                    viaNumber = if (viaIdx >= 0) c.getString(viaIdx) else null,
                    cachedName = cachedName,
                    typeLabel = callTypeLabel(type),
                    date = if (dateIdx >= 0) c.getLong(dateIdx) else 0L,
                    durationSeconds = duration,
                    subscriptionId = subId,
                    phoneAccountId = acct,
                    simLabel = simLabel,
                    isRead = if (readIdx >= 0) c.getInt(readIdx) == 1 else null,
                    countryIso = if (isoIdx >= 0) c.getString(isoIdx) else null,
                    geocodedLocation = if (geoIdx >= 0) c.getString(geoIdx) else null,
                    featuresLabel = featuresLabel(features),
                    isVideo = features and CallLog.Calls.FEATURES_VIDEO != 0,
                    presentationLabel = presentationLabel(
                        if (presIdx >= 0) c.getInt(presIdx) else -1
                    ),
                    outcomeHint = outcomeHint(type, duration),
                )
            }
        }
        return out
    }

    private fun callTypeLabel(type: Int): String = when (type) {
        CallLog.Calls.INCOMING_TYPE -> "incoming"
        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
        CallLog.Calls.MISSED_TYPE -> "missed"
        CallLog.Calls.VOICEMAIL_TYPE -> "voicemail"
        CallLog.Calls.REJECTED_TYPE -> "rejected"
        CallLog.Calls.BLOCKED_TYPE -> "blocked"
        CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> "answered_externally"
        else -> "unknown"
    }

    private fun featuresLabel(features: Int): String {
        val parts = buildList {
            if (features and CallLog.Calls.FEATURES_VIDEO != 0) add("video")
            if (features and CallLog.Calls.FEATURES_HD_CALL != 0) add("hd")
            if (features and CallLog.Calls.FEATURES_WIFI != 0) add("wifi")
            if (features and CallLog.Calls.FEATURES_PULLED_EXTERNALLY != 0) add("pulled")
            if (features and CallLog.Calls.FEATURES_RTT != 0) add("rtt")
        }
        return if (parts.isEmpty()) "voice" else parts.joinToString("+")
    }

    private fun presentationLabel(p: Int): String = when (p) {
        CallLog.Calls.PRESENTATION_ALLOWED -> "allowed"
        CallLog.Calls.PRESENTATION_RESTRICTED -> "restricted"
        CallLog.Calls.PRESENTATION_UNKNOWN -> "unknown"
        CallLog.Calls.PRESENTATION_PAYPHONE -> "payphone"
        else -> "n/a"
    }

    /**
     * Best-effort outcome. The platform call log does not record a telephony
     * disconnect cause, so "normal vs. dropped" cannot be determined; we report
     * the nearest observable signal (type + whether the call connected).
     */
    private fun outcomeHint(type: Int, duration: Long): String = when (type) {
        CallLog.Calls.MISSED_TYPE -> "missed (not answered)"
        CallLog.Calls.REJECTED_TYPE -> "rejected"
        CallLog.Calls.BLOCKED_TYPE -> "blocked"
        CallLog.Calls.VOICEMAIL_TYPE -> "voicemail"
        else -> if (duration > 0) "connected (${duration}s)" else "not connected"
    }
}
