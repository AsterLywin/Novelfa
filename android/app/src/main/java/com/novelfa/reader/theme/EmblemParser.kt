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
// thousands of points (Shadow Slave emblems especially), and the
// getter used to re-tokenize + re-parse on EVERY access. Expanding
// a picker category composed ~10 rows at once, each parsing its
// emblem on the main thread mid-animation — the heavy category
// expand lag Aster reported 2026-12-16. Parse once per theme id.
private val emblemCache = java.util.concurrent.ConcurrentHashMap<String, Path>()

val CharacterTheme.emblemPath: Path?
    get() = if (emblemData.isBlank()) null
    else emblemCache.getOrPut(id) { parseEmblemPath(emblemData) ?: Path() }
        .takeIf { !it.isEmpty }

/**
 * Minimal WPF PathGeometry parser for the character emblems.
 * Supports M (move), L (line), C (cubic bezier), Z (close) commands
 * with comma/space-separated coordinates. The F0/F1 fill-rule prefix
 * is ignored (we always use the non-zero winding).
 */
fun parseEmblemPath(data: String): Path? {
    if (data.isBlank()) return null
    val path = Path()
    // Tokenize: commands and numbers
    val tokens = Regex("[MLCZmlcz]|-?\\d+\\.?\\d*").findAll(data).map { it.value }.toList()
    // Truncated data used to throw IndexOutOfBoundsException from the
    // callers' composition (CharacterThemes.emblemPath, ParticleLayer),
    // crashing the screen on a single typo'd emblem string. A malformed
    // path is now invalid (null) instead of a crash.
    fun numAt(index: Int): Float? =
        tokens.getOrNull(index)?.toFloatOrNull()
    var i = 0
    var cx = 0f
    var cy = 0f
    while (i < tokens.size) {
        when (tokens[i].uppercase()) {
            "M" -> {
                cx = numAt(i + 1) ?: return null
                cy = numAt(i + 2) ?: return null
                path.moveTo(cx, cy)
                i += 3
            }
            "L" -> {
                cx = numAt(i + 1) ?: return null
                cy = numAt(i + 2) ?: return null
                path.lineTo(cx, cy)
                i += 3
            }
            "C" -> {
                val x1 = numAt(i + 1) ?: return null
                val y1 = numAt(i + 2) ?: return null
                val x2 = numAt(i + 3) ?: return null
                val y2 = numAt(i + 4) ?: return null
                cx = numAt(i + 5) ?: return null
                cy = numAt(i + 6) ?: return null
                path.cubicTo(x1, y1, x2, y2, cx, cy)
                i += 7
            }
            "Z" -> {
                path.close()
                i += 1
            }
            else -> i += 1 // Skip F0/F1 and unknown tokens
        }
    }
    return path
}
