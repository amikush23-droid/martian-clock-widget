package com.martian.clockwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews

/**
 * Android Home Screen & Lock Screen AppWidgetProvider for the Martian Clock.
 * Renders the exact MartianClockRenderer bitmap into the widget's ImageView.
 *
 * - Updates automatically via AlarmManager every 60 seconds (battery-safe default).
 * - Tapping the widget triggers an immediate refresh.
 * - Zero sound effects.
 */
class MartianClockWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TICK = "com.martian.clockwidget.ACTION_TICK"
        private const val UPDATE_INTERVAL_MS = 60_000L

        fun updateAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, MartianClockWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val state = MartianTime.now()
                for (id in ids) {
                    renderWidget(context, mgr, id, state)
                }
            }
        }

        private fun renderWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            state: MartianTime.MartianState
        ) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
            val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
            val density = context.resources.displayMetrics.density
            val targetPx = (minOf(minWidthDp, minHeightDp) * density).toInt().coerceIn(360, 760)

            val bitmap = MartianClockRenderer.renderBitmap(state, targetPx)
            val views = RemoteViews(context.packageName, R.layout.widget_martian_clock).apply {
                setImageViewBitmap(R.id.widget_clock_image, bitmap)
                setOnClickPendingIntent(R.id.widget_root, createTickPendingIntent(context))
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun scheduleNextTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = createTickPendingIntent(context)
            val triggerAt = SystemClock.elapsedRealtime() + UPDATE_INTERVAL_MS
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, triggerAt, pi)
        }

        fun cancelTicks(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            alarmManager.cancel(createTickPendingIntent(context))
        }

        private fun createTickPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, MartianClockWidgetProvider::class.java).apply {
                action = ACTION_TICK
            }
            return PendingIntent.getBroadcast(
                context,
                1001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleNextTick(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        cancelTicks(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val state = MartianTime.now()
        for (appWidgetId in appWidgetIds) {
            renderWidget(context, appWidgetManager, appWidgetId, state)
        }
        scheduleNextTick(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        renderWidget(context, appWidgetManager, appWidgetId, MartianTime.now())
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED -> {
                updateAllWidgets(context)
                scheduleNextTick(context)
            }
        }
    }
}
