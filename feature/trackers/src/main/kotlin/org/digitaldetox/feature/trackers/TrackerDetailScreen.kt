package org.digitaldetox.feature.trackers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.time.DurationCalculator
import org.digitaldetox.domain.usecase.OpResult
import org.digitaldetox.domain.usecase.RejectReason
import org.digitaldetox.domain.usecase.UndoToken
import org.digitaldetox.ui.DateTimePickerDialog
import org.digitaldetox.ui.Formats
import java.time.Duration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerDetailScreen(
    viewModel: TrackersViewModel,
    trackerId: String,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snacks = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    val zone = remember { viewModel.zone() }
    var picker by remember { mutableStateOf<PickerKind?>(null) }
    var overlapAt by remember { mutableStateOf<java.time.Instant?>(null) }
    var undoToken by remember { mutableStateOf<UndoToken?>(null) }
    LaunchedEffect(undoToken) {
        if (undoToken != null) {
            delay(10_000)
            undoToken = null
        }
    }

    val row = state.groups.flatMap { it.rows }.firstOrNull { it.tracker.id == trackerId }
    // Past streaks are observed through the repository-backed state: rebuild from active + completed count is not enough,
    // so detail uses the repository flow directly.
    val streaks by viewModel.observeStreaks(trackerId).collectAsStateWithLifecycle(initialValue = emptyList())

    fun done(result: OpResult) {
        when (result) {
            is OpResult.Success -> {
                undoToken = result.undo
                scope.launch { snacks.showSnackbar("Timer updated") }
            }
            is OpResult.Rejected -> {
                val message = when (result.reason) {
                    RejectReason.FUTURE_TIME -> "Future times are not allowed."
                    RejectReason.OVERLAP_CONFIRMATION_REQUIRED -> "This correction overlaps stored history."
                    RejectReason.NOT_A_RESET_USE_CORRECTION -> "That time is before the timer start."
                    else -> "That action is not possible right now."
                }
                scope.launch { snacks.showSnackbar(message) }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(row?.tracker?.name ?: "Tracker") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snacks) },
        bottomBar = {
            undoToken?.let { token ->
                Surface(tonalElevation = 3.dp) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Timer updated", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            undoToken = null
                            scope.launch { viewModel.undo(token) }
                        }) { Text("Undo") }
                    }
                }
            }
        },
    ) { padding ->
        if (row == null) {
            Text("Tracker not found", modifier = Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        val tracker = row.tracker
        val active = row.activeStreak
        val elapsedText = if (active == null) "Not started"
        else DurationCalculator.format(DurationCalculator.between(active.startUtc, now, zone))

        val longest: Duration? = streaks.maxOfOrNull { streak ->
            Duration.between(streak.startUtc, streak.endUtc ?: now).coerceAtLeast(Duration.ZERO)
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(row.categoryName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(elapsedText, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            if (active != null) Text("Started ${Formats.dateTime(active.startUtc, zone)}")
            Text(
                "Longest streak: " + (
                    longest?.let { DurationCalculator.format(partsFromDuration(it)) } ?: "No streaks yet"
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { scope.launch { done(viewModel.reset(tracker.id, viewModel.now())) } },
                    enabled = active != null,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Reset now") }
                OutlinedButton(onClick = { picker = PickerKind.RESET }, enabled = active != null, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reset at…") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { picker = PickerKind.CORRECT }, enabled = active != null, modifier = Modifier.heightIn(min = 48.dp)) { Text("Correct start time") }
                TextButton(onClick = { scope.launch { done(viewModel.stopNow(tracker.id)) } }, enabled = active != null, modifier = Modifier.heightIn(min = 48.dp)) { Text("Stop timer") }
            }

            Card {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Counts as video", fontWeight = FontWeight.Medium)
                            Text("Shown on the home-screen widget when active.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = tracker.countsAsVideo,
                            onCheckedChange = { viewModel.setCountsAsVideo(tracker, it) },
                        )
                    }
                    HorizontalDivider()
                    Text("Reminders: ${row.effectiveText}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Next reminder: " + (row.nextReminder?.let { Formats.dateTime(it, zone) } ?: "None scheduled"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Text("History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (streaks.isEmpty()) {
                Text("No streaks yet. Start a timer whenever you are ready.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            streaks.sortedByDescending { it.startUtc }.forEach { streak ->
                HistoryRow(streak, now, zone)
            }
        }
    }

    picker?.let { kind ->
        DateTimePickerDialog(
            title = if (kind == PickerKind.CORRECT) "Correct start time" else "Reset at",
            initial = viewModel.now(),
            zone = zone,
            onDismiss = { picker = null },
            onConfirm = { at ->
                picker = null
                scope.launch {
                    val result = if (kind == PickerKind.CORRECT) viewModel.correctStart(trackerId, at, confirmOverlapRemoval = false)
                    else viewModel.reset(trackerId, at)
                    when {
                        result is OpResult.Rejected && result.reason == RejectReason.NOT_A_RESET_USE_CORRECTION -> {
                            // Offer correction instead of reset.
                            picker = PickerKind.CORRECT
                            snacks.showSnackbar("That time is before the start. Correct the start time instead.")
                        }
                        result is OpResult.Rejected && result.reason == RejectReason.OVERLAP_CONFIRMATION_REQUIRED -> overlapAt = at
                        else -> done(result)
                    }
                }
            },
        )
    }

    overlapAt?.let { at ->
        AlertDialog(
            onDismissRequest = { overlapAt = null },
            title = { Text("Remove overlapping history?") },
            text = { Text("Earlier streaks overlap the new start time. If you continue, that part of your history is removed.") },
            confirmButton = {
                TextButton(onClick = {
                    overlapAt = null
                    scope.launch { done(viewModel.correctStart(trackerId, at, confirmOverlapRemoval = true)) }
                }) { Text("Remove and correct") }
            },
            dismissButton = { TextButton(onClick = { overlapAt = null }) { Text("Cancel") } },
        )
    }
}

private fun partsFromDuration(duration: Duration): org.digitaldetox.domain.time.DurationParts {
    val totalMinutes = duration.toMinutes().coerceAtLeast(0)
    val days = (totalMinutes / (24 * 60)).toInt()
    val hours = ((totalMinutes % (24 * 60)) / 60).toInt()
    val minutes = (totalMinutes % 60).toInt()
    return org.digitaldetox.domain.time.DurationParts(days = days, hours = hours, minutes = minutes)
}

@Composable
private fun HistoryRow(streak: Streak, now: java.time.Instant, zone: java.time.ZoneId) {
    val end = streak.endUtc ?: now
    val parts = DurationCalculator.between(streak.startUtc, end, zone)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                "${Formats.dateTime(streak.startUtc, zone)} → " + (streak.endUtc?.let { Formats.dateTime(it, zone) } ?: "Now"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                DurationCalculator.format(parts) + " · " + when {
                    streak.isActive -> "Active"
                    streak.endReason == Streak.END_REASON_RESET -> "Reset"
                    else -> "Stopped"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
