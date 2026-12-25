package io.github.noctis.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.github.noctis.R
import io.github.noctis.ui.FeatureRoute
import io.github.noctis.ui.FreezeDrawerActivity
import io.github.noctis.ui.MainActivity
import io.github.noctis.ui.ShortcutLaunchActivity

/**
 * 4x1 Desktop Quick Control Bar Widget:
 * One-tap access to Smart Freeze Search, Safe One-Key Boost, Freeze All, and Process Manager.
 */
class QuickControlWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val searchPi = PendingIntent.getActivity(
            context,
            2001,
            Intent(context, FreezeDrawerActivity::class.java).apply {
                action = FreezeDrawerActivity.ACTION_OPEN_DRAWER
                putExtra(FreezeDrawerActivity.EXTRA_EXPAND_SEARCH, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            flags
        )
        val boostPi = PendingIntent.getActivity(
            context,
            2002,
            Intent(context, ShortcutLaunchActivity::class.java).apply {
                action = ShortcutLaunchActivity.ACTION_ONE_KEY_BOOST
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            flags
        )
        val freezePi = PendingIntent.getActivity(
            context,
            2003,
            Intent(context, ShortcutLaunchActivity::class.java).apply {
                action = ShortcutLaunchActivity.ACTION_FREEZE_ALL
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            flags
        )
        val processPi = PendingIntent.getActivity(
            context,
            2004,
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_ROUTE, FeatureRoute.PROCESS_MANAGE.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            flags
        )

        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_quick_control).apply {
                setOnClickPendingIntent(R.id.btn_widget_search_freeze, searchPi)
                setOnClickPendingIntent(R.id.btn_widget_boost, boostPi)
                setOnClickPendingIntent(R.id.btn_widget_freeze_all, freezePi)
                setOnClickPendingIntent(R.id.btn_widget_process, processPi)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
