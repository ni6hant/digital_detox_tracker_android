package org.digitaldetox.feature.achievements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import org.digitaldetox.domain.achievement.AchievementDefinitions
import org.digitaldetox.domain.achievement.AchievementRule
import org.digitaldetox.domain.model.AchievementUnlock
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.repository.AchievementRepository
import org.digitaldetox.domain.repository.TrackerRepository
import org.digitaldetox.ui.Formats
import java.time.Instant
import java.time.ZoneId

data class AchievementItem(
    val key: String,
    val title: String,
    val description: String,
    val unlockedAt: Instant?,
)

data class AchievementsUiState(
    val items: List<AchievementItem> = emptyList(),
    val unlockedCount: Int = 0,
)

class AchievementsViewModel(
    achievements: AchievementRepository,
    trackers: TrackerRepository,
) : ViewModel() {
    val state: StateFlow<AchievementsUiState> = combine(
        achievements.observeUnlocks(),
        trackers.observeCategories(),
        trackers.observeTrackers(),
    ) { unlocks: List<AchievementUnlock>, categories: List<Category>, visibleTrackers: List<Tracker> ->
        buildItems(unlocks, categories, visibleTrackers)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AchievementsUiState())

    private fun buildItems(unlocks: List<AchievementUnlock>, categories: List<Category>, trackers: List<Tracker>): AchievementsUiState {
        val unlocked = unlocks.associateBy { it.achievementId to it.scopeId }
        val items = mutableListOf<AchievementItem>()
        for (def in AchievementDefinitions.all) {
            if (def.rule is AchievementRule.AllVisibleInCategory) {
                val visible = categories.filter { !it.hidden }.sortedBy { it.sortOrder }
                val unlockedScopes = unlocks.filter { it.achievementId == def.id }.map { it.scopeId }
                val scopeIds = (visible.map { it.id } + unlockedScopes).distinct()
                for (scopeId in scopeIds) {
                    val category = categories.firstOrNull { it.id == scopeId } ?: continue
                    val hasVisibleTracker = trackers.any { it.categoryId == scopeId && !it.hidden } ||
                        unlocked.containsKey(def.id to scopeId)
                    if (!hasVisibleTracker) continue
                    items += AchievementItem(
                        key = "${def.id}:$scopeId",
                        title = "${def.title}: ${category.name}",
                        description = def.description,
                        unlockedAt = unlocked[def.id to scopeId]?.unlockedAt,
                    )
                }
            } else {
                items += AchievementItem(
                    key = def.id,
                    title = def.title,
                    description = def.description,
                    unlockedAt = unlocked[def.id to ""]?.unlockedAt,
                )
            }
        }
        val sorted = items.sortedWith(
            compareBy<AchievementItem> { it.unlockedAt == null }
                .thenByDescending { it.unlockedAt?.toEpochMilli() ?: 0L }
                .thenBy { it.title },
        )
        return AchievementsUiState(sorted, sorted.count { it.unlockedAt != null })
    }
}

class AchievementsViewModelFactory(
    private val achievements: AchievementRepository,
    private val trackers: TrackerRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = AchievementsViewModel(achievements, trackers) as T
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AchievementsScreen(viewModel: AchievementsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Achievements") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "${state.unlockedCount} of ${state.items.size} unlocked",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            items(state.items, key = { it.key }) { item ->
                val unlocked = item.unlockedAt != null
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (unlocked) Icons.Default.Star else Icons.Default.Lock,
                            contentDescription = if (unlocked) "Unlocked" else "Locked",
                            tint = if (unlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(item.title, fontWeight = FontWeight.SemiBold, color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(item.description, style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (unlocked) "Unlocked ${Formats.date(item.unlockedAt!!, zone)}" else "Locked",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (unlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

