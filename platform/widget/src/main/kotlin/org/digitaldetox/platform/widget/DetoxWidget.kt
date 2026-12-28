package org.digitaldetox.platform.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import org.digitaldetox.domain.repository.DomainEventHandler
import org.digitaldetox.domain.time.DurationCalculator
import org.digitaldetox.domain.widget.WidgetContentProvider
import org.digitaldetox.domain.widget.WidgetStreak
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Resolves the widget content provider set up by the app container. */
object WidgetLocator {
    @Volatile
    var provider: WidgetContentProvider? = null
}

class DetoxWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val provider = WidgetLocator.provider
        val entries = provider?.content().orEmpty()
        provideContent {
            GlanceTheme {
                WidgetContent(entries, Instant.now())
            }
        }
    }

    companion object {
        val SMALL = DpSize(140.dp, 60.dp)
        val MEDIUM = DpSize(250.dp, 110.dp)
        val LARGE = DpSize(250.dp, 220.dp)
    }
}

@Composable
private fun WidgetContent(entries: List<WidgetStreak>, now: Instant) {
    val context = LocalContext.current
    val size = LocalSize.current
    val launch: Intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: Intent().setPackage(context.packageName)
    val openApp = actionStartActivity(launch)
    val zone = ZoneId.systemDefault()
    val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .padding(12.dp)
            .clickable(openApp),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start,
    ) {
        if (entries.isEmpty()) {
            Text(
                text = context.getString(R.string.widget_start_a_timer),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Medium),
            )
            return@Column
        }
        val first = entries.first()
        val parts = DurationCalculator.between(first.startUtc, now, zone)
        val durationText = if (parts.isEmpty || (parts.years == 0 && parts.months == 0 && parts.days == 0 && parts.hours == 0)) {
            context.getString(R.string.widget_less_than_an_hour)
        } else {
            DurationCalculator.formatWidget(parts)
        }
        val compact = size.width < 200.dp
        Text(
            text = durationText,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = if (compact) 20.sp else 26.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        // Medium adds the tracker name and the "since" date; small shows only the duration.
        if (size.height >= DetoxWidget.MEDIUM.height || (!compact && size.height > DetoxWidget.SMALL.height)) {
            Text(
                text = first.trackerName,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
            )
            Text(
                text = context.getString(R.string.widget_since, dateFormat.format(first.startUtc.atZone(zone).toLocalDate())),
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
            )
        }
        // Large adds the next most recently started eligible trackers.
        if (size.height >= DetoxWidget.LARGE.height) {
            entries.drop(1).take(3).forEach { other ->
                val otherParts = DurationCalculator.between(other.startUtc, now, zone)
                Text(
                    text = "${other.trackerName}: ${DurationCalculator.formatWidget(otherParts)}",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                    modifier = GlanceModifier.padding(top = 4.dp),
                )
            }
        }
    }
}

class DetoxWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DetoxWidget()
}

/** Refreshes every widget instance when tracker data changes (ARCHITECTURE §7). */
class WidgetRefreshHandler(private val context: Context) : DomainEventHandler {
    override suspend fun onDataChanged() {
        runCatching { DetoxWidget().updateAll(context.applicationContext) }
    }
}
