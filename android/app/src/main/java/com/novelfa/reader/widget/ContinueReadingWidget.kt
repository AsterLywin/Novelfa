package com.novelfa.reader.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.novelfa.reader.MainActivity
import com.novelfa.reader.NovelfaApplication
import com.novelfa.reader.R
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.toBook
import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.domain.ReadingStats
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.progressPercent
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Continue-reading widget, size-adaptive:
 *  - small  (2x2): cover + title + percent
 *  - medium (4x2): last book + progress + today/streak
 *  - wide   (4x2+ wide): recent 3 books, each tap opens it
 *  - tall   (4x3+): last book + daily-goal bar + week/streak +
 *    rank + quick actions (library / stats)
 * API 31+ uses RemoteViews size map; older uses options on resize.
 */
class ContinueReadingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        refresh(context, manager, ids)

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle
    ) = refresh(context, manager, intArrayOf(id))

    private fun refresh(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val data = load(context)
                ids.forEach { id ->
                    manager.updateAppWidget(id, viewsFor(context, manager, id, data))
                }
            } finally {
                pending.finish()
            }
        }
    }

    private class Data(
        val recent: List<Book>,
        val todayMin: Int,
        val goalMin: Int,
        val weekMin: Int,
        val streak: Int,
        val rankName: String,
        val fa: Boolean
    )

    companion object {
        const val EXTRA_OPEN_BOOK_ID = "com.novelfa.reader.OPEN_BOOK_ID"
        const val EXTRA_OPEN_STATS = "com.novelfa.reader.OPEN_STATS"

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

        private suspend fun load(context: Context): Data {
            val app = context.applicationContext as NovelfaApplication
            val books = runCatching {
                app.db.bookDao().allBooks().first().map { it.toBook() }
                    .filter { !it.isPrivate }
            }.getOrDefault(emptyList())
            val recent = books.filter { !it.lastOpenedDate.isNullOrEmpty() }
                .sortedByDescending { it.lastOpenedDate }.take(3)
            val prefs = PrefsStore(context)
            val history = runCatching { prefs.readingHistory.first() }
                .getOrDefault(emptyMap())
            val goal = runCatching { prefs.smartDailyGoalMin.first() }.getOrDefault(30)
            val todayKey = ReadingStats.dateKey(Calendar.getInstance())
            val fa = context.resources.configuration.locales[0]?.language == "fa"
            val finished = books.count { progressPercent(it) >= 100.0 }
            val rank = RankService.Ranks[RankService.rankIndexForStatic(finished)]
            return Data(
                recent = recent,
                todayMin = (history[todayKey] ?: 0) / 60,
                goalMin = goal,
                weekMin = ReadingStats.lastDaysMinutes(history, todayKey, 7)
                    .sumOf { it.second },
                streak = ReadingStats.streakDays(history, todayKey),
                rankName = rank.displayName(!fa),
                fa = fa
            )
        }

        private fun viewsFor(
            context: Context, manager: AppWidgetManager, id: Int, d: Data
        ): RemoteViews {
            if (Build.VERSION.SDK_INT >= 31) {
                return RemoteViews(
                    mapOf(
                        SizeF(110f, 110f) to small(context, d),
                        SizeF(180f, 110f) to medium(context, d),
                        SizeF(250f, 110f) to wide(context, d),
                        SizeF(180f, 180f) to tall(context, d),
                        SizeF(250f, 180f) to tall(context, d)
                    )
                )
            }
            val o = manager.getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
            return when {
                h >= 170 -> tall(context, d)
                w >= 250 -> wide(context, d)
                w < 170 -> small(context, d)
                else -> medium(context, d)
            }
        }

        private fun openIntent(context: Context, bookId: String?, stats: Boolean = false) =
            PendingIntent.getActivity(
                context, (bookId?.hashCode() ?: if (stats) 7 else 0),
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                    bookId?.let { putExtra(EXTRA_OPEN_BOOK_ID, it) }
                    if (stats) putExtra(EXTRA_OPEN_STATS, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun pct(book: Book, fa: Boolean): String =
            "${progressPercent(book).toInt().coerceIn(0, 100)}٪".localizedDigits(fa)

        private fun cover(book: Book): Bitmap? = book.coverPath?.let { path ->
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                BitmapFactory.decodeFile(File(path).absolutePath, opts)
                    ?.let { rounded(it) }
            }.getOrNull()
        }

        private fun rounded(src: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val r = minOf(src.width, src.height) * 0.08f
            canvas.drawRoundRect(
                RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), r, r, paint
            )
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(src, 0f, 0f, paint)
            return out
        }

        private fun fillLast(
            context: Context, v: RemoteViews, d: Data, withProgress: Boolean
        ) {
            val book = d.recent.firstOrNull()
            if (book == null) {
                v.setTextViewText(R.id.widget_title, context.getString(R.string.widget_empty))
                if (withProgress) v.setViewVisibility(R.id.widget_progress, View.GONE)
                v.setViewVisibility(R.id.widget_percent, View.GONE)
            } else {
                v.setTextViewText(R.id.widget_title, book.title)
                if (withProgress) v.setProgressBar(
                    R.id.widget_progress, 100,
                    progressPercent(book).toInt().coerceIn(0, 100), false
                )
                v.setTextViewText(R.id.widget_percent, pct(book, d.fa))
                cover(book)?.let { v.setImageViewBitmap(R.id.widget_cover, it) }
            }
            v.setOnClickPendingIntent(
                R.id.widget_root, openIntent(context, book?.id)
            )
        }

        private fun small(context: Context, d: Data): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_continue_reading_small)
                .also { fillLast(context, it, d, withProgress = false) }

        private fun medium(context: Context, d: Data): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_continue_reading).also { v ->
                fillLast(context, v, d, withProgress = true)
                v.setTextViewText(
                    R.id.widget_stats,
                    context.getString(R.string.widget_today_streak, d.todayMin, d.streak)
                        .localizedDigits(d.fa)
                )
            }

        private fun wide(context: Context, d: Data): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_continue_reading_wide).also { v ->
                val covers = intArrayOf(R.id.widget_cover1, R.id.widget_cover2, R.id.widget_cover3)
                val titles = intArrayOf(R.id.widget_title1, R.id.widget_title2, R.id.widget_title3)
                val pcts = intArrayOf(R.id.widget_percent1, R.id.widget_percent2, R.id.widget_percent3)
                val roots = intArrayOf(R.id.widget_book1, R.id.widget_book2, R.id.widget_book3)
                for (i in 0..2) {
                    val book = d.recent.getOrNull(i)
                    if (book == null) {
                        v.setViewVisibility(roots[i], View.INVISIBLE)
                    } else {
                        v.setTextViewText(titles[i], book.title)
                        v.setTextViewText(pcts[i], pct(book, d.fa))
                        cover(book)?.let { v.setImageViewBitmap(covers[i], it) }
                        v.setOnClickPendingIntent(roots[i], openIntent(context, book.id))
                    }
                }
                v.setOnClickPendingIntent(R.id.widget_root, openIntent(context, null))
            }

        private fun tall(context: Context, d: Data): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_continue_reading_tall).also { v ->
                fillLast(context, v, d, withProgress = true)
                v.setTextViewText(
                    R.id.widget_goal,
                    context.getString(R.string.widget_goal, d.todayMin, d.goalMin)
                        .localizedDigits(d.fa)
                )
                v.setProgressBar(
                    R.id.widget_goal_progress, 100,
                    if (d.goalMin > 0) (d.todayMin * 100 / d.goalMin).coerceIn(0, 100) else 0,
                    false
                )
                v.setTextViewText(
                    R.id.widget_stats,
                    context.getString(R.string.widget_week_streak, d.weekMin, d.streak)
                        .localizedDigits(d.fa)
                )
                v.setTextViewText(
                    R.id.widget_rank,
                    context.getString(R.string.widget_rank, d.rankName)
                )
                v.setOnClickPendingIntent(
                    R.id.widget_action_library, openIntent(context, null)
                )
                v.setOnClickPendingIntent(
                    R.id.widget_action_stats, openIntent(context, null, stats = true)
                )
            }
    }
}
