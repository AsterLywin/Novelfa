package com.novelfa.reader.reader

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Quote card (2026-12-13, Aster's design iterations): a shareable
 * 1080x1350 (4:5) image of a passage — gradient or blurred-cover
 * background, diamond lattice, double frame with corner flourishes,
 * glass panel, a generic «نقل‌قول» text badge on the panel edge
 * (a quote glyph was tried and rejected), auto-sized Vazirmatn
 * quote, book + user-typed speaker, wordmark. Rendered with plain Canvas so
 * the preview and the shared file are the same bitmap.
 */
internal enum class QuoteCardStyle { MIDNIGHT, PAPER, CRIMSON, COVER }

internal data class QuoteCardData(
    val text: String,
    /**
     * First line under the quote, prefilled with the book title but
     * fully editable — the user may put anything there, or clear it.
     */
    val bookTitle: String,
    /**
     * Second line under the quote (optional): typically who said
     * it, but equally free-form.
     */
    val speaker: String = "",
    /** Marker decorating the second line; "" means none. */
    val speakerMarker: String = "—",
    val badgeLabel: String,
    val wordmark: String,
    val coverPath: String? = null
)

/** Markers the user can pick for the second footer line. */
internal val QUOTE_SPEAKER_MARKERS: List<String> = listOf("—", "✦", "❝", "«»", "•", "")

/** Applies [marker] to the second footer line's [text]. */
internal fun formatSpeakerLine(marker: String, text: String): String {
    val t = text.trim()
    if (t.isEmpty()) return ""
    return when (marker) {
        "" -> t
        "«»" -> "«$t»"
        // Decorative markers flank both ends (Aster 2026-12-13:
        // the star sat only on one side and looked unbalanced);
        // dash and quote mark stay as a leading attribution sign.
        "✦", "•" -> "$marker $t $marker"
        else -> "$marker $t"
    }
}

/**
 * Vertical layout of the footer lines under the ornament, as top
 * offsets from the ornament's y. The zone between ornament and
 * wordmark fits two lines; with only one line filled it is
 * centred in the zone instead of leaving the other line's slot
 * visibly empty (user report 2026-12-13), and with none the
 * ornament itself drops to the zone's centre (handled by caller
 * via [quoteOrnamentOffsetY]).
 */
internal fun quoteFooterLineOffsets(lineCount: Int): List<Float> = when (lineCount) {
    0 -> emptyList()
    1 -> listOf(83f)
    else -> listOf(44f, 122f)
}

/** Ornament y offset from its two-line position, by line count. */
internal fun quoteOrnamentOffsetY(lineCount: Int): Float = if (lineCount == 0) 70f else 0f

/** First strong-directional character decides; digits/punct are neutral. */
fun isRtlText(text: String): Boolean {
    for (c in text) {
        when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE -> return false
        }
    }
    return false
}

private class Palette(
    val top: Int, val mid: Int, val bot: Int,
    val text: Int, val accent: Int, val muted: Int, val panel: Int
)

private fun rgb(r: Int, g: Int, b: Int) = Color.rgb(r, g, b)
private fun argb(a: Int, c: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

private fun palette(style: QuoteCardStyle): Palette = when (style) {
    QuoteCardStyle.PAPER -> Palette(
        rgb(250, 244, 231), rgb(244, 233, 210), rgb(233, 216, 184),
        rgb(46, 34, 22), rgb(160, 110, 44), rgb(124, 106, 82),
        Color.argb(14, 120, 84, 40)
    )
    QuoteCardStyle.CRIMSON -> Palette(
        rgb(64, 14, 26), rgb(38, 8, 17), rgb(14, 3, 8),
        rgb(250, 238, 232), rgb(226, 183, 100), rgb(206, 164, 170),
        Color.argb(10, 255, 255, 255)
    )
    else -> Palette( // MIDNIGHT, and COVER's text scheme
        rgb(16, 24, 58), rgb(9, 13, 34), rgb(4, 6, 14),
        rgb(245, 240, 230), rgb(212, 175, 55), rgb(158, 168, 196),
        Color.argb(10, 255, 255, 255)
    )
}

internal object QuoteCard {
    const val WIDTH = 1080
    const val HEIGHT = 1350

    fun render(context: Context, data: QuoteCardData, style: QuoteCardStyle): Bitmap {
        val p = palette(style)
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bold = typeface(context, "fonts/Vazirmatn-Bold.ttf")
        val regular = typeface(context, "fonts/Vazirmatn-Regular.ttf")

        drawBackground(canvas, p, data, style)
        drawGlowAndLattice(canvas, p)
        drawVignette(canvas)
        drawFrame(canvas, p)
        drawPanel(canvas, p)
        drawBadge(canvas, p, bold, data.badgeLabel, style)
        drawQuote(canvas, p, bold, data.text)
        val footerLines = footerLines(data)
        drawOrnament(canvas, p, quoteOrnamentOffsetY(footerLines.size))
        drawFooter(canvas, p, bold, regular, data, footerLines)
        return bmp
    }

    private fun typeface(context: Context, asset: String): Typeface =
        runCatching { Typeface.createFromAsset(context.assets, asset) }
            .getOrDefault(Typeface.DEFAULT_BOLD)

    private fun drawBackground(
        canvas: Canvas, p: Palette, data: QuoteCardData, style: QuoteCardStyle
    ) {
        val cover = if (style == QuoteCardStyle.COVER) loadCoverBlur(data.coverPath) else null
        if (cover != null) {
            canvas.drawBitmap(cover, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.drawColor(Color.argb(148, 5, 7, 16))
        } else {
            val paint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, HEIGHT.toFloat(),
                    intArrayOf(p.top, p.mid, p.bot),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        }
    }

    /** Downscale to a thumbnail and back up: a cheap, soft blur. */
    private fun loadCoverBlur(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val src = runCatching { BitmapFactory.decodeFile(path) }.getOrNull() ?: return null
        // Center-crop to 4:5 first so the cover is not stretched.
        val targetRatio = WIDTH.toFloat() / HEIGHT
        val srcRatio = src.width.toFloat() / src.height
        val cropW: Int
        val cropH: Int
        if (srcRatio > targetRatio) {
            cropH = src.height
            cropW = (src.height * targetRatio).toInt()
        } else {
            cropW = src.width
            cropH = (src.width / targetRatio).toInt()
        }
        val cropped = Bitmap.createBitmap(
            src, (src.width - cropW) / 2, (src.height - cropH) / 2, cropW, cropH
        )
        val tiny = Bitmap.createScaledBitmap(cropped, 54, 68, true)
        return Bitmap.createScaledBitmap(tiny, WIDTH, HEIGHT, true)
    }

    private fun drawGlowAndLattice(canvas: Canvas, p: Palette) {
        fun glow(cx: Float, cy: Float, radius: Float, alpha: Int) {
            val paint = Paint().apply {
                shader = RadialGradient(
                    cx, cy, radius,
                    intArrayOf(argb(alpha, p.accent), argb(0, p.accent)),
                    null, Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, radius, paint)
        }
        glow(WIDTH / 2f, -10f, 560f, 52)
        glow(-30f, HEIGHT - 140f, 420f, 26)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val step = 92
        var gy = 0
        while (gy <= HEIGHT + step) {
            var gx = 0
            while (gx <= WIDTH + step) {
                val dist = hypot(gx - WIDTH / 2.0, gy - HEIGHT / 2.0) / (WIDTH * 0.72)
                val a = (20 * max(0.0, min(1.0, dist - 0.25))).toInt()
                if (a > 2) {
                    paint.color = argb(a, p.accent)
                    diamond(canvas, gx.toFloat(), gy.toFloat(), 5f, paint)
                }
                gx += step
            }
            gy += step
        }
    }

    private fun drawVignette(canvas: Canvas) {
        val paint = Paint().apply {
            shader = RadialGradient(
                WIDTH / 2f, HEIGHT / 2f, HEIGHT * 0.72f,
                intArrayOf(Color.TRANSPARENT, Color.argb(110, 0, 0, 0)),
                floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
    }

    private fun diamond(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        val path = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + r, cy)
            lineTo(cx, cy + r)
            lineTo(cx - r, cy)
            close()
        }
        canvas.drawPath(path, paint)
    }

    private fun drawFrame(canvas: Canvas, p: Palette) {
        // Sharp double frame: corner diamonds sit exactly on the
        // corner intersection so both lines meet under them.
        // Rounded corners left the diamonds floating outside the
        // arc (Aster's correction 2026-12-13).
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = argb(200, p.accent)
            strokeWidth = 3f
        }
        canvas.drawRoundRect(RectF(44f, 44f, WIDTH - 44f, HEIGHT - 44f), 6f, 6f, stroke)
        stroke.color = argb(70, p.accent)
        stroke.strokeWidth = 1f
        canvas.drawRoundRect(RectF(60f, 60f, WIDTH - 60f, HEIGHT - 60f), 4f, 4f, stroke)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val corners = listOf(
            floatArrayOf(44f, 44f, 1f, 1f),
            floatArrayOf(WIDTH - 44f, 44f, -1f, 1f),
            floatArrayOf(44f, HEIGHT - 44f, 1f, -1f),
            floatArrayOf(WIDTH - 44f, HEIGHT - 44f, -1f, -1f)
        )
        for ((cx, cy, sx, sy) in corners) {
            fill.color = argb(255, p.accent)
            diamond(canvas, cx, cy, 13f, fill)
            fill.color = argb(200, p.accent)
            diamond(canvas, cx + sx * 104, cy, 6f, fill)
            diamond(canvas, cx, cy + sy * 104, 6f, fill)
        }
    }

    private fun drawPanel(canvas: Canvas, p: Palette) {
        val rect = RectF(104f, 300f, WIDTH - 104f, 930f)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = p.panel
        }
        canvas.drawRoundRect(rect, 36f, 36f, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = argb(64, p.accent)
            strokeWidth = 2f
        }
        canvas.drawRoundRect(rect, 36f, 36f, stroke)
    }

    private fun drawBadge(
        canvas: Canvas, p: Palette, bold: Typeface, label: String, style: QuoteCardStyle
    ) {
        val cy = 300f
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 40f
            color = argb(255, p.accent)
            textAlign = Paint.Align.CENTER
        }
        val bw = textPaint.measureText(label) + 110f
        val bh = 84f
        val rect = RectF(WIDTH / 2f - bw / 2, cy - bh / 2, WIDTH / 2f + bw / 2, cy + bh / 2)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = if (style == QuoteCardStyle.COVER) rgb(10, 13, 30) else p.mid
        }
        canvas.drawRoundRect(rect, bh / 2, bh / 2, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            color = argb(255, p.accent)
            strokeWidth = 3f
        }
        canvas.drawRoundRect(rect, bh / 2, bh / 2, stroke)
        stroke.color = argb(110, p.accent)
        stroke.strokeWidth = 1f
        canvas.drawRoundRect(
            RectF(rect.left + 8, rect.top + 8, rect.right - 8, rect.bottom - 8),
            bh / 2 - 8, bh / 2 - 8, stroke
        )
        // Double-diamond ornament flanking the label (Aster's pick
        // 2026-12-13 over star / line-dot / ring variants): a large
        // diamond toward the text, a smaller faded one toward the edge.
        val diamondPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
        }
        for (sx in intArrayOf(-1, 1)) {
            val ox = WIDTH / 2f + sx * (bw / 2 - 36)
            diamondPaint.color = argb(255, p.accent)
            diamond(canvas, ox - sx * 8, cy, 8f, diamondPaint)
            diamondPaint.color = argb(170, p.accent)
            diamond(canvas, ox + sx * 12, cy, 5f, diamondPaint)
        }
        val fm = textPaint.fontMetrics
        canvas.drawText(label, WIDTH / 2f, cy - (fm.ascent + fm.descent) / 2, textPaint)
    }

    private fun drawQuote(canvas: Canvas, p: Palette, bold: Typeface, text: String) {
        val maxW = WIDTH - 300
        val maxH = 470
        var size = 78f
        var layout: StaticLayout
        while (true) {
            layout = quoteLayout(text, bold, size, maxW, p.text)
            if (layout.height <= maxH || size <= 38f) break
            size -= 4f
        }
        canvas.save()
        canvas.translate((WIDTH - maxW) / 2f, 632f - layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun quoteLayout(
        text: String, bold: Typeface, size: Float, width: Int, color: Int
    ): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = size
            this.color = color
            setShadowLayer(6f, 0f, 3f, Color.argb(70, 0, 0, 0))
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(size * 0.62f, 1f)
            .setIncludePad(false)
            .build()
    }

    /**
     * The non-blank footer lines in order, second line already
     * decorated with its marker. Either field may hold anything
     * (book name, speaker, …) or be left empty.
     */
    private fun footerLines(data: QuoteCardData): List<String> = listOf(
        data.bookTitle.trim(),
        formatSpeakerLine(data.speakerMarker, data.speaker)
    ).filter { it.isNotEmpty() }

    private fun drawOrnament(canvas: Canvas, p: Palette, offsetY: Float) {
        // Layered center diamond (outline + solid core), straight
        // rules, and graduated diamonds at both ends, large to
        // small (Aster's pick 2026-12-13: the dots variant, but
        // with diamonds instead of dots).
        val oy = 1006f + offsetY
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb(230, p.accent)
            strokeWidth = 3f
        }
        canvas.drawLine(WIDTH / 2f - 210, oy, WIDTH / 2f - 42, oy, line)
        canvas.drawLine(WIDTH / 2f + 42, oy, WIDTH / 2f + 210, oy, line)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (sx in intArrayOf(-1, 1)) {
            fill.color = argb(235, p.accent)
            diamond(canvas, WIDTH / 2f + sx * 232, oy, 7f, fill)
            fill.color = argb(160, p.accent)
            diamond(canvas, WIDTH / 2f + sx * 256, oy, 4.5f, fill)
        }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = argb(255, p.accent)
            strokeWidth = 3f
        }
        val cx = WIDTH / 2f
        val path = Path().apply {
            moveTo(cx, oy - 18)
            lineTo(cx + 18, oy)
            lineTo(cx, oy + 18)
            lineTo(cx - 18, oy)
            close()
        }
        canvas.drawPath(path, outline)
        fill.color = argb(255, p.accent)
        diamond(canvas, cx, oy, 8f, fill)
    }

    private fun centeredLine(
        canvas: Canvas, text: String, typeface: Typeface, size: Float,
        color: Int, topY: Float, maxW: Int
    ) {
        if (text.isBlank()) return
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = size
            this.color = color
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(1)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate((WIDTH - maxW) / 2f, topY)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawFooter(
        canvas: Canvas, p: Palette, bold: Typeface, regular: Typeface,
        data: QuoteCardData, lines: List<String>
    ) {
        // Lines are laid out by how many are actually filled: a
        // single line centres in the zone and takes the prominent
        // style, whichever field it came from; two lines keep the
        // bold-first / muted-second hierarchy.
        val oy = 1006f
        val offsets = quoteFooterLineOffsets(lines.size)
        lines.forEachIndexed { i, line ->
            if (i == 0) {
                centeredLine(canvas, line, bold, 46f, p.text, oy + offsets[i], WIDTH - 240)
            } else {
                centeredLine(canvas, line, regular, 35f, p.muted, oy + offsets[i], WIDTH - 240)
            }
        }

        // Wordmark flanked by lines + diamonds.
        val wy = HEIGHT - 150f
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold
            textSize = 38f
            color = argb(255, p.accent)
            textAlign = Paint.Align.CENTER
        }
        val tw = paint.measureText(data.wordmark)
        val lineY = wy + 26
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = argb(170, p.accent)
            strokeWidth = 2f
        }
        canvas.drawLine(WIDTH / 2f - tw / 2 - 150, lineY, WIDTH / 2f - tw / 2 - 34, lineY, line)
        canvas.drawLine(WIDTH / 2f + tw / 2 + 34, lineY, WIDTH / 2f + tw / 2 + 150, lineY, line)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = argb(200, p.accent)
        }
        diamond(canvas, WIDTH / 2f - tw / 2 - 168, lineY, 6f, fill)
        diamond(canvas, WIDTH / 2f + tw / 2 + 168, lineY, 6f, fill)
        val fm = paint.fontMetrics
        canvas.drawText(data.wordmark, WIDTH / 2f, wy + 26 - (fm.ascent + fm.descent) / 2, paint)
    }

    /** Saves to Pictures/Novelfa via MediaStore (no permission, minSdk 29). */
    fun saveToGallery(context: Context, bitmap: Bitmap): Uri? {
        val name = "novelfa-quote-" + System.currentTimeMillis() + ".png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/Novelfa"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null
        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: false
        }.getOrDefault(false)
        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    /** Share intent via a cache file + FileProvider (cache-path in file_paths.xml). */
    fun shareIntent(context: Context, bitmap: Bitmap): Intent? {
        val dir = File(context.cacheDir, "quote_cards").apply { mkdirs() }
        val file = File(dir, "novelfa-quote-" + System.currentTimeMillis() + ".png")
        val ok = runCatching {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.isSuccess
        if (!ok) return null
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return null
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
