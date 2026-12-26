package com.yeehawitsjake.commexport.export

import com.yeehawitsjake.commexport.model.CallEntry
import com.yeehawitsjake.commexport.model.Message
import com.yeehawitsjake.commexport.model.SmsThread
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Pure string formatters for every supported output format. No Android
 * dependencies here so the logic stays simple and testable.
 */
object Formatters {

    private val fmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

    fun ts(epochMs: Long): String =
        if (epochMs <= 0) "" else fmt.format(Instant.ofEpochMilli(epochMs))

    // ---- escaping helpers --------------------------------------------------

    fun csv(value: Any?): String {
        val s = value?.toString() ?: ""
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
    }

    fun xml(value: Any?): String {
        val s = value?.toString() ?: ""
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;")
    }

    fun html(value: Any?): String {
        val s = value?.toString() ?: ""
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun jsonStr(value: Any?): String {
        if (value == null) return "null"
        if (value is Boolean || value is Number) return value.toString()
        val s = value.toString()
        val sb = StringBuilder("\"")
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        return sb.append("\"").toString()
    }

    private fun jsonObject(indent: String, fields: List<Pair<String, Any?>>): String {
        val inner = fields.joinToString(",\n") { (k, v) ->
            val rendered = when (v) {
                is JsonRaw -> v.raw
                else -> jsonStr(v)
            }
            "$indent  ${jsonStr(k)}: $rendered"
        }
        return "{\n$inner\n$indent}"
    }

    /** Wrapper so a field value can be emitted as pre-rendered JSON (arrays/objects). */
    private class JsonRaw(val raw: String)

    // ========================================================================
    //  CALLS
    // ========================================================================

    private val callColumns = listOf(
        "id", "number", "normalized_number", "via_number", "contact_name",
        "type", "outcome_hint", "timestamp", "timestamp_epoch_ms",
        "duration_seconds", "subscription_id", "phone_account_id", "sim",
        "is_read", "country_iso", "geocoded_location", "features", "is_video",
        "number_presentation"
    )

    private fun callRow(e: CallEntry): List<Any?> = listOf(
        e.id, e.number, e.normalizedNumber, e.viaNumber, e.cachedName,
        e.typeLabel, e.outcomeHint, ts(e.date), e.date,
        e.durationSeconds, e.subscriptionId, e.phoneAccountId, e.simLabel,
        e.isRead, e.countryIso, e.geocodedLocation, e.featuresLabel, e.isVideo,
        e.presentationLabel
    )

    fun callsCsv(calls: List<CallEntry>): String = buildString {
        appendLine(callColumns.joinToString(",") { csv(it) })
        for (e in calls) appendLine(callRow(e).joinToString(",") { csv(it) })
    }

    fun callsJson(calls: List<CallEntry>): String = buildString {
        append("[\n")
        append(calls.joinToString(",\n") { e ->
            jsonObject("  ", callColumns.zip(callRow(e)))
        })
        append("\n]\n")
    }

    fun callsXml(calls: List<CallEntry>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<calls count=\"${calls.size}\">\n")
        for (e in calls) {
            append("  <call>\n")
            callColumns.zip(callRow(e)).forEach { (k, v) ->
                append("    <$k>${xml(v)}</$k>\n")
            }
            append("  </call>\n")
        }
        append("</calls>\n")
    }

    fun callsHtml(calls: List<CallEntry>): String = buildString {
        append(htmlHead("Call log export"))
        append("<h1>Call log</h1>\n")
        append("<p class=\"meta\">${calls.size} calls · exported ${ts(System.currentTimeMillis())}</p>\n")
        append("<p class=\"note\">Note: Android's call log does not record a true disconnect cause; the \"outcome\" column is a best-effort hint derived from call type and duration.</p>\n")
        append("<table>\n<thead><tr>")
        callColumns.forEach { append("<th>${html(it)}</th>") }
        append("</tr></thead>\n<tbody>\n")
        for (e in calls) {
            append("<tr>")
            callRow(e).forEach { append("<td>${html(it)}</td>") }
            append("</tr>\n")
        }
        append("</tbody>\n</table>\n")
        append(htmlFoot())
    }

    // ========================================================================
    //  MESSAGES (one thread)
    // ========================================================================

    private val msgColumns = listOf(
        "id", "kind", "direction", "type", "address", "contact_name",
        "from_number", "to_numbers",
        "timestamp", "timestamp_epoch_ms", "date_sent", "subject", "body",
        "read", "seen", "subscription_id", "service_center", "status", "protocol",
        "attachments"
    )

    private fun attachmentNames(m: Message): String =
        m.parts.filter { it.isMedia }.mapNotNull { it.fileName }.joinToString("; ")

    private fun msgRow(m: Message): List<Any?> = listOf(
        m.id,
        if (m.isMms) "mms" else "sms",
        if (m.outgoing) "outgoing" else "incoming",
        m.typeLabel,
        m.address,
        m.contactName,
        m.fromNumber,
        m.toNumbers.joinToString("; "),
        ts(m.date),
        m.date,
        ts(m.dateSent),
        m.subject,
        m.body,
        m.read,
        m.seen,
        m.subscriptionId,
        m.serviceCenter,
        m.status,
        m.protocol,
        attachmentNames(m)
    )

    fun messagesCsv(messages: List<Message>): String = buildString {
        appendLine(msgColumns.joinToString(",") { csv(it) })
        for (m in messages) appendLine(msgRow(m).joinToString(",") { csv(it) })
    }

    fun messagesJson(thread: SmsThread, messages: List<Message>): String = buildString {
        append("{\n")
        append("  \"thread_id\": ${thread.threadId},\n")
        append("  \"addresses\": [${thread.addresses.joinToString(", ") { jsonStr(it) }}],\n")
        append("  \"contact_names\": [${thread.contactNames.joinToString(", ") { jsonStr(it) }}],\n")
        append("  \"archived\": ${thread.archived},\n")
        append("  \"message_count\": ${messages.size},\n")
        append("  \"messages\": [\n")
        append(messages.joinToString(",\n") { m ->
            val base = msgColumns.zip(msgRow(m)).toMutableList()
            // attachments as a structured array in addition to the flat column
            val atts = m.parts.filter { it.isMedia }.joinToString(", ") { p ->
                "{ ${jsonStr("file")}: ${jsonStr(p.fileName)}, " +
                    "${jsonStr("content_type")}: ${jsonStr(p.contentType)} }"
            }
            base.add("attachment_details" to JsonRaw("[$atts]"))
            jsonObject("    ", base)
        })
        append("\n  ]\n}\n")
    }

    fun messagesXml(thread: SmsThread, messages: List<Message>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<thread id=\"${thread.threadId}\" archived=\"${thread.archived}\" ")
        append("addresses=\"${xml(thread.addresses.joinToString("; "))}\" ")
        append("contacts=\"${xml(thread.contactLabel ?: "")}\" ")
        append("count=\"${messages.size}\">\n")
        for (m in messages) {
            append("  <message>\n")
            msgColumns.zip(msgRow(m)).forEach { (k, v) ->
                append("    <$k>${xml(v)}</$k>\n")
            }
            if (m.parts.any { it.isMedia }) {
                append("    <attachment_files>\n")
                m.parts.filter { it.isMedia }.forEach { p ->
                    append("      <file content_type=\"${xml(p.contentType)}\">${xml(p.fileName)}</file>\n")
                }
                append("    </attachment_files>\n")
            }
            append("  </message>\n")
        }
        append("</thread>\n")
    }

    /** Chat-style HTML. Media is referenced relative to the thread folder (media/<file>). */
    fun messagesHtml(thread: SmsThread, messages: List<Message>): String = buildString {
        append(htmlHead("Conversation · ${thread.title}", chat = true))
        append("<h1>${html(thread.title)}</h1>\n")
        append("<p class=\"meta\">${messages.size} messages")
        if (thread.archived) append(" · archived")
        append(" · exported ${ts(System.currentTimeMillis())}</p>\n")
        append("<div class=\"chat\">\n")
        for (m in messages) {
            val side = if (m.outgoing) "out" else "in"
            append("<div class=\"bubble $side\">\n")
            if (!m.subject.isNullOrBlank()) {
                append("<div class=\"subject\">${html(m.subject)}</div>\n")
            }
            if (!m.body.isNullOrBlank()) {
                append("<div class=\"body\">${html(m.body).replace("\n", "<br>")}</div>\n")
            }
            m.parts.filter { it.isMedia }.forEach { p ->
                val rel = "media/${p.fileName}"
                append(
                    if (p.contentType.startsWith("image/")) {
                        "<div class=\"att\"><img src=\"${html(rel)}\" alt=\"${html(p.fileName)}\"></div>\n"
                    } else {
                        "<div class=\"att\"><a href=\"${html(rel)}\">📎 ${html(p.fileName)} (${html(p.contentType)})</a></div>\n"
                    }
                )
            }
            append("<div class=\"info\">")
            append(html(if (m.isMms) "MMS" else "SMS"))
            append(" · ${html(m.typeLabel)} · ${html(ts(m.date))}")
            if (m.subscriptionId >= 0) append(" · sub ${m.subscriptionId}")
            append("</div>\n")
            append("</div>\n")
        }
        append("</div>\n")
        append(htmlFoot())
    }

    // ---- shared HTML chrome ------------------------------------------------

    private fun htmlHead(title: String, chat: Boolean = false): String = buildString {
        append("<!DOCTYPE html>\n<html lang=\"en\"><head>\n")
        append("<meta charset=\"UTF-8\">\n")
        append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
        append("<title>${html(title)}</title>\n<style>\n")
        append(
            """
            :root { color-scheme: light dark; }
            * { box-sizing: border-box; }
            body { font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
                   margin: 0; padding: 1.5rem; background: #fff; color: #111; }
            @media (prefers-color-scheme: dark) {
                body { background: #000; color: #e8e8e8; }
                table, th, td { border-color: #333 !important; }
                th { background: #0d47a1 !important; }
                .bubble.in { background: #141414; }
                .bubble.out { background: #0d47a1; }
                .note { background: #1a1a00; color: #e8e8c0; }
            }
            h1 { color: #1565c0; font-size: 1.4rem; margin: 0 0 .25rem; }
            .meta { color: #888; font-size: .85rem; margin: 0 0 1rem; }
            .note { background: #fff8e1; border-left: 4px solid #f9a825;
                    padding: .5rem .75rem; font-size: .85rem; margin: 0 0 1rem; }
            table { border-collapse: collapse; width: 100%; font-size: .82rem; }
            th, td { border: 1px solid #ddd; padding: .35rem .5rem; text-align: left;
                     vertical-align: top; word-break: break-word; }
            th { background: #1565c0; color: #fff; position: sticky; top: 0; }
            tr:nth-child(even) td { background: rgba(127,127,127,.06); }
            """.trimIndent()
        )
        if (chat) append(
            "\n" + """
            .chat { display: flex; flex-direction: column; gap: .5rem; max-width: 640px; }
            .bubble { max-width: 80%; padding: .5rem .75rem; border-radius: 14px;
                      font-size: .95rem; }
            .bubble.in { align-self: flex-start; background: #eceff1; }
            .bubble.out { align-self: flex-end; background: #1976d2; color: #fff; }
            .bubble .subject { font-weight: 600; margin-bottom: .25rem; }
            .bubble .info { font-size: .7rem; opacity: .7; margin-top: .3rem; }
            .att img { max-width: 100%; border-radius: 8px; margin-top: .4rem; }
            .att a { color: inherit; }
            """.trimIndent()
        )
        append("\n</style>\n</head>\n<body>\n")
    }

    private fun htmlFoot(): String =
        "<p class=\"meta\">Generated locally by CommExport. No data left this device.</p>\n</body></html>\n"
}
