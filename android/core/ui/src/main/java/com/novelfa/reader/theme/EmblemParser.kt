package com.novelfa.reader.theme
import com.novelfa.reader.domain.CharacterTheme
import com.novelfa.reader.domain.CharacterThemes

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType

/**
 * Parsed emblem path for a character theme. This is a Compose Path,
 * so it lives here in theme as an extension on the domain data class
 * rather than as a member: call sites read it exactly as before
 * (`theme.emblemPath`), null when emblemData is empty/invalid.
 */
// Parsed-emblem cache: emblemData strings run to tens of KB with
// thousands of points (Shadow Slave emblems especially: 7 emblems,
// 177 KB, ~48k tokens), and the getter used to re-tokenize + re-parse
// on EVERY access. Parse once per theme id.
private val emblemCache = java.util.concurrent.ConcurrentHashMap<String, Path>()

val CharacterTheme.emblemPath: Path?
    get() = if (emblemData.isBlank()) null
    else emblemCache.getOrPut(id) { parseEmblemPath(emblemData) ?: Path() }
        .takeIf { !it.isEmpty }

/**
 * Parse every theme's emblem into the cache ahead of first use.
 * First-expanding a picker category used to parse that category's
 * emblems on the main thread mid expand-animation (Aster 2026-12-17:
 * first tap on Shadow Slave lagged / seemed not to open, then fine —
 * the cache was warm from then on). Callers run this off the main
 * thread when the picker opens, so the first expand only composes
 * rows with ready paths. Idempotent; already-cached ids are skipped.
 */
internal fun prewarmEmblems(themes: List<CharacterTheme>) {
    for (theme in themes) {
        if (theme.emblemData.isNotBlank() && !emblemCache.containsKey(theme.id)) {
            emblemCache.getOrPut(theme.id) {
                parseEmblemPath(theme.emblemData) ?: Path()
            }
        }
    }
}

/** Test hook: is this theme's emblem already parsed and cached? */
fun isEmblemCached(id: String): Boolean = emblemCache.containsKey(id)

/**
 * Minimal WPF PathGeometry parser for the character emblems.
 * Supports M (move), L (line), C (cubic bezier), Q (quadratic
 * bezier), A (elliptical arc, sampled to line segments) and
 * Z (close) commands with comma/space-separated coordinates.
 * The F0/F1 fill-rule prefix is honored: F0 = even-odd (WPF
 * FillRule.EvenOdd), F1/absent = non-zero winding. Ignoring it
 * filled the holes of F0 emblems (natsumi, meme, mayoi…) —
 * verified against an SVG/Chromium sheet 2026-12-18. Q/A arrived
 * with upstream 07f935c's glyph
 * set (snake_coil, cat_paw, snail_shell…); without A the older
 * orb/coin glyphs silently parsed to (near-)empty paths.
 *
 * Single-pass scanner, no Regex and no token list: the old
 * Regex.findAll(...).toList() allocated ~48k token strings for the
 * Shadow Slave category alone before parsing even started.
 * Malformed/truncated data returns null instead of throwing.
 */
internal fun parseEmblemPath(data: String): Path? {
    if (data.isBlank()) return null
    val path = Path()
    if (data.trimStart().startsWith("F0")) {
        path.fillType = PathFillType.EvenOdd
    }
    val n = data.length
    var i = 0

    // Reads one number at/after i (skipping separators); advances i
    // past it. Null when no number remains before the next command.
    fun number(): Float? {
        while (i < n && (data[i] == ' ' || data[i] == ',' || data[i] == '\n' || data[i] == '\t')) i++
        if (i >= n) return null
        var sign = 1f
        if (data[i] == '-') { sign = -1f; i++ } else if (data[i] == '+') i++
        var value = 0f
        var digits = 0
        while (i < n && data[i] in '0'..'9') {
            value = value * 10f + (data[i] - '0')
            i++; digits++
        }
        if (i < n && data[i] == '.') {
            i++
            var scale = 0.1f
            while (i < n && data[i] in '0'..'9') {
                value += (data[i] - '0') * scale
                scale *= 0.1f
                i++; digits++
            }
        }
        if (digits == 0) return null
        return sign * value
    }

    // Current point + subpath start, for Q/A endpoint math and Z.
    var curX = 0f
    var curY = 0f
    var startX = 0f
    var startY = 0f

    while (i < n) {
        val c = data[i]
        when (c) {
            'M', 'm', 'L', 'l' -> {
                i++
                val x = number() ?: return null
                val y = number() ?: return null
                if (c == 'M' || c == 'm') {
                    path.moveTo(x, y)
                    startX = x; startY = y
                } else {
                    path.lineTo(x, y)
                }
                curX = x; curY = y
            }
            'C', 'c' -> {
                i++
                val x1 = number() ?: return null
                val y1 = number() ?: return null
                val x2 = number() ?: return null
                val y2 = number() ?: return null
                val x = number() ?: return null
                val y = number() ?: return null
                path.cubicTo(x1, y1, x2, y2, x, y)
                curX = x; curY = y
            }
            'Q', 'q' -> {
                i++
                val x1 = number() ?: return null
                val y1 = number() ?: return null
                val x = number() ?: return null
                val y = number() ?: return null
                path.quadraticBezierTo(x1, y1, x, y)
                curX = x; curY = y
            }
            'A', 'a' -> {
                i++
                val rx = number() ?: return null
                val ry = number() ?: return null
                val rot = number() ?: return null
                val largeArc = (number() ?: return null) != 0f
                val sweep = (number() ?: return null) != 0f
                val x = number() ?: return null
                val y = number() ?: return null
                arcTo(path, curX, curY, rx, ry, rot, largeArc, sweep, x, y)
                curX = x; curY = y
            }
            'Z', 'z' -> {
                path.close(); i++
                curX = startX; curY = startY
            }
            else -> i++ // separators, F0/F1 prefix, stray tokens
        }
    }
    return path
}

/**
 * Elliptical arc from (x1, y1) to (x2, y2) — SVG endpoint-to-center
 * conversion (spec F.6.5), sampled into line segments of at most
 * 15 degrees. Glyph/emblem arcs are small (<= 100 units), so the
 * sampling is visually exact at every size these paths are drawn.
 */
private fun arcTo(
    path: Path,
    x1: Float, y1: Float,
    rxIn: Float, ryIn: Float,
    rotDeg: Float,
    largeArc: Boolean,
    sweep: Boolean,
    x2: Float, y2: Float
) {
    var rx = kotlin.math.abs(rxIn)
    var ry = kotlin.math.abs(ryIn)
    if (rx == 0f || ry == 0f || (x1 == x2 && y1 == y2)) {
        path.lineTo(x2, y2)
        return
    }
    val phi = Math.toRadians(rotDeg.toDouble())
    val cosPhi = kotlin.math.cos(phi)
    val sinPhi = kotlin.math.sin(phi)
    val dx = (x1 - x2) / 2.0
    val dy = (y1 - y2) / 2.0
    val x1p = cosPhi * dx + sinPhi * dy
    val y1p = -sinPhi * dx + cosPhi * dy
    // Scale radii up if too small to reach the endpoint.
    val lambda = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry)
    if (lambda > 1.0) {
        val f = kotlin.math.sqrt(lambda).toFloat()
        rx *= f; ry *= f
    }
    val rx2 = rx.toDouble() * rx
    val ry2 = ry.toDouble() * ry
    val num = rx2 * ry2 - rx2 * y1p * y1p - ry2 * x1p * x1p
    val den = rx2 * y1p * y1p + ry2 * x1p * x1p
    var co = if (den == 0.0) 0.0 else kotlin.math.sqrt(maxOf(0.0, num / den))
    if (largeArc == sweep) co = -co
    val cxp = co * rx * y1p / ry
    val cyp = -co * ry * x1p / rx
    val cx = cosPhi * cxp - sinPhi * cyp + (x1 + x2) / 2.0
    val cy = sinPhi * cxp + cosPhi * cyp + (y1 + y2) / 2.0

    fun angle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
        val dot = ux * vx + uy * vy
        val len = kotlin.math.sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy))
        var a = kotlin.math.acos((dot / len).coerceIn(-1.0, 1.0))
        if (ux * vy - uy * vx < 0) a = -a
        return a
    }
    val startAngle = angle(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry)
    var sweepAngle = angle(
        (x1p - cxp) / rx, (y1p - cyp) / ry,
        (-x1p - cxp) / rx, (-y1p - cyp) / ry
    )
    if (!sweep && sweepAngle > 0) sweepAngle -= 2 * Math.PI
    if (sweep && sweepAngle < 0) sweepAngle += 2 * Math.PI
    val steps = maxOf(2, kotlin.math.ceil(kotlin.math.abs(sweepAngle) / (Math.PI / 12)).toInt())
    for (step in 1..steps) {
        val theta = startAngle + sweepAngle * step / steps
        val ex = rx * kotlin.math.cos(theta)
        val ey = ry * kotlin.math.sin(theta)
        path.lineTo(
            (cosPhi * ex - sinPhi * ey + cx).toFloat(),
            (sinPhi * ex + cosPhi * ey + cy).toFloat()
        )
    }
}
