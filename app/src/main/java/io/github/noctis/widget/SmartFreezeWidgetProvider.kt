package io.github.noctis.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import io.github.noctis.R
import io.github.noctis.ui.FreezeDrawerActivity

/**
 * Smart Freeze home-screen search widget:
 * Sleek translucent search pill on home screen (resizable 1x1 ~ 5x1).
 * Tapping opens FreezeDrawerActivity with search bar expanded & keyboard focused.
 */
class SmartFreezeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id ->
            val options = appWidgetManager.getAppWidgetOptions(id)
            updateWidget(context, appWidgetManager, id, options)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        updateWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    private fun updateWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        options: Bundle?
    ) {
        val intent = Intent(context, FreezeDrawerActivity::class.java).apply {
            action = FreezeDrawerActivity.ACTION_OPEN_DRAWER
            putExtra(FreezeDrawerActivity.EXTRA_EXPAND_SEARCH, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 120) ?: 120
        val showHintText = minWidthDp >= 120

        val views = RemoteViews(context.packageName, R.layout.widget_smart_freeze_search).apply {
            setOnClickPendingIntent(R.id.widget_search_container, pi)
            setViewVisibility(R.id.widget_search_hint, if (showHintText) View.VISIBLE else View.GONE)
        }
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}
