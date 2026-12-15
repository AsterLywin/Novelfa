package com.novelfa.reader.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import com.novelfa.reader.MainActivity
import com.novelfa.reader.NovelfaApplication
import com.novelfa.reader.R
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.toBook
import com.novelfa.reader.domain.ReadingStats
import com.novelfa.reader.domain.progressPercent
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Continue-reading home-screen widget: last opened (non-private) book
 * cover/title/progress + today minutes and streak. Tap opens that book
 * via MainActivity EXTRA_OPEN_BOOK_ID.
 */
class ContinueReadingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = buildViews(context)
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_BOOK_ID = "com.novelfa.reader.OPEN_BOOK_ID"

        /** Refresh all widget instances (viewer close, library load). */
        fun requestUpdate(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, ContinueReadingWidget::class.java)
            )
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, ContinueReadingWidget::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }

        private suspend fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_continue_reading)
            val app = context.applicationContext as NovelfaApplication
            val book = runCatching {
                app.db.bookDao().allBooks().first()
                    .map { it.toBook() }
                    .filter { !it.isPrivate && !it.lastOpenedDate.isNullOrEmpty() }
                    .maxByOrNull { it.lastOpenedDate!! }
            }.getOrNull()
            val history = runCatching {
                PrefsStore(context).readingHistory.first()
            }.getOrDefault(emptyMap())
            val todayKey = ReadingStats.dateKey(Calendar.getInstance())
            val todayMin = (history[todayKey] ?: 0) / 60
            val streak = ReadingStats.streakDays(history, todayKey)

            views.setTextViewText(
                R.id.widget_stats,
                context.getString(R.string.widget_today_streak, todayMin, streak)
            )
            if (book == null) {
                views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_empty))
                views.setViewVisibility(R.id.widget_progress, View.GONE)
                views.setViewVisibility(R.id.widget_percent, View.GONE)
            } else {
                views.setTextViewText(R.id.widget_title, book.title)
                val pct = progressPercent(book).toInt().coerceIn(0, 100)
                views.setProgressBar(R.id.widget_progress, 100, pct, false)
                views.setTextViewText(R.id.widget_percent, "$pct٪")
                book.coverPath?.let { path ->
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        BitmapFactory.decodeFile(File(path).absolutePath, opts)
                    }.getOrNull()?.let { views.setImageViewBitmap(R.id.widget_cover, it) }
                }
            }
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                book?.let { putExtra(EXTRA_OPEN_BOOK_ID, it.id) }
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            return views
        }
    }
}
