package com.ftapps.pathayam.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.ftapps.pathayam.MainActivity
import com.ftapps.pathayam.PathayamApp
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.main.Routes
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class BuyListWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        scope.launch {
            try {
                render(context, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "Widget"
        private const val MAX_LINES = 10
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BuyListWidget::class.java))
            if (ids.isEmpty()) return
            scope.launch { render(context.applicationContext, manager, ids) }
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val views = RemoteViews(context.packageName, R.layout.widget_buy_list)
            val open = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, Routes.BUY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
            val content = runCatching { load(context) }.onFailure { AppLog.w(TAG, "Widget refresh failed", it) }.getOrNull()
            if (content == null) {
                views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
                views.setTextViewText(R.id.widget_count, "")
                views.setTextViewText(R.id.widget_lines, context.getString(R.string.widget_sign_in))
            } else {
                views.setTextViewText(R.id.widget_title, content.householdName)
                views.setTextViewText(R.id.widget_count, context.resources.getQuantityString(R.plurals.widget_count, content.items.size, content.items.size))
                views.setTextViewText(
                    R.id.widget_lines,
                    if (content.items.isEmpty()) context.getString(R.string.widget_empty)
                    else content.items.take(MAX_LINES).joinToString("\n") { line(it) } +
                        if (content.items.size > MAX_LINES) "\n" + context.getString(R.string.widget_more, content.items.size - MAX_LINES) else "",
                )
            }
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun line(item: Item): String {
            val urgent = if (item.urgent) "⚡ " else "• "
            val qty = if (item.neededQuantity > 0) " – ${Units.format(item.neededQuantity)} ${item.unit}" else ""
            return urgent + item.name + qty
        }

        private data class Content(val householdName: String, val items: List<Item>)

        private suspend fun load(context: Context): Content? {
            val user = FirebaseAuth.getInstance().currentUser ?: return null
            val app = context.applicationContext as PathayamApp
            val prefs = app.container.prefs
            val profile = withTimeoutOrNull(10_000) { Fs.user(user.uid).get().await() } ?: return null
            @Suppress("UNCHECKED_CAST")
            val ids = (profile.get("householdIds") as? List<String>).orEmpty()
            val hid = (prefs.widgetHouseholdNow().takeIf { it in ids } ?: prefs.lastHouseholdId.first()?.takeIf { it in ids } ?: ids.firstOrNull()) ?: return null
            val household = withTimeoutOrNull(10_000) { Fs.household(hid).get().await() } ?: return null
            val items = withTimeoutOrNull(10_000) { Fs.items(hid).whereEqualTo("onBuyList", true).get().await() }
                ?.documents?.map(Item::from).orEmpty()
                .filter { !it.isDeleted && !it.archived }
                .sortedWith(compareByDescending<Item> { it.urgent }.thenBy { it.name.lowercase() })
            return Content(household.getString("name").orEmpty(), items)
        }
    }
}
