package com.yeehawitsjake.commexport.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yeehawitsjake.commexport.MainViewModel
import com.yeehawitsjake.commexport.UiState
import com.yeehawitsjake.commexport.model.ExportFormat
import com.yeehawitsjake.commexport.model.SmsThread
import com.yeehawitsjake.commexport.model.ThemeMode
import com.yeehawitsjake.commexport.ui.theme.dynamicColorSupported
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommExportApp(
    vm: MainViewModel,
    onPickFolder: () -> Unit,
    onRequestPermissions: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbar.showSnackbar(it)
            vm.clearStatus()
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("CommExport") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.AutoMirrored.Filled.Message, null) }, label = { Text("SMS") }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Call, null) }, label = { Text("Calls") }
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Settings") }
                )
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.busy) {
                val p = state.exportProgress
                if (p != null) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            when (tab) {
                0 -> SmsScreen(state, vm, onRequestPermissions, onPickFolder)
                1 -> CallsScreen(state, vm, onRequestPermissions, onPickFolder)
                else -> SettingsScreen(state, vm, onPickFolder)
            }
        }
    }
}

// ---------------------------------------------------------------------------
//  SMS
// ---------------------------------------------------------------------------

@Composable
private fun SmsScreen(
    state: UiState,
    vm: MainViewModel,
    onRequestPermissions: () -> Unit,
    onPickFolder: () -> Unit,
) {
    if (!state.hasSmsPerm) {
        PermissionGate("SMS access is needed to read your messages.", onRequestPermissions)
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { FolderBanner(state, onPickFolder) }
        item { FormatPicker(state, vm) }
        item { DateRangeRow(state, vm) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.selectAllThreads(true) }) { Text("Select all") }
                TextButton(onClick = { vm.selectAllThreads(false) }) { Text("Clear") }
                Spacer(Modifier.fillMaxWidth(0.1f))
                Text("${state.threads.size} conversations", fontWeight = FontWeight.Medium)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !state.busy && state.selectedThreadIds.isNotEmpty(),
                    onClick = { vm.runSmsExport(allThreads = false) }
                ) { Text("Export selected") }
                OutlinedButton(
                    enabled = !state.busy && state.threads.isNotEmpty(),
                    onClick = { vm.runSmsExport(allThreads = true) }
                ) { Text("Export all") }
            }
        }
        item { HorizontalDivider() }
        items(state.threads, key = { it.threadId }) { thread ->
            ThreadRow(thread, state.selectedThreadIds.contains(thread.threadId)) {
                vm.toggleThread(thread.threadId)
            }
        }
    }
}

@Composable
private fun ThreadRow(thread: SmsThread, checked: Boolean, onToggle: () -> Unit) {
    Card {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Column(Modifier.fillMaxWidth()) {
                Row {
                    Text(
                        thread.contactLabel ?: thread.displayAddress,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth(0.8f),
                    )
                    if (thread.archived) Text("archived", style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                }
                // Always show the raw number, even when a contact name is resolved.
                if (thread.contactLabel != null) {
                    Text(thread.displayAddress, style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                }
                thread.snippet?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                Text("${thread.messageCount} msgs · ${shortDate(thread.lastDate)}",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// ---------------------------------------------------------------------------
//  CALLS
// ---------------------------------------------------------------------------

@Composable
private fun CallsScreen(
    state: UiState,
    vm: MainViewModel,
    onRequestPermissions: () -> Unit,
    onPickFolder: () -> Unit,
) {
    if (!state.hasCallPerm) {
        PermissionGate("Call-log access is needed to read your calls.", onRequestPermissions)
        return
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FolderBanner(state, onPickFolder)
        FormatPicker(state, vm)
        DateRangeRow(state, vm)
        state.callCount?.let { Text("$it calls in current range", fontWeight = FontWeight.Medium) }
        Button(enabled = !state.busy, onClick = { vm.runCallExport() }) {
            Text("Export call log")
        }
        if (!state.hasPhonePerm) {
            Text(
                "Tip: grant phone permission to label calls with carrier/SIM instead of raw subscription ids.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            "Exports include number, contact, direction/type, timestamp, duration, SIM, " +
                "country, geocoded location, call features and a best-effort outcome hint.",
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        )
    }
}

// ---------------------------------------------------------------------------
//  SETTINGS
// ---------------------------------------------------------------------------

@Composable
private fun SettingsScreen(state: UiState, vm: MainViewModel, onPickFolder: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Export folder", fontWeight = FontWeight.SemiBold)
        Text(
            state.treeUri?.let { "Selected. Files go to <folder>/cea/…" }
                ?: "No folder chosen yet.",
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = onPickFolder) { Text("Choose export folder") }

        HorizontalDivider()
        Text("Theme", fontWeight = FontWeight.SemiBold)
        ThemeMode.entries.forEach { mode ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = state.themeMode == mode,
                    enabled = !state.dynamicColor,
                    onClick = { vm.setThemeMode(mode) },
                )
                Text(mode.label)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = state.dynamicColor,
                enabled = dynamicColorSupported,
                onCheckedChange = { vm.setDynamicColor(it) },
            )
            Text(
                if (dynamicColorSupported) "  Material You dynamic color (uses your wallpaper)"
                else "  Dynamic color needs Android 12+",
                Modifier.fillMaxWidth(),
            )
        }

        HorizontalDivider()
        Text("Export content", fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = state.includeMedia, onCheckedChange = { vm.setIncludeMedia(it) })
            Text("  Include MMS media attachments", Modifier.fillMaxWidth())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = state.includeVCard, onCheckedChange = { vm.setIncludeVCard(it) })
            Text("  Export matched contacts as vCard (.vcf)", Modifier.fillMaxWidth())
        }
        if (state.includeVCard && !state.hasContactsPerm) {
            Text(
                "Grant contacts access to resolve names and write vCards. Numbers are always " +
                    "kept regardless.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )
        }

        HorizontalDivider()
        Text(
            "CommExport is fully offline: no internet permission, no analytics. It only " +
                "reads your messages, call log and (optionally) contacts to write the files " +
                "you ask for.",
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        )
    }
}

// ---------------------------------------------------------------------------
//  Shared pieces
// ---------------------------------------------------------------------------

@Composable
private fun PermissionGate(message: String, onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(48.dp))
        Text(message)
        Button(onClick = onRequest) { Text("Grant permission") }
    }
}

@Composable
private fun FolderBanner(state: UiState, onPickFolder: () -> Unit) {
    if (state.treeUri == null) {
        Card {
            Column(Modifier.padding(12.dp)) {
                Text("No export folder selected.", fontWeight = FontWeight.Medium)
                TextButton(onClick = onPickFolder) { Text("Choose folder") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FormatPicker(state: UiState, vm: MainViewModel) {
    Column {
        Text("Formats", fontWeight = FontWeight.Medium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportFormat.entries.forEach { f ->
                FilterChip(
                    selected = state.formats.contains(f),
                    onClick = { vm.toggleFormat(f) },
                    label = { Text(f.label) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRangeRow(state: UiState, vm: MainViewModel) {
    var showStart by remember { mutableStateOf(false) }
    var showEnd by remember { mutableStateOf(false) }

    Column {
        Text("Date range (optional)", fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { showStart = true }) {
                Text(state.startMs?.let { "From ${shortDate(it)}" } ?: "From: any")
            }
            OutlinedButton(onClick = { showEnd = true }) {
                Text(state.endMs?.let { "To ${shortDate(it)}" } ?: "To: any")
            }
            if (state.startMs != null || state.endMs != null) {
                TextButton(onClick = { vm.setDateRange(null, null) }) { Text("Clear") }
            }
        }
    }

    if (showStart) {
        DatePickerPopup(
            initial = state.startMs,
            onDismiss = { showStart = false },
            onPick = { millis -> vm.setDateRange(startOfDay(millis), state.endMs); showStart = false },
        )
    }
    if (showEnd) {
        DatePickerPopup(
            initial = state.endMs,
            onDismiss = { showEnd = false },
            onPick = { millis -> vm.setDateRange(state.startMs, endOfDay(millis)); showEnd = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerPopup(initial: Long?, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val dpState = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = initial)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { dpState.selectedDateMillis?.let(onPick) ?: onDismiss() }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = dpState)
    }
}

private val shortFmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
private fun shortDate(ms: Long): String = if (ms <= 0) "—" else shortFmt.format(Date(ms))

// DatePicker returns UTC midnight; normalize to local day bounds.
private fun startOfDay(utcMidnight: Long): Long = utcMidnight
private fun endOfDay(utcMidnight: Long): Long = utcMidnight + 24L * 60 * 60 * 1000 - 1
