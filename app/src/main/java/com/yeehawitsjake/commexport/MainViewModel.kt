package com.yeehawitsjake.commexport

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yeehawitsjake.commexport.data.CallLogRepository
import com.yeehawitsjake.commexport.data.ContactsRepository
import com.yeehawitsjake.commexport.data.Prefs
import com.yeehawitsjake.commexport.data.SimRepository
import com.yeehawitsjake.commexport.data.SmsRepository
import com.yeehawitsjake.commexport.export.ExportManager
import com.yeehawitsjake.commexport.export.ExportResult
import com.yeehawitsjake.commexport.model.CallEntry
import com.yeehawitsjake.commexport.model.ExportFormat
import com.yeehawitsjake.commexport.model.Message
import com.yeehawitsjake.commexport.model.SmsThread
import com.yeehawitsjake.commexport.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiState(
    val hasSmsPerm: Boolean = false,
    val hasCallPerm: Boolean = false,
    val hasPhonePerm: Boolean = false,
    val hasContactsPerm: Boolean = false,
    val treeUri: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val includeMedia: Boolean = true,
    val includeVCard: Boolean = true,
    val threads: List<SmsThread> = emptyList(),
    val selectedThreadIds: Set<Long> = emptySet(),
    val formats: Set<ExportFormat> = setOf(ExportFormat.JSON),
    val startMs: Long? = null,
    val endMs: Long? = null,
    val callCount: Int? = null,
    val busy: Boolean = false,
    /** 0f..1f when a determinate export is running; null = indeterminate/none. */
    val exportProgress: Float? = null,
    val lastResult: ExportResult? = null,
    val statusMessage: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = Prefs(app)
    private val contactsRepo = ContactsRepository(app)
    private val smsRepo = SmsRepository(app, contactsRepo)
    private val callRepo = CallLogRepository(app, contactsRepo)
    private val simRepo = SimRepository(app)
    private val exporter = ExportManager(app, smsRepo, contactsRepo)

    private val _state = MutableStateFlow(
        UiState(
            treeUri = prefs.treeUri,
            themeMode = prefs.themeMode,
            dynamicColor = prefs.dynamicColor,
            includeMedia = prefs.includeMedia,
            includeVCard = prefs.includeVCard,
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    // ---- permissions / folder ----------------------------------------------

    fun updatePermissions(sms: Boolean, call: Boolean, phone: Boolean, contacts: Boolean) {
        val prev = _state.value
        _state.update {
            it.copy(
                hasSmsPerm = sms, hasCallPerm = call,
                hasPhonePerm = phone, hasContactsPerm = contacts,
            )
        }
        // Re-read when access newly appears (contacts changes resolved names too).
        if (sms && (!prev.hasSmsPerm || contacts != prev.hasContactsPerm)) refreshThreads()
        if (call && (!prev.hasCallPerm || contacts != prev.hasContactsPerm)) refreshCallCount()
    }

    fun setTreeUri(uri: Uri?) {
        prefs.treeUri = uri?.toString()
        _state.update { it.copy(treeUri = uri?.toString()) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setIncludeMedia(value: Boolean) {
        prefs.includeMedia = value
        _state.update { it.copy(includeMedia = value) }
    }

    fun setIncludeVCard(value: Boolean) {
        prefs.includeVCard = value
        _state.update { it.copy(includeVCard = value) }
    }

    fun setDynamicColor(value: Boolean) {
        prefs.dynamicColor = value
        _state.update { it.copy(dynamicColor = value) }
    }

    // ---- selection / options ------------------------------------------------

    fun toggleThread(id: Long) = _state.update {
        val sel = it.selectedThreadIds.toMutableSet()
        if (!sel.add(id)) sel.remove(id)
        it.copy(selectedThreadIds = sel)
    }

    fun selectAllThreads(select: Boolean) = _state.update {
        it.copy(selectedThreadIds = if (select) it.threads.map { t -> t.threadId }.toSet() else emptySet())
    }

    fun toggleFormat(f: ExportFormat) = _state.update {
        val set = it.formats.toMutableSet()
        if (!set.add(f)) set.remove(f)
        it.copy(formats = set)
    }

    fun setDateRange(start: Long?, end: Long?) =
        _state.update { it.copy(startMs = start, endMs = end) }

    fun clearStatus() = _state.update { it.copy(statusMessage = null, lastResult = null) }

    // ---- data loads ----------------------------------------------------------

    fun refreshThreads() {
        viewModelScope.launch {
            val threads = withContext(Dispatchers.IO) {
                runCatching { smsRepo.listThreads() }.getOrDefault(emptyList())
            }
            _state.update { it.copy(threads = threads) }
        }
    }

    private fun refreshCallCount() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    callRepo.listCalls(_state.value.startMs, _state.value.endMs, simRepo.load()).size
                }.getOrDefault(0)
            }
            _state.update { it.copy(callCount = count) }
        }
    }

    // ---- exports --------------------------------------------------------------

    fun runSmsExport(allThreads: Boolean) {
        val s = _state.value
        val uri = s.treeUri?.let(Uri::parse) ?: run {
            setStatus("Pick an export folder first (Settings).")
            return
        }
        if (s.formats.isEmpty()) { setStatus("Select at least one format."); return }
        val targetIds = if (allThreads) s.threads.map { it.threadId }
        else s.selectedThreadIds.toList()
        if (targetIds.isEmpty()) { setStatus("No conversations selected."); return }

        _state.update { it.copy(busy = true, exportProgress = 0f) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val bundles = targetIds.mapNotNull { id ->
                    val thread = s.threads.firstOrNull { it.threadId == id } ?: return@mapNotNull null
                    val msgs: List<Message> = smsRepo.messagesForThread(id, s.startMs, s.endMs)
                    thread to msgs
                }
                exporter.exportThreads(uri, bundles, s.formats, s.includeMedia, s.includeVCard) { done, total ->
                    _state.update { it.copy(exportProgress = if (total > 0) done.toFloat() / total else null) }
                }
            }
            _state.update {
                it.copy(
                    busy = false,
                    exportProgress = null,
                    lastResult = result,
                    statusMessage = "Exported ${result.threadsExported} conversation(s): " +
                        "${result.filesWritten} file(s), ${result.mediaCopied} attachment(s)" +
                        (if (result.vcardsWritten > 0) ", ${result.vcardsWritten} vCard(s)" else "") + ".",
                )
            }
        }
    }

    fun runCallExport() {
        val s = _state.value
        val uri = s.treeUri?.let(Uri::parse) ?: run {
            setStatus("Pick an export folder first (Settings).")
            return
        }
        if (s.formats.isEmpty()) { setStatus("Select at least one format."); return }

        _state.update { it.copy(busy = true, exportProgress = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val sims = simRepo.load()
                val calls: List<CallEntry> = callRepo.listCalls(s.startMs, s.endMs, sims)
                exporter.exportCalls(uri, calls, s.formats, s.includeVCard) { done, total ->
                    _state.update { it.copy(exportProgress = if (total > 0) done.toFloat() / total else null) }
                }
            }
            _state.update {
                it.copy(
                    busy = false,
                    exportProgress = null,
                    lastResult = result,
                    statusMessage = "Exported ${result.callsExported} call(s): " +
                        "${result.filesWritten} file(s)" +
                        (if (result.vcardsWritten > 0) ", ${result.vcardsWritten} vCard(s)" else "") + ".",
                )
            }
        }
    }

    private fun setStatus(msg: String) = _state.update { it.copy(statusMessage = msg) }
}
