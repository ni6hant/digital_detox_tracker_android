package org.digitaldetox.feature.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.launch
import org.digitaldetox.domain.model.GlobalReminderSettings
import org.digitaldetox.domain.model.Milestone
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.RuleMode
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.domain.model.Schedule
import org.digitaldetox.domain.reminder.RuleResolver
import org.digitaldetox.ui.DateTimePickerDialog
import org.digitaldetox.ui.Formats
import org.digitaldetox.ui.TimeOfDayDialog
import java.time.DayOfWeek
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    viewModel: RemindersViewModel,
    onBack: () -> Unit,
    onOpenScope: (ScopeType, String, String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snacks = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val zone = remember { viewModel.zone() }
    var showQuietStart by remember { mutableStateOf(false) }
    var showQuietEnd by remember { mutableStateOf(false) }
    var showSummaryTime by remember { mutableStateOf(false) }
    var showPauseUntil by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf<List<String>>(emptyList()) }
    val s = state.settings

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reminders") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snacks) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SwitchRow("All reminders", "Master switch. When off, nothing is posted and no reminder alarm is pending.", s.masterEnabled) { on ->
                viewModel.updateSettings { it.copy(masterEnabled = on) }
            }
            Text("Kinds of reminder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            SwitchRow("Recurring", "Regular encouragement on each timer's schedule.", s.recurringEnabled) { on ->
                viewModel.updateSettings { it.copy(recurringEnabled = on) }
            }
            SwitchRow("Milestones", "Selected milestones such as 1 day, 7 days and 1 year.", s.milestonesEnabled) { on ->
                viewModel.updateSettings { it.copy(milestonesEnabled = on) }
            }
            SwitchRow("Achievements", "Unlock notifications.", s.achievementsEnabled) { on ->
                viewModel.updateSettings { it.copy(achievementsEnabled = on) }
            }
            SwitchRow("Daily summary", "One notification listing your active timers.", s.summaryEnabled) { on ->
                viewModel.updateSettings { it.copy(summaryEnabled = on) }
            }
            if (state.blockedChannels.isNotEmpty()) {
                Card {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("A notification channel is blocked in system settings: ${state.blockedChannels.joinToString(", ")}", color = MaterialTheme.colorScheme.error)
                        Text("Open system settings for this app to allow it.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            HorizontalDivider()
            Text("Quiet hours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            SwitchRow("Quiet hours", "Reminders due in this window arrive at its end, merged into one.", s.quietHoursEnabled) { on ->
                viewModel.updateSettings { it.copy(quietHoursEnabled = on) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showQuietStart = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Start ${Formats.time(s.quietStart.hour, s.quietStart.minute)}") }
                OutlinedButton(onClick = { showQuietEnd = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("End ${Formats.time(s.quietEnd.hour, s.quietEnd.minute)}") }
            }
            HorizontalDivider()
            Text("Limits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Daily maximum: ${s.dailyMax}", modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { viewModel.updateSettings { it.copy(dailyMax = (it.dailyMax - 1).coerceAtLeast(GlobalReminderSettings.MIN_DAILY_MAX)) } },
                    enabled = s.dailyMax > GlobalReminderSettings.MIN_DAILY_MAX,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("−") }
                OutlinedButton(
                    onClick = { viewModel.updateSettings { it.copy(dailyMax = (it.dailyMax + 1).coerceAtMost(GlobalReminderSettings.MAX_DAILY_MAX)) } },
                    enabled = s.dailyMax < GlobalReminderSettings.MAX_DAILY_MAX,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("+") }
            }
            OutlinedButton(onClick = { showSummaryTime = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Summary time: ${Formats.time(s.summaryTime.hour, s.summaryTime.minute)}")
            }
            HorizontalDivider()
            Text("Pause and privacy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showPauseUntil = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(s.pauseAllUntil?.takeIf { it.isAfter(viewModel.now()) }?.let { "Paused until ${Formats.dateTime(it, zone)}" } ?: "Pause all until…")
                }
                if (s.pauseAllUntil?.isAfter(viewModel.now()) == true) {
                    TextButton(onClick = { viewModel.updateSettings { it.copy(pauseAllUntil = null) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Resume") }
                }
            }
            SwitchRow("Show tracker names on lock screen", "When off, the lock screen shows a neutral message.", s.showTrackerNamesOnLockScreen) { on ->
                viewModel.updateSettings { it.copy(showTrackerNamesOnLockScreen = on) }
            }
            HorizontalDivider()
            Text("Rules", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(
                onClick = { onOpenScope(ScopeType.GLOBAL, GlobalReminderSettings.GLOBAL_SCOPE_ID, "Default reminder rule") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Default rule: ${RuleResolver.describeRule(s.defaultRule)}") }

            Text("Categories", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            state.scopes.filter { it.scopeType == ScopeType.CATEGORY }.forEach { item ->
                ScopeRow(item, zone) { onOpenScope(item.scopeType, item.scopeId, item.name) }
            }
            Text("Trackers", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            state.scopes.filter { it.scopeType == ScopeType.TRACKER }.forEach { item ->
                ScopeRow(item, zone) { onOpenScope(item.scopeType, item.scopeId, item.name) }
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showPreview = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Preview sample") }
                OutlinedButton(onClick = {
                    viewModel.sendTest { ok ->
                        scope.launch { snacks.showSnackbar(if (ok) "Test notification sent" else "Could not send a test notification. Check notification permission.") }
                    }
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Send test") }
            }
            TextButton(onClick = {
                viewModel.loadDiagnostics { diagnostics = it }
                showHelp = true
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reminders not arriving?") }
        }
    }

    if (showQuietStart) TimeOfDayDialog("Quiet hours start", s.quietStart, { showQuietStart = false }) { t ->
        showQuietStart = false
        viewModel.updateSettings { it.copy(quietStart = t) }
    }
    if (showQuietEnd) TimeOfDayDialog("Quiet hours end", s.quietEnd, { showQuietEnd = false }) { t ->
        showQuietEnd = false
        viewModel.updateSettings { it.copy(quietEnd = t) }
    }
    if (showSummaryTime) TimeOfDayDialog("Daily summary time", s.summaryTime, { showSummaryTime = false }) { t ->
        showSummaryTime = false
        viewModel.updateSettings { it.copy(summaryTime = t) }
    }
    if (showPauseUntil) {
        DateTimePickerDialog(
            title = "Pause all reminders until",
            initial = viewModel.now().plusSeconds(3600),
            zone = zone,
            onDismiss = { showPauseUntil = false },
            onConfirm = { at ->
                showPauseUntil = false
                if (at.isAfter(viewModel.now())) viewModel.updateSettings { it.copy(pauseAllUntil = at) }
                else scope.launch { snacks.showSnackbar("Choose a future time to pause.") }
            },
        )
    }
    if (showPreview) {
        val (title, body) = viewModel.previewSample()
        AlertDialog(
            onDismissRequest = { showPreview = false },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = { TextButton(onClick = { showPreview = false }) { Text("Close") } },
        )
    }
    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = { Text("Reminders not arriving?") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("• Check that All reminders is on and the app has notification permission.")
                    Text("• Android delivers reminders a few minutes late on purpose to save battery. That is expected.")
                    Text("• If you force-stop the app, alarms stop until you open the app again.")
                    Text("• Some phone makers restrict background work. Allow background activity for this app in system settings.")
                    Text("• After a reboot, reminders resume when you unlock the phone.")
                    if (diagnostics.isNotEmpty()) {
                        Text("Recent issues (content-free):", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        diagnostics.take(5).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHelp = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ScopeRow(item: ScopeSummary, zone: java.time.ZoneId, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(item.name, fontWeight = FontWeight.Medium)
            Text(item.effectiveText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Next: " + (item.nextReminder?.let { Formats.dateTime(it, zone) } ?: "none"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScopeReminderScreen(
    viewModel: RemindersViewModel,
    scopeType: ScopeType,
    scopeId: String,
    title: String,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snacks = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val explicit = state.rules.firstOrNull { it.scopeType == scopeType && it.scopeId == scopeId }
    val isGlobal = scopeType == ScopeType.GLOBAL
    var mode by remember(scopeId) { mutableStateOf(if (isGlobal) RuleMode.CUSTOM else explicit?.mode ?: RuleMode.INHERIT) }

    val effectiveText = when {
        isGlobal -> "Default rule: " + RuleResolver.describeRule(state.settings.defaultRule)
        scopeType == ScopeType.CATEGORY -> when (mode) {
            RuleMode.INHERIT -> "Inherited from default: " + RuleResolver.describeRule(state.settings.defaultRule)
            RuleMode.OFF -> "Off: no reminders for this category."
            RuleMode.CUSTOM -> "Custom: " + RuleResolver.describeRule(explicit ?: ReminderRule(scopeType, scopeId, RuleMode.CUSTOM))
        }
        else -> {
            val tracker = state.scopes.firstOrNull { it.scopeType == ScopeType.TRACKER && it.scopeId == scopeId }
            when (mode) {
                RuleMode.INHERIT -> tracker?.let { s ->
                    // The summary already resolved inheritance; re-resolve from stored rules for the new mode preview.
                    state.scopes.firstOrNull { it.scopeType == ScopeType.TRACKER && it.scopeId == scopeId }?.effectiveText ?: ""
                } ?: ""
                RuleMode.OFF -> "Off: no reminders for this tracker."
                RuleMode.CUSTOM -> "Custom: " + RuleResolver.describeRule(explicit ?: ReminderRule(scopeType, scopeId, RuleMode.CUSTOM))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snacks) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isGlobal) {
                Text("Used by every category and tracker that inherits its rule.", style = MaterialTheme.typography.bodyMedium)
                val current = state.settings.defaultRule
                RuleEditor(initial = current, key = "global") { rule ->
                    viewModel.updateSettings { it.copy(defaultRule = rule.copy(scopeType = ScopeType.GLOBAL, scopeId = GlobalReminderSettings.GLOBAL_SCOPE_ID, mode = RuleMode.CUSTOM)) }
                    scope.launch {
                        snacks.showSnackbar("Default rule saved")
                    }
                }
                return@Column
            }
            Text("Effective: $effectiveText", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Column {
                listOf(
                    RuleMode.INHERIT to "Inherit",
                    RuleMode.CUSTOM to "Custom",
                    RuleMode.OFF to "Off",
                ).forEach { (value, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == value, onClick = {
                            mode = value
                            if (value == RuleMode.INHERIT) viewModel.setRule(scopeType, scopeId, null)
                            else if (value == RuleMode.OFF) viewModel.setRule(scopeType, scopeId, ReminderRule(scopeType, scopeId, RuleMode.OFF))
                            else if (explicit == null) viewModel.setRule(scopeType, scopeId, ReminderRule(scopeType, scopeId, RuleMode.CUSTOM, Schedule.EveryDays(3), Milestone.all))
                        })
                        Text(label)
                    }
                }
            }
            if (mode == RuleMode.CUSTOM) {
                val base = explicit?.takeIf { it.mode == RuleMode.CUSTOM } ?: ReminderRule(scopeType, scopeId, RuleMode.CUSTOM, Schedule.EveryDays(3), Milestone.all)
                RuleEditor(initial = base, key = "$scopeType-$scopeId") { rule ->
                    viewModel.setRule(scopeType, scopeId, rule.copy(scopeType = scopeType, scopeId = scopeId, mode = RuleMode.CUSTOM))
                    scope.launch { snacks.showSnackbar("Rule saved") }
                }
            }
        }
    }
}

private enum class ScheduleType(val label: String) {
    NONE("Off"), HOURS("Every N hours"), DAYS("Every N days"), DAILY("Daily at"), WEEKLY("Weekly on"), MONTHLY("Monthly on"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditor(
    initial: ReminderRule,
    key: String,
    onSave: (ReminderRule) -> Unit,
) {
    val initialSchedule = initial.schedule
    var type by remember(key) {
        mutableStateOf(
            when (initialSchedule) {
                is Schedule.EveryHours -> ScheduleType.HOURS
                is Schedule.EveryDays -> ScheduleType.DAYS
                is Schedule.DailyAt -> ScheduleType.DAILY
                is Schedule.Weekly -> ScheduleType.WEEKLY
                is Schedule.Monthly -> ScheduleType.MONTHLY
                Schedule.None -> ScheduleType.NONE
            },
        )
    }
    var numberText by remember(key) {
        mutableStateOf(
            when (initialSchedule) {
                is Schedule.EveryHours -> initialSchedule.hours.toString()
                is Schedule.EveryDays -> initialSchedule.days.toString()
                is Schedule.Monthly -> initialSchedule.day.toString()
                else -> ""
            },
        )
    }
    var time by remember(key) {
        mutableStateOf(
            when (initialSchedule) {
                is Schedule.DailyAt -> initialSchedule.time
                is Schedule.Weekly -> initialSchedule.time
                is Schedule.Monthly -> initialSchedule.time
                else -> LocalTime.of(9, 0)
            },
        )
    }
    var days by remember(key) {
        mutableStateOf((initialSchedule as? Schedule.Weekly)?.days ?: setOf(DayOfWeek.MONDAY))
    }
    var milestones by remember(key) { mutableStateOf(initial.milestones) }
    var pausedUntil by remember(key) { mutableStateOf(initial.pausedUntil) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var showTime by remember { mutableStateOf(false) }
    var showPause by remember { mutableStateOf(false) }
    val zone = remember { java.time.ZoneId.systemDefault() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Schedule", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScheduleType.entries.forEach { option ->
                FilterChip(selected = type == option, onClick = { type = option; error = null }, label = { Text(option.label) })
            }
        }
        when (type) {
            ScheduleType.HOURS -> OutlinedTextField(
                value = numberText, onValueChange = { numberText = it.filter(Char::isDigit).take(2) },
                label = { Text("Every N hours (1–72)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            ScheduleType.DAYS -> OutlinedTextField(
                value = numberText, onValueChange = { numberText = it.filter(Char::isDigit).take(3) },
                label = { Text("Every N days (1–365)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            ScheduleType.MONTHLY -> OutlinedTextField(
                value = numberText, onValueChange = { numberText = it.filter(Char::isDigit).take(2) },
                label = { Text("Day of month (1–31)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            else -> Unit
        }
        if (type == ScheduleType.WEEKLY) {
            Text("Weekdays")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d ->
                    FilterChip(
                        selected = d in days,
                        onClick = { days = if (d in days) days - d else days + d },
                        label = { Text(d.name.take(3).lowercase().replaceFirstChar(Char::uppercase)) },
                    )
                }
            }
        }
        if (type == ScheduleType.DAILY || type == ScheduleType.WEEKLY || type == ScheduleType.MONTHLY) {
            OutlinedButton(onClick = { showTime = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Time: ${Formats.time(time.hour, time.minute)}")
            }
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)

        Text("Milestones", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Milestone.entries.forEach { m ->
                FilterChip(
                    selected = m in milestones,
                    onClick = { milestones = if (m in milestones) milestones - m else milestones + m },
                    label = { Text(m.label) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showPause = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(pausedUntil?.let { "Paused until ${Formats.dateTime(it, zone)}" } ?: "Pause this rule until…")
            }
            if (pausedUntil != null) TextButton(onClick = { pausedUntil = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Clear") }
        }
        Button(
            onClick = {
                val schedule: Schedule = when (type) {
                    ScheduleType.NONE -> Schedule.None
                    ScheduleType.HOURS -> numberText.toIntOrNull()?.let { Schedule.EveryHours(it) } ?: Schedule.EveryHours(-1)
                    ScheduleType.DAYS -> numberText.toIntOrNull()?.let { Schedule.EveryDays(it) } ?: Schedule.EveryDays(-1)
                    ScheduleType.DAILY -> Schedule.DailyAt(time)
                    ScheduleType.WEEKLY -> Schedule.Weekly(days, time)
                    ScheduleType.MONTHLY -> numberText.toIntOrNull()?.let { Schedule.Monthly(it, time) } ?: Schedule.Monthly(-1, time)
                }
                val validation = Schedule.validate(schedule)
                if (validation != null) {
                    error = validation
                } else {
                    error = null
                    onSave(initial.copy(schedule = schedule, milestones = milestones, pausedUntil = pausedUntil))
                }
            },
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("Save rule") }
    }

    if (showTime) TimeOfDayDialog("Time", time, { showTime = false }) { t ->
        showTime = false
        time = t
    }
    if (showPause) {
        DateTimePickerDialog(
            title = "Pause until",
            initial = pausedUntil ?: java.time.Instant.now().plusSeconds(3600),
            zone = zone,
            onDismiss = { showPause = false },
            onConfirm = { at ->
                showPause = false
                pausedUntil = at
            },
        )
    }
}
