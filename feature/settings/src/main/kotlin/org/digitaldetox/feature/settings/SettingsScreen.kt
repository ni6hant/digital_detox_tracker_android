package org.digitaldetox.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.repository.TrackerRepository
import org.digitaldetox.domain.usecase.NameValidator
import org.digitaldetox.domain.usecase.TrackerUseCases
import java.util.UUID

data class CategoryWithTrackers(val category: Category, val trackers: List<Tracker>)

data class SettingsUiState(
    val groups: List<CategoryWithTrackers> = emptyList(),
)

class SettingsViewModel(
    private val repository: TrackerRepository,
    private val useCases: TrackerUseCases,
) : ViewModel() {

    val state: StateFlow<SettingsUiState> = combine(
        repository.observeCategories(),
        repository.observeTrackers(),
    ) { categories: List<Category>, trackers: List<Tracker> ->
        SettingsUiState(
            categories.sortedBy { it.sortOrder }.map { category ->
                CategoryWithTrackers(category, trackers.filter { it.categoryId == category.id }.sortedBy { it.sortOrder })
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    private suspend fun changed() = useCases.handler.onDataChanged()

    suspend fun addCategory(raw: String): String? {
        val categories = repository.categories()
        when (val result = NameValidator.validate(raw, categories.map { it.name })) {
            is NameValidator.Result.Invalid -> return result.message
            is NameValidator.Result.Valid -> {
                repository.upsertCategory(
                    Category("custom.cat.${UUID.randomUUID()}", result.value, (categories.maxOfOrNull { it.sortOrder } ?: -1) + 1, builtin = false),
                )
                changed()
            }
        }
        return null
    }

    suspend fun renameCategory(id: String, raw: String): String? {
        val categories = repository.categories()
        val category = categories.firstOrNull { it.id == id } ?: return "Category not found"
        when (val result = NameValidator.validate(raw, categories.map { it.name }, excludeName = category.name)) {
            is NameValidator.Result.Invalid -> return result.message
            is NameValidator.Result.Valid -> {
                repository.upsertCategory(category.copy(name = result.value))
                changed()
            }
        }
        return null
    }

    suspend fun moveCategory(id: String, delta: Int) {
        val sorted = repository.categories().sortedBy { it.sortOrder }.toMutableList()
        val index = sorted.indexOfFirst { it.id == id }
        val target = index + delta
        if (index < 0 || target !in sorted.indices) return
        val tmp = sorted[index]
        sorted[index] = sorted[target]
        sorted[target] = tmp
        sorted.forEachIndexed { i, c -> repository.upsertCategory(c.copy(sortOrder = i)) }
        changed()
    }

    suspend fun deleteCategory(id: String): String? {
        val category = repository.categories().firstOrNull { it.id == id } ?: return "Category not found"
        if (category.builtin) return "Built-in categories can be hidden, not deleted"
        repository.deleteCategory(id)
        changed()
        return null
    }

    suspend fun setCategoryHidden(id: String, hidden: Boolean) {
        val category = repository.categories().firstOrNull { it.id == id } ?: return
        repository.upsertCategory(category.copy(hidden = hidden))
        changed()
    }

    suspend fun addTracker(categoryId: String, raw: String): String? {
        val trackers = repository.trackers().filter { it.categoryId == categoryId }
        when (val result = NameValidator.validate(raw, trackers.map { it.name })) {
            is NameValidator.Result.Invalid -> return result.message
            is NameValidator.Result.Valid -> {
                repository.upsertTracker(
                    Tracker(
                        id = "custom.tracker.${UUID.randomUUID()}",
                        categoryId = categoryId,
                        name = result.value,
                        sortOrder = (trackers.maxOfOrNull { it.sortOrder } ?: -1) + 1,
                        builtin = false,
                    ),
                )
                changed()
            }
        }
        return null
    }

    suspend fun renameTracker(id: String, raw: String): String? {
        val tracker = repository.trackers().firstOrNull { it.id == id } ?: return "Tracker not found"
        val siblings = repository.trackers().filter { it.categoryId == tracker.categoryId }
        when (val result = NameValidator.validate(raw, siblings.map { it.name }, excludeName = tracker.name)) {
            is NameValidator.Result.Invalid -> return result.message
            is NameValidator.Result.Valid -> {
                repository.upsertTracker(tracker.copy(name = result.value))
                changed()
            }
        }
        return null
    }

    suspend fun moveTracker(id: String, delta: Int) {
        val tracker = repository.trackers().firstOrNull { it.id == id } ?: return
        val sorted = repository.trackers().filter { it.categoryId == tracker.categoryId }.sortedBy { it.sortOrder }.toMutableList()
        val index = sorted.indexOfFirst { it.id == id }
        val target = index + delta
        if (index < 0 || target !in sorted.indices) return
        val tmp = sorted[index]
        sorted[index] = sorted[target]
        sorted[target] = tmp
        sorted.forEachIndexed { i, t -> repository.upsertTracker(t.copy(sortOrder = i)) }
        changed()
    }

    suspend fun deleteTracker(id: String): String? {
        val tracker = repository.trackers().firstOrNull { it.id == id } ?: return "Tracker not found"
        if (tracker.builtin) return "Built-in trackers can be hidden, not deleted"
        repository.deleteTracker(id)
        changed()
        return null
    }

    suspend fun setTrackerHidden(id: String, hidden: Boolean) {
        val tracker = repository.trackers().firstOrNull { it.id == id } ?: return
        repository.upsertTracker(tracker.copy(hidden = hidden))
        changed()
    }

    suspend fun setCountsAsVideo(id: String, enabled: Boolean) {
        val tracker = repository.trackers().firstOrNull { it.id == id } ?: return
        repository.upsertTracker(tracker.copy(countsAsVideo = enabled))
        changed()
    }
}

class SettingsViewModelFactory(
    private val repository: TrackerRepository,
    private val useCases: TrackerUseCases,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(repository, useCases) as T
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var newCategory by remember { mutableStateOf("") }
    var addCategoryError by remember { mutableStateOf<String?>(null) }
    var addingTrackerTo by remember { mutableStateOf<String?>(null) }
    var newTrackerName by remember { mutableStateOf("") }
    var trackerError by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // ("category"|"tracker" id) to current name
    var deleteTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // kind to id
    var message by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Categories and trackers", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            message?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { message = null }) { Text("Dismiss") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newCategory,
                    onValueChange = { newCategory = it; addCategoryError = null },
                    label = { Text("New category name") },
                    isError = addCategoryError != null,
                    supportingText = addCategoryError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        scope.launch {
                            val error = viewModel.addCategory(newCategory)
                            if (error == null) {
                                newCategory = ""
                                addCategoryError = null
                            } else addCategoryError = error
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Add") }
            }

            state.groups.forEach { group ->
                val category = group.category
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(category.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    (if (category.builtin) "Built-in" else "Custom") + if (category.hidden) " · Hidden" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            IconButton(onClick = { scope.launch { viewModel.moveCategory(category.id, -1) } }) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move category up") }
                            IconButton(onClick = { scope.launch { viewModel.moveCategory(category.id, 1) } }) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move category down") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = { renameTarget = "category" to category.id }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Rename") }
                            OutlinedButton(onClick = { scope.launch { viewModel.setCategoryHidden(category.id, !category.hidden) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (category.hidden) "Unhide" else "Hide") }
                            if (!category.builtin) {
                                OutlinedButton(onClick = { deleteTarget = "category" to category.id }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete") }
                            }
                        }
                        group.trackers.forEach { tracker ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tracker.name, fontWeight = FontWeight.Medium)
                                    Text(
                                        (if (tracker.builtin) "Built-in" else "Custom") + (if (tracker.hidden) " · Hidden" else "") +
                                            if (tracker.countsAsVideo) " · Counts as video" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Switch(
                                    checked = tracker.countsAsVideo,
                                    onCheckedChange = { scope.launch { viewModel.setCountsAsVideo(tracker.id, it) } },
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { scope.launch { viewModel.moveTracker(tracker.id, -1) } }) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move tracker up") }
                                IconButton(onClick = { scope.launch { viewModel.moveTracker(tracker.id, 1) } }) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move tracker down") }
                                IconButton(onClick = { renameTarget = "tracker" to tracker.id }) { Icon(Icons.Default.Edit, contentDescription = "Rename tracker") }
                                TextButton(onClick = { scope.launch { viewModel.setTrackerHidden(tracker.id, !tracker.hidden) } }) { Text(if (tracker.hidden) "Unhide" else "Hide") }
                                if (!tracker.builtin) {
                                    IconButton(onClick = { deleteTarget = "tracker" to tracker.id }) { Icon(Icons.Default.Delete, contentDescription = "Delete tracker") }
                                }
                            }
                        }
                        if (addingTrackerTo == category.id) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = newTrackerName,
                                    onValueChange = { newTrackerName = it; trackerError = null },
                                    label = { Text("New tracker name") },
                                    isError = trackerError != null,
                                    supportingText = trackerError?.let { { Text(it) } },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(onClick = {
                                    scope.launch {
                                        val error = viewModel.addTracker(category.id, newTrackerName)
                                        if (error == null) {
                                            newTrackerName = ""
                                            trackerError = null
                                            addingTrackerTo = null
                                        } else trackerError = error
                                    }
                                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add") }
                            }
                        } else {
                            OutlinedButton(onClick = {
                                addingTrackerTo = category.id
                                newTrackerName = ""
                                trackerError = null
                            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add tracker") }
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("Privacy", fontWeight = FontWeight.Bold)
                    Text("This app works fully offline. It has no internet permission, no analytics and no tracking. All data stays on this phone.")
                }
            }
        }
    }

    renameTarget?.let { (kind, id) ->
        val current = if (kind == "category") state.groups.firstOrNull { it.category.id == id }?.category?.name.orEmpty()
        else state.groups.flatMap { it.trackers }.firstOrNull { it.id == id }?.name.orEmpty()
        NameDialog(
            title = if (kind == "category") "Rename category" else "Rename tracker",
            initial = current,
            onDismiss = { renameTarget = null },
            onSubmit = { raw ->
                if (kind == "category") viewModel.renameCategory(id, raw) else viewModel.renameTracker(id, raw)
            },
            onSaved = { renameTarget = null },
        )
    }

    deleteTarget?.let { (kind, id) ->
        val name = if (kind == "category") state.groups.firstOrNull { it.category.id == id }?.category?.name.orEmpty()
        else state.groups.flatMap { it.trackers }.firstOrNull { it.id == id }?.name.orEmpty()
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"$name\"?") },
            text = { Text("This removes the item, its streaks, its reminder rule and its pending reminders. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        val error = if (kind == "category") viewModel.deleteCategory(id) else viewModel.deleteTracker(id)
                        if (error != null) message = error
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> String?,
    onSaved: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    label = { Text("Name (1–40 characters)") },
                    isError = error != null,
                    singleLine = true,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    val e = onSubmit(text)
                    if (e == null) onSaved() else error = e
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
