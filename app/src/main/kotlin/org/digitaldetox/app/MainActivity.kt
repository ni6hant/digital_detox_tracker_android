package org.digitaldetox.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.feature.achievements.AchievementsScreen
import org.digitaldetox.feature.achievements.AchievementsViewModel
import org.digitaldetox.feature.reminders.RemindersScreen
import org.digitaldetox.feature.reminders.RemindersViewModel
import org.digitaldetox.feature.reminders.ScopeReminderScreen
import org.digitaldetox.feature.settings.SettingsScreen
import org.digitaldetox.feature.settings.SettingsViewModel
import org.digitaldetox.feature.trackers.HomeScreen
import org.digitaldetox.feature.trackers.TrackerDetailScreen
import org.digitaldetox.feature.trackers.TrackersViewModel
import org.digitaldetox.ui.DetoxTheme
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph = (application as DetoxApp).graph
        setContent {
            DetoxTheme {
                DetoxNavHost(graph)
            }
        }
    }
}

private fun notificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
private fun dec(s: String): String = URLDecoder.decode(s, "UTF-8")

@Composable
private fun DetoxNavHost(graph: AppGraph) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(notificationsEnabled(context)) }
    var showRationale by remember { mutableStateOf(false) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        enabled = notificationsEnabled(context) && granted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = notificationsEnabled(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        graph.onAppStart()
        enabled = notificationsEnabled(context)
    }

    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            val vm: TrackersViewModel = viewModel(factory = graph.trackersViewModelFactory)
            HomeScreen(
                viewModel = vm,
                notificationsEnabled = enabled,
                onEnableNotifications = {
                    if (Build.VERSION.SDK_INT >= 33 && !askedOnce) showRationale = true else openNotificationSettings(context)
                },
                onOpenTracker = { nav.navigate("tracker/$it") },
                onOpenAchievements = { nav.navigate("achievements") },
                onOpenReminders = { nav.navigate("reminders") },
                onOpenSettings = { nav.navigate("settings") },
            )
        }
        composable("tracker/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            val vm: TrackersViewModel = viewModel(factory = graph.trackersViewModelFactory)
            TrackerDetailScreen(viewModel = vm, trackerId = id, onBack = { nav.popBackStack() })
        }
        composable("achievements") {
            val vm: AchievementsViewModel = viewModel(factory = graph.achievementsViewModelFactory)
            AchievementsScreen(viewModel = vm, onBack = { nav.popBackStack() })
        }
        composable("reminders") {
            val vm: RemindersViewModel = viewModel(factory = graph.remindersViewModelFactory)
            RemindersScreen(
                viewModel = vm,
                onBack = { nav.popBackStack() },
                onOpenScope = { type, id, title -> nav.navigate("reminders/scope/${type.name}/${enc(id)}/${enc(title)}") },
            )
        }
        composable(
            "reminders/scope/{type}/{id}/{title}",
            arguments = listOf(
                navArgument("type") { type = NavType.StringType },
                navArgument("id") { type = NavType.StringType },
                navArgument("title") { type = NavType.StringType },
            ),
        ) { entry ->
            val type = runCatching { ScopeType.valueOf(entry.arguments?.getString("type").orEmpty()) }.getOrDefault(ScopeType.GLOBAL)
            val id = dec(entry.arguments?.getString("id").orEmpty())
            val title = dec(entry.arguments?.getString("title").orEmpty())
            val vm: RemindersViewModel = viewModel(factory = graph.remindersViewModelFactory)
            ScopeReminderScreen(viewModel = vm, scopeType = type, scopeId = id, title = title, onBack = { nav.popBackStack() })
        }
        composable("settings") {
            val vm: SettingsViewModel = viewModel(factory = graph.settingsViewModelFactory)
            SettingsScreen(viewModel = vm, onBack = { nav.popBackStack() })
        }
    }

    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text("Encouraging reminders") },
            text = { Text("Digital Detox can send you positive reminders on a schedule you control. It needs notification permission for that. Your timers work fully without it.") },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    askedOnce = true
                    if (Build.VERSION.SDK_INT >= 33) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Allow notifications") }
            },
            dismissButton = { TextButton(onClick = { showRationale = false }) { Text("Not now") } },
        )
    }
}
