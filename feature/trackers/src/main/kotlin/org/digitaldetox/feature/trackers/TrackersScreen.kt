package org.digitaldetox.feature.trackers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.digitaldetox.domain.time.DurationCalculator
import org.digitaldetox.domain.usecase.OpResult
import org.digitaldetox.domain.usecase.RejectReason
import org.digitaldetox.domain.usecase.UndoToken
import org.digitaldetox.ui.DateTimePickerDialog
import org.digitaldetox.ui.Formats
import java.time.Instant

enum class PickerKind { START, RESET, CORRECT }

data class PickerTarget(val trackerId: String, val kind: PickerKind)

/** Ticks once per second only while composed and visible (NFR-003). */
@Composable
fun rememberNow(): Instant {
    val now by produceState(initialValue = Instant.now()) {
        while (true) {
            value = Instant.now()
            delay(1_000)
        }
    }
    return now
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: TrackersViewModel,
    notificationsEnabled: Boolean,
    onEnableNotifications: () -> Unit,
    onOpenTracker: (String) -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val now = rememberNow()
    val zone = remember { viewModel.zone() }

    var pickerTarget by remember { mutableStateOf<PickerTarget?>(null) }
    var correctionFor by remember { mutableStateOf<Pair<String, Instant>?>(null) }
    var overlapFor by remember { mutableStateOf<Pair<String, Instant>?>(null) }
    var undoToken by remember { mutableStateOf<UndoToken?>(null) }

    // FR-014: undo stays available for at least 10 seconds.
    LaunchedEffect(undoToken) {
        if (undoToken != null) {
            delay(10_000)
            undoToken = null
        }
    }

    fun onSuccess(result: OpResult, allowCorrectionOffer: Boolean) {
        when (result) {
            is OpResult.Success -> {
                undoToken = result.undo
                scope.launch { snackbarHostState.showSnackbar("Timer updated") }
            }
            is OpResult.Rejected -> when (result.reason) {
                RejectReason.FUTURE_TIME -> scope.launch { snackbarHostState.showSnackbar("Future times are not allowed. Choose now or a past time.") }
                RejectReason.OVERLAP_CONFIRMATION_REQUIRED -> scope.launch { snackbarHostState.showSnackbar("This correction overlaps stored history.") }
                RejectReason.NOT_A_RESET_USE_CORRECTION -> if (allowCorrectionOffer) {
                    scope.launch { snackbarHostState.showSnackbar("That time is before the timer start. You can correct the start time.") }
                } else {
                    scope.launch { snackbarHostState.showSnackbar("That time is not valid for this timer.") }
                }
                RejectReason.ALREADY_STARTED -> scope.launch { snackbarHostState.showSnackbar("This timer is already running.") }
                RejectReason.NOT_STARTED -> scope.launch { snackbarHostState.showSnackbar("This timer is not started.") }
                RejectReason.NOT_FOUND -> scope.launch { snackbarHostState.showSnackbar("Tracker not found.") }
            }
        }
    }

    fun launchOp(block: suspend () -> OpResult, allowCorrectionOffer: Boolean = false) {
        scope.launch { onSuccess(block(), allowCorrectionOffer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Digital Detox") },
                actions = {
                    IconButton(onClick = onOpenAchievements) { Icon(Icons.Default.Star, contentDescription = "Achievements") }
                    IconButton(onClick = onOpenReminders) { Icon(Icons.Default.Notifications, contentDescription = "Reminders") }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            undoToken?.let { token ->
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Timer updated", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            undoToken = null
                            scope.launch {
                                viewModel.undo(token)
                                snackbarHostState.showSnackbar("Undone")
                            }
                        }) { Text("Undo") }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!notificationsEnabled) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Notifications are off", fontWeight = FontWeight.Medium)
                            Text("Your timers work without notifications. Enable them in system settings to get encouraging reminders.")
                            TextButton(onClick = onEnableNotifications) { Text("Enable notifications") }
                        }
                    }
                }
            }
            state.groups.forEach { group ->
                item(key = "cat-${group.category.id}") {
                    Text(
                        text = group.category.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(group.rows, key = { it.tracker.id }) { row ->
                    TrackerCard(
                        row = row,
                        now = now,
                        zone = zone,
                        onClick = { onOpenTracker(row.tracker.id) },
                        onStartNow = { launchOp({ viewModel.start(row.tracker.id, viewModel.now()) }) },
                        onStartAt = { pickerTarget = PickerTarget(row.tracker.id, PickerKind.START) },
                        onResetNow = { launchOp({ viewModel.reset(row.tracker.id, viewModel.now()) }) },
                        onResetAt = { pickerTarget = PickerTarget(row.tracker.id, PickerKind.RESET) },
                        onStopNow = { launchOp({ viewModel.stopNow(row.tracker.id) }) },
                    )
                }
            }
        }
    }

    pickerTarget?.let { target ->
        DateTimePickerDialog(
            title = when (target.kind) {
                PickerKind.START -> "Start timer at"
                PickerKind.RESET -> "Reset at"
                PickerKind.CORRECT -> "Correct start time"
            },
            initial = viewModel.now(),
            zone = zone,
            onDismiss = { pickerTarget = null },
            onConfirm = { at ->
                pickerTarget = null
                scope.launch {
                    val result = when (target.kind) {
                        PickerKind.START -> viewModel.start(target.trackerId, at)
                        PickerKind.RESET -> viewModel.reset(target.trackerId, at)
                        PickerKind.CORRECT -> viewModel.correctStart(target.trackerId, at, confirmOverlapRemoval = false)
                    }
                    if (result is OpResult.Rejected && result.reason == RejectReason.NOT_A_RESET_USE_CORRECTION) {
                        correctionFor = target.trackerId to at
                    } else if (result is OpResult.Rejected && result.reason == RejectReason.OVERLAP_CONFIRMATION_REQUIRED) {
                        overlapFor = target.trackerId to at
                    } else {
                        onSuccess(result, allowCorrectionOffer = target.kind == PickerKind.RESET)
                    }
                }
            },
        )
    }

    correctionFor?.let { (trackerId, at) ->
        AlertDialog(
            onDismissRequest = { correctionFor = null },
            title = { Text("Time before start") },
            text = { Text("This time is before the current start, so it cannot be a reset. Do you want to correct the start time instead?") },
            confirmButton = {
                TextButton(onClick = {
                    correctionFor = null
                    scope.launch {
                        val result = viewModel.correctStart(trackerId, at, confirmOverlapRemoval = false)
                        if (result is OpResult.Rejected && result.reason == RejectReason.OVERLAP_CONFIRMATION_REQUIRED) {
                            overlapFor = trackerId to at
                        } else {
                            onSuccess(result, allowCorrectionOffer = false)
                        }
                    }
                }) { Text("Correct start time") }
            },
            dismissButton = { TextButton(onClick = { correctionFor = null }) { Text("Cancel") } },
        )
    }

    overlapFor?.let { (trackerId, at) ->
        AlertDialog(
            onDismissRequest = { overlapFor = null },
            title = { Text("Remove overlapping history?") },
            text = { Text("The new start time overlaps earlier streaks. If you continue, the overlapped part of your history is removed.") },
            confirmButton = {
                TextButton(onClick = {
                    overlapFor = null
                    launchOp({ viewModel.correctStart(trackerId, at, confirmOverlapRemoval = true) })
                }) { Text("Remove and correct") }
            },
            dismissButton = { TextButton(onClick = { overlapFor = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TrackerCard(
    row: TrackerRow,
    now: Instant,
    zone: java.time.ZoneId,
    onClick: () -> Unit,
    onStartNow: () -> Unit,
    onStartAt: () -> Unit,
    onResetNow: () -> Unit,
    onResetAt: () -> Unit,
    onStopNow: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), onClick = onClick) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.tracker.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (row.restartedAfterReset) {
                    Text("Restarted", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            val active = row.activeStreak
            if (active == null) {
                Text("Not started", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val parts = DurationCalculator.between(active.startUtc, now, zone)
                Text(DurationCalculator.format(parts), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Text("Started ${Formats.dateTime(active.startUtc, zone)}", style = MaterialTheme.typography.bodySmall)
            }
            if (row.activeStreak == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onStartNow, modifier = Modifier.heightIn(min = 48.dp)) { Text("Start now") }
                    OutlinedButton(onClick = onStartAt, modifier = Modifier.heightIn(min = 48.dp)) { Text("Start at…") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onResetNow, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reset now") }
                    OutlinedButton(onClick = onResetAt, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reset at…") }
                }
                TextButton(onClick = onStopNow, modifier = Modifier.heightIn(min = 48.dp)) { Text("Stop timer") }
            }
        }
    }
}
