package com.yeehawitsjake.commexport.model

/** Output file formats the user can request. */
enum class ExportFormat(val label: String, val ext: String) {
    CSV("CSV", "csv"),
    JSON("JSON", "json"),
    XML("XML", "xml"),
    HTML("HTML", "html"),
}

/** Theme choices. Dark = OLED true black. */
enum class ThemeMode(val label: String) {
    SYSTEM("Follow system"),
    LIGHT("Light (blue / white)"),
    DARK("Dark (OLED black)"),
}

/** Info about one SIM / subscription, resolved from SubscriptionManager when permitted. */
data class SimInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val carrierName: String?,
    val displayName: String?,
    val number: String?,
) {
    fun label(): String {
        val parts = buildList {
            add("SIM ${slotIndex + 1}")
            carrierName?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        return parts.joinToString(" · ")
    }
}

/** A conversation thread as surfaced by the mms-sms conversations provider. */
data class SmsThread(
    val threadId: Long,
    val addresses: List<String>,
    val messageCount: Int,
    val snippet: String?,
    val lastDate: Long,
    val archived: Boolean,
    /** Resolved contact name(s), aligned by index with [addresses]; null when unmatched. */
    val contactNames: List<String?> = emptyList(),
) {
    /** Raw address(es), always kept verbatim. */
    val displayAddress: String
        get() = if (addresses.isEmpty()) "(unknown)" else addresses.joinToString(", ")

    /** Contact name(s) if any were resolved, else null. */
    val contactLabel: String?
        get() = contactNames.filterNotNull().distinct().takeIf { it.isNotEmpty() }?.joinToString(", ")

    /** "Name (number)" when resolved, otherwise just the number(s). */
    val title: String
        get() = contactLabel?.let { "$it ($displayAddress)" } ?: displayAddress
}

/** A single MMS part: either inline text or a media/file attachment. */
data class MmsPart(
    val id: Long,
    val contentType: String,
    val name: String?,
    val text: String?,
    /** On-disk file name used when the part is a media attachment. */
    val fileName: String?,
    val isMedia: Boolean,
)

/** A unified SMS or MMS message. */
data class Message(
    val id: Long,
    val threadId: Long,
    val isMms: Boolean,
    val address: String?,
    /** Resolved contact name for [address]; the number itself is always kept. */
    val contactName: String?,
    val fromNumber: String?,
    val toNumbers: List<String>,
    val typeLabel: String,
    val outgoing: Boolean,
    val date: Long,
    val dateSent: Long,
    val body: String?,
    val subject: String?,
    val read: Boolean,
    val seen: Boolean,
    val subscriptionId: Int,
    val serviceCenter: String?,
    val status: Int,
    val protocol: Int?,
    val mmsMessageBox: Int?,
    val parts: List<MmsPart>,
)

/** A single call-log entry with all metadata the public API exposes. */
data class CallEntry(
    val id: Long,
    val number: String?,
    val normalizedNumber: String?,
    val viaNumber: String?,
    val cachedName: String?,
    val typeLabel: String,
    val date: Long,
    val durationSeconds: Long,
    val subscriptionId: Int,
    val phoneAccountId: String?,
    val simLabel: String?,
    val isRead: Boolean?,
    val countryIso: String?,
    val geocodedLocation: String?,
    val featuresLabel: String,
    val isVideo: Boolean,
    val presentationLabel: String,
    /**
     * Best-effort outcome. Android's public CallLog API does NOT expose a true
     * telephony disconnect cause (normal vs. dropped), so this is derived from
     * the call type and duration.
     */
    val outcomeHint: String,
)
