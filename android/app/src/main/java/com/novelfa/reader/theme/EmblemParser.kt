package com.novelfa.reader.theme
import com.novelfa.reader.domain.CharacterTheme
import com.novelfa.reader.domain.CharacterThemes

import androidx.compose.ui.graphics.Path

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
fun prewarmEmblems(themes: List<CharacterTheme>) {
    for (theme in themes) {
        if (theme.emblemData.isNotBlank() && !emblemCache.containsKey(theme.id)) {
            emblemCache.getOrPut(theme.id) {
                parseEmblemPath(theme.emblemData) ?: Path()
            }
        }
    }
}

/** Test hook: is this theme's emblem already parsed and cached? */
internal fun isEmblemCached(id: String): Boolean = emblemCache.containsKey(id)

/**
 * Minimal WPF PathGeometry parser for the character emblems.
 * Supports M (move), L (line), C (cubic bezier), Z (close) commands
 * with comma/space-separated coordinates. The F0/F1 fill-rule prefix
 * is ignored (we always use the non-zero winding).
 *
 * Single-pass scanner, no Regex and no token list: the old
 * Regex.findAll(...).toList() allocated ~48k token strings for the
 * Shadow Slave category alone before parsing even started.
 * Malformed/truncated data returns null instead of throwing.
 */
fun parseEmblemPath(data: String): Path? {
    if (data.isBlank()) return null
    val path = Path()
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

    while (i < n) {
        val c = data[i]
        when (c) {
            'M', 'm', 'L', 'l' -> {
                i++
                val x = number() ?: return null
                val y = number() ?: return null
                if (c == 'M' || c == 'm') path.moveTo(x, y) else path.lineTo(x, y)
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
            }
            'Z', 'z' -> { path.close(); i++ }
            else -> i++ // separators, F0/F1 prefix, stray tokens
        }
    }
    return path
}
