package com.novelfa.reader.theme
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.CharacterTheme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated character-theme particle layer — direct port of WPF
 * ThemeParticles.cs: per-kind count/size/duration/peak/rising/sway,
 * fade envelope (0 → peak → 0), rotation for petals/snow/leaves/ash,
 * wing-flap for butterflies (drawn from the character emblem path),
 * twinkle for sparkles, colors from the character palette
 * (accent / aura2 / text-or-accent), peak dimmed in light mode.
 * Shape-faithful to WPF: embers are flat solid dots (Ellipse
 * Width = Height = size, no glow halo); the sway/flap/twinkle/
 * flicker sines run at the WPF AutoReverse round-trip period
 * (2x the animation duration). `lowEnd` halves the particle
 * count (min 4), like WPF PerfHint.LowEnd.
 * ~30fps, hit-test invisible (pure Canvas draw).
 */
@Composable
fun ParticleLayer(
    type: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    theme: CharacterTheme? = null,
    light: Boolean = false,
    lowEnd: Boolean = false
) {
    if (!enabled || type.isBlank()) return
    // Upstream ThemeParticles.cs: the «سوبارو · غرور» (reif) theme burns
    // hotter — more, bigger, faster embers with a glowing core, a
    // flicker, and a heat glow along the bottom of the screen.
    val inferno = theme?.id == "reif" && type == "embers"
    val p = if (inferno) {
        KindParams(22, 4f, 10f, 5f, 12f, 0.9f, true, 26f, false, null)
    } else {
        paramsFor(type)
    }
    val pal = theme?.palette(light)
    // Windows: b1 = accent, b2 = aura2, b3 = light ? accent : text.
    val b1 = pal?.let { parseHex(it.accent, Color(0xFFA78BFA)) } ?: fallbackColors(type)[0]
    val b2 = pal?.let { parseHex(it.aura2, Color(0xFFDDD6FE)) } ?: fallbackColors(type)[1]
    val b3 = (pal?.let { parseHex(if (light) it.accent else it.text, Color.White) }
        ?: fallbackColors(type)[2])
    val peak = if (light) p.peak * 0.8f else p.peak
    val emblem = remember(theme, type) {
        if (type == "butterflies") theme?.emblemPath else null
    }
    val glyphs = remember(type) {
        p.glyph?.let { g -> GLYPH_DATA[g]?.let { parseEmblemPath(it) } }
    }
    val seeds = remember(type, inferno, lowEnd) {
        // WPF PerfHint.LowEnd: half the particles, at least 4.
        val count = if (lowEnd) maxOf(4, p.count / 2) else p.count
        List(count) { ParticleSeed(it, p) }
    }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(type) {
        while (true) {
            tick++
            delay(33)
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        val t = tick * 0.033f
        for (s in seeds) {
            drawSeed(s, p, t, emblem, glyphs, b1, b2, b3, peak, type, inferno)
        }
        if (inferno) {
            // Heat glow along the bottom (upstream AddInferno): a
            // vertical gradient, transparent at the top, accent at
            // 65%, aura2 at the bottom, pulsing 0.55 -> 1.0 over
            // 3.2s up and 3.2s down (sine ease, auto-reverse).
            val glowH = maxOf(120.dp.toPx(), size.height * 0.34f)
            val k = if (light) 0.55f else 1.0f
            val pulse = 0.775f + 0.225f * sin(2f * PI.toFloat() * t / 6.4f - PI.toFloat() / 2f)
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to b1.copy(alpha = 0f),
                    0.65f to b1.copy(alpha = (70f * k / 255f) * pulse),
                    1.0f to b2.copy(alpha = (130f * k / 255f) * pulse),
                    startY = size.height - glowH,
                    endY = size.height
                ),
                topLeft = Offset(0f, size.height - glowH),
                size = Size(size.width, glowH)
            )
        }
    }
}

/** Shadow Slave particle kinds — sizes in dp, not px (see drawSeed). */
private val SHADOW_SLAVE_KINDS = setOf(
    "threads", "shards", "souls", "whiteflames",
    "memoryshards", "warsparks", "feathers"
)

/** Per-kind parameters, verbatim from ThemeParticles.cs Build(). */
private data class KindParams(
    val count: Int,
    val sizeMin: Float,
    val sizeMax: Float,
    val durMin: Float,
    val durMax: Float,
    val peak: Float,
    val rising: Boolean,
    val swayAmp: Float,
    val rotates: Boolean,
    /** glyph name, "emblem" for butterflies, null for plain dots (embers). */
    val glyph: String?
)

private fun paramsFor(type: String) = when (type) {
    "embers" -> KindParams(12, 3f, 7f, 8f, 16f, 0.7f, true, 18f, false, null)
    "petals" -> KindParams(10, 11f, 19f, 13f, 24f, 0.75f, false, 46f, true, "petal")
    "sparkles" -> KindParams(10, 7f, 15f, 11f, 22f, 0.8f, true, 14f, false, "spark")
    "butterflies" -> KindParams(5, 17f, 27f, 16f, 28f, 0.75f, true, 60f, false, "emblem")
    "leaves" -> KindParams(16, 10f, 20f, 10f, 22f, 0.9f, false, 48f, true, "leaf")
    "ash" -> KindParams(22, 3f, 9f, 14f, 28f, 0.6f, false, 22f, true, "shard")
    "snow" -> KindParams(18, 5f, 11f, 12f, 24f, 0.85f, false, 28f, true, "snow")
    // Upstream d2850b8b adds coin (otto) and orb (julius) glyphs;
    // coins fall and spin, orbs drift up like sparkles.
    "coins" -> KindParams(12, 8f, 16f, 12f, 22f, 0.75f, false, 30f, true, "coin")
    "orbs" -> KindParams(10, 8f, 16f, 12f, 22f, 0.8f, true, 20f, false, "orb")
    // Shadow Slave kinds (Aster, 2026-12-16): Weaver threads rise,
    // shadow shards and memory shards fall/rotate, soul and white
    // flames rise, war sparks rise/rotate, feathers drift down.
    "threads" -> KindParams(10, 22f, 40f, 11f, 20f, 0.85f, true, 22f, false, "thread")
    "shards" -> KindParams(12, 18f, 36f, 10f, 18f, 0.8f, false, 20f, true, "crystal")
    "souls" -> KindParams(10, 26f, 48f, 11f, 20f, 0.85f, true, 24f, false, "soulflame")
    "whiteflames" -> KindParams(10, 26f, 48f, 11f, 20f, 0.85f, true, 24f, false, "whiteflame")
    "memoryshards" -> KindParams(11, 20f, 38f, 12f, 22f, 0.85f, false, 26f, true, "memoryshard")
    "warsparks" -> KindParams(14, 16f, 32f, 8f, 15f, 0.85f, true, 20f, true, "warspark")
    "feathers" -> KindParams(10, 24f, 44f, 14f, 26f, 0.8f, false, 44f, true, "feather")
    else -> KindParams(14, 6f, 12f, 12f, 20f, 0.75f, false, 24f, false, null)
}

/** Glyph path data (20x20 box), verbatim from CharacterThemes.glyphData. */
private val GLYPH_DATA = mapOf(
    "petal" to "F0 M10,1 C15,1 19,6 17,11 C15.5,15 12,17 10,19.5 C8,17 4.5,15 3,11 C1,6 5,1 10,1 Z",
    "leaf" to "F0 M10,1 C16,4 18,12 10,19 C2,12 4,4 10,1 Z M9.4,6 L10.6,6 L10.6,17 L9.4,17 Z",
    "spark" to "F0 M10,0 L12.2,7.8 L20,10 L12.2,12.2 L10,20 L7.8,12.2 L0,10 L7.8,7.8 Z",
    "shard" to "F0 M3,2 L14,1 L18,8 L15,18 L6,19 L1,10 Z",
    "snow" to "F1 M12.2,10 C12.2,11.22 11.22,12.2 10,12.2 C8.78,12.2 7.8,11.22 7.8,10 C7.8,8.78 8.78,7.8 10,7.8 C11.22,7.8 12.2,8.78 12.2,10 Z M9.15,19 L9.15,1 L10.85,1 L10.85,19 Z M1.78,13.76 L17.37,4.76 L18.22,6.24 L2.63,15.24 Z M2.63,4.76 L18.22,13.76 L17.37,15.24 L1.78,6.24 Z",
    // Upstream d2850b8b glyphs, verbatim from CharacterThemes.cs.
    "coin" to "F0 M0.5,10 A9.5,9.5 0 1 1 19.5,10 A9.5,9.5 0 1 1 0.5,10 Z M2.4,10 A7.6,7.6 0 1 1 17.6,10 A7.6,7.6 0 1 1 2.4,10 Z M10,4.8 L15.2,10 L10,15.2 L4.8,10 Z",
    "thread" to "F0 M10.9,2.0 L12.2,3.4 L13.3,4.8 L14.0,6.2 L14.3,7.7 L14.0,9.1 L13.4,10.5 L12.4,11.9 L11.3,13.3 L10.1,14.8 L9.0,16.2 L8.1,17.6 L7.6,19.0 L7.6,19.0 L8.0,17.6 L8.7,16.2 L9.7,14.8 L10.7,13.3 L11.7,11.9 L12.5,10.5 L13.0,9.1 L13.1,7.7 L12.7,6.2 L11.8,4.8 L10.6,3.4 L9.1,2.0 Z M11.9,2.6 L11.5,3.7 L10.6,4.4 L9.4,4.4 L8.5,3.7 L8.1,2.6 L8.5,1.5 L9.4,0.8 L10.6,0.8 L11.5,1.5 Z M10.0,-0.8 L10.7,1.9 L13.4,2.6 L10.7,3.3 L10.0,6.0 L9.3,3.3 L6.6,2.6 L9.3,1.9 Z",
    "crystal" to "F0 M10.0,0.5 L15.0,5.0 L12.5,16.0 L10.0,19.5 L7.0,12.0 L5.0,6.0 Z M8.6,10.0 L10.6,13.0 L12.8,6.0 L10.0,3.0 Z",
    "soulflame" to "F0 M10.0,18.5 L11.2,17.1 L12.2,15.7 L13.0,14.2 L13.5,12.8 L13.8,11.4 L13.9,10.0 L13.8,8.6 L13.6,7.2 L13.3,5.8 L12.9,4.3 L12.6,2.9 L12.4,1.5 L12.4,1.5 L11.4,2.9 L10.4,4.3 L9.4,5.8 L8.5,7.2 L7.8,8.6 L7.3,10.0 L7.0,11.4 L7.0,12.8 L7.3,14.2 L8.0,15.7 L8.9,17.1 L10.0,18.5 Z M10.6,17.5 L10.0,16.7 L9.5,15.8 L9.1,15.0 L8.9,14.2 L8.9,13.3 L9.1,12.5 L9.4,11.7 L9.8,10.8 L10.3,10.0 L10.9,9.2 L11.4,8.3 L12.0,7.5 L12.0,7.5 L12.1,8.3 L12.3,9.2 L12.5,10.0 L12.6,10.8 L12.8,11.7 L12.8,12.5 L12.8,13.3 L12.6,14.2 L12.3,15.0 L11.8,15.8 L11.3,16.7 L10.6,17.5 Z M9.7,14.6 L9.5,15.0 L9.1,15.3 L8.7,15.3 L8.3,15.0 L8.2,14.6 L8.3,14.2 L8.7,13.9 L9.1,13.9 L9.5,14.2 Z M12.4,14.6 L12.3,15.0 L11.9,15.3 L11.5,15.3 L11.1,15.0 L11.0,14.6 L11.1,14.2 L11.5,13.9 L11.9,13.9 L12.3,14.2 Z",
    "whiteflame" to "F0 M5.4,17.5 L5.9,16.8 L6.3,16.0 L6.5,15.2 L6.7,14.5 L6.7,13.8 L6.6,13.0 L6.3,12.2 L6.0,11.5 L5.6,10.8 L5.1,10.0 L4.6,9.2 L4.2,8.5 L4.2,8.5 L4.1,9.2 L4.0,10.0 L3.9,10.8 L3.8,11.5 L3.7,12.2 L3.7,13.0 L3.7,13.8 L3.9,14.5 L4.1,15.2 L4.5,16.0 L4.9,16.8 L5.4,17.5 Z M14.6,17.5 L15.1,16.8 L15.5,16.0 L15.9,15.2 L16.1,14.5 L16.3,13.8 L16.4,13.0 L16.3,12.2 L16.2,11.5 L16.1,10.8 L16.0,10.0 L15.9,9.2 L15.8,8.5 L15.8,8.5 L15.4,9.2 L14.9,10.0 L14.4,10.8 L14.0,11.5 L13.7,12.2 L13.5,13.0 L13.3,13.8 L13.3,14.5 L13.5,15.2 L13.7,16.0 L14.1,16.8 L14.6,17.5 Z M10.0,18.5 L11.0,17.0 L11.8,15.6 L12.5,14.1 L13.0,12.7 L13.2,11.2 L13.3,9.8 L13.2,8.3 L12.9,6.8 L12.6,5.4 L12.3,3.9 L12.0,2.5 L11.8,1.0 L11.8,1.0 L11.0,2.5 L10.2,3.9 L9.4,5.4 L8.7,6.8 L8.1,8.3 L7.6,9.8 L7.4,11.2 L7.4,12.7 L7.7,14.1 L8.3,15.6 L9.0,17.0 L10.0,18.5 Z M10.5,17.6 L10.0,16.7 L9.6,15.9 L9.3,15.0 L9.1,14.1 L9.1,13.2 L9.2,12.4 L9.5,11.5 L9.8,10.6 L10.2,9.7 L10.6,8.9 L11.1,8.0 L11.5,7.1 L11.5,7.1 L11.6,8.0 L11.8,8.9 L11.9,9.7 L12.1,10.6 L12.2,11.5 L12.3,12.4 L12.2,13.2 L12.1,14.1 L11.8,15.0 L11.5,15.9 L11.0,16.7 L10.5,17.6 Z",
    "memoryshard" to "F0 M10.0,0.5 L14.5,5.5 L12.8,16.0 L10.0,19.5 L7.2,16.0 L5.5,5.5 Z M9.5,14.0 L10.5,14.0 L10.5,5.0 L9.5,5.0 Z M8.0,9.0 L12.0,9.0 L12.0,8.0 L8.0,8.0 Z",
    "warspark" to "F0 M10.0,0.0 L12.2,7.5 L11.4,16.0 L10.0,20.0 L8.4,13.0 L7.6,6.0 Z M10.0,6.8 L10.7,9.3 L13.2,10.0 L10.7,10.7 L10.0,13.2 L9.3,10.7 L6.8,10.0 L9.3,9.3 Z",
    "feather" to "F0 M10.0,1.0 L11.1,2.4 L12.1,3.8 L12.8,5.2 L13.3,6.7 L13.5,8.1 L13.5,9.5 L13.3,10.9 L12.8,12.3 L12.2,13.8 L11.5,15.2 L10.7,16.6 L10.0,18.0 L10.0,18.0 L9.4,16.6 L8.7,15.2 L8.1,13.8 L7.6,12.3 L7.2,10.9 L7.0,9.5 L6.9,8.1 L7.1,6.7 L7.6,5.2 L8.2,3.8 L9.0,2.4 L10.0,1.0 Z M9.6,19.5 L10.4,19.5 L10.4,2.0 L9.6,2.0 Z",
    "orb" to "F0 M0.5,10 A9.5,9.5 0 1 1 19.5,10 A9.5,9.5 0 1 1 0.5,10 Z M3,10 A7,7 0 1 1 17,10 A7,7 0 1 1 3,10 Z M6.6,10 A3.4,3.4 0 1 1 13.4,10 A3.4,3.4 0 1 1 6.6,10 Z"
)

/** Fallback colors when no character palette is available. */
private fun fallbackColors(type: String): List<Color> = when (type) {
    "embers" -> listOf(Color(0xFFFF6B35), Color(0xFFFF9E4A), Color(0xFFFFD166))
    "petals" -> listOf(Color(0xFFF9A8D4), Color(0xFFF472B6), Color(0xFFFBCFE8))
    "sparkles" -> listOf(Color(0xFFFDE68A), Color.White, Color(0xFFFEF3C7))
    "butterflies" -> listOf(Color(0xFFC4B5FD), Color(0xFFA78BFA), Color(0xFFDDD6FE))
    "snow" -> listOf(Color.White, Color.White, Color.White)
    "leaves" -> listOf(Color(0xFF86EFAC), Color(0xFF4ADE80), Color(0xFFBBF7D0))
    "ash" -> listOf(Color(0xFF9A8C80), Color(0xFFA39286), Color(0xFF7C6068))
    "coins" -> listOf(Color(0xFFE6BA3E), Color(0xFFF7D97C), Color(0xFFCB9B1C))
    "orbs" -> listOf(Color(0xFFD2B0FF), Color(0xFFB58BF5), Color(0xFFEBD9FF))
    "threads" -> listOf(Color(0xFFD8B45A), Color(0xFF3A4152), Color(0xFFF2EFE9))
    "shards" -> listOf(Color(0xFFC7D2DE), Color(0xFF2E3947), Color(0xFFF4F6F8))
    "souls" -> listOf(Color(0xFF9A7BFF), Color(0xFF3A2A66), Color(0xFFF0EAFB))
    "whiteflames" -> listOf(Color(0xFFD9E2EC), Color(0xFF3D4E66), Color.White)
    "memoryshards" -> listOf(Color(0xFF5FA8D3), Color(0xFF8A7A4A), Color(0xFFEEF3F9))
    "warsparks" -> listOf(Color(0xFFC98F3D), Color(0xFF4A5A3A), Color(0xFFF5EFE6))
    "feathers" -> listOf(Color(0xFF2FBF8F), Color(0xFF2A6A8A), Color(0xFFEDF6F1))
    else -> listOf(Color.White, Color.White, Color.White)
}

private class ParticleSeed(index: Int, p: KindParams) {
    private val rnd = Random(index * 7919 + 13)
    val x0 = rnd.nextFloat()
    /** Duration of one fall/rise cycle, seconds. */
    val dur = p.durMin + rnd.nextFloat() * (p.durMax - p.durMin)
    /** Negative start offset so particles begin mid-cycle (WPF delay). */
    val t0 = -rnd.nextFloat() * dur
    val size = p.sizeMin + rnd.nextFloat() * (p.sizeMax - p.sizeMin)
    val swayAmp = p.swayAmp * (0.4f + rnd.nextFloat() * 0.6f)
    val swayPeriod = 3f + rnd.nextFloat() * 3.5f
    val swayPhase = rnd.nextFloat() * 2f * PI.toFloat()
    val spinDir = if (rnd.nextBoolean()) 1f else -1f
    val spinDur = 7f + rnd.nextFloat() * 8f
    val flapDur = 0.28f + rnd.nextFloat() * 0.17f
    val twinkleDur = 1f + rnd.nextFloat() * 1.2f
    /** Inferno ember flicker cycle, seconds (upstream Rand(0.35, 0.9)). */
    val flickerDur = 0.35f + rnd.nextFloat() * 0.55f
    val colorIdx = index
}

/** Windows fill pattern per kind and particle index. */
private fun fillFor(type: String, i: Int, b1: Color, b2: Color, b3: Color): Color =
    when (type) {
        "embers" -> if (i % 4 == 0) b2 else b1
        "butterflies", "petals", "leaves" -> if (i % 2 == 0) b1 else b2
        "ash" -> if (i % 9 == 0) b2 else if (i % 2 == 0) b1 else b3
        // Shadow Slave kinds: aura2 (b2) is a dark slate/violet/
        // green in these palettes — a third of particles in b2
        // vanished against the dark background (Aster 2026-12-16).
        // Mostly accent/text, b2 only as an occasional deep note.
        in SHADOW_SLAVE_KINDS ->
            if (i % 5 == 4) b2 else if (i % 2 == 0) b1 else b3
        else -> if (i % 3 == 0) b2 else if (i % 3 == 1) b1 else b3
    }

private fun DrawScope.drawSeed(
    s: ParticleSeed,
    p: KindParams,
    t: Float,
    emblem: Path?,
    glyph: Path?,
    b1: Color,
    b2: Color,
    b3: Color,
    peak: Float,
    type: String,
    inferno: Boolean = false
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    // Cycle position 0..1 (WPF: fall animation with negative BeginTime).
    var cyc = ((t + s.t0) % s.dur) / s.dur
    if (cyc < 0) cyc += 1f
    val span = h + 70f
    val y = if (p.rising) (h + 30f) - cyc * span else -40f + cyc * span
    // Sway: WPF Anim(-amp, amp, D) with SineEase + AutoReverse — one
    // round trip takes 2D, so the sine period is 2 * swayPeriod.
    val x = s.x0 * w + s.swayAmp * sin(2f * PI.toFloat() * (t + s.t0) / (2f * s.swayPeriod) + s.swayPhase)
    // Fade envelope: 0 -> peak by 12%, hold to 88%, -> 0.
    val alpha = peak * when {
        cyc < 0.12f -> cyc / 0.12f
        cyc > 0.88f -> (1f - cyc) / 0.12f
        else -> 1f
    }
    if (alpha <= 0.01f) return
    val c = fillFor(type, s.colorIdx, b1, b2, b3).copy(alpha = alpha)

    when {
        // Butterflies: the character emblem with a wing flap (ScaleX 1 -> 0.3).
        type == "butterflies" && emblem != null -> {
            val bounds = emblem.getBounds()
            val bw = bounds.width.takeIf { it > 0f } ?: 100f
            val k = s.size / bw
            // Wing flap: WPF Anim(1, 0.3, flapDur) AutoReverse — one
            // round trip takes 2 * flapDur.
            val flap = 1f - 0.7f * (0.5f + 0.5f * sin(2f * PI.toFloat() * t / (2f * s.flapDur) + s.swayPhase))
            withTransform({
                translate(x, y)
                scale(scaleX = k * flap, scaleY = k, pivot = Offset.Zero)
                translate(-bounds.left, -bounds.top)
            }) {
                drawPath(emblem, c)
            }
        }
        glyph != null -> {
            // Glyphs live in a 20x20 box. Shadow Slave kinds are sized
            // in dp (Aster 2026-12-16: raw px rendered them ~3x too
            // small on his phone — 22-48px is only 8-17dp); the older
            // WPF-ported kinds keep their verbatim px sizes.
            val sizePx = if (type in SHADOW_SLAVE_KINDS) s.size * density else s.size
            val k = sizePx / 20f
            val rot = if (p.rotates) {
                s.spinDir * 360f * (((t + s.t0) / s.spinDur) % 1f)
            } else 0f
            if (type in SHADOW_SLAVE_KINDS) {
                drawShadowSlaveParticle(s, p, t, glyph, x, y, sizePx, rot, alpha, b1, b2, b3, type)
            } else withTransform({
                translate(x, y)
                rotate(rot, Offset.Zero)
                scale(k, k, Offset.Zero)
                translate(-10f, -10f)
            }) {
                if (type == "sparkles") {
                    // Twinkle: scale pulsation 0.45 -> 1.1, WPF
                    // Anim(0.45, 1.1, twinkleDur) AutoReverse —
                    // one round trip takes 2 * twinkleDur.
                    val tw = 0.45f + 0.65f * (0.5f + 0.5f * sin(2f * PI.toFloat() * t / (2f * s.twinkleDur) + s.swayPhase))
                    withTransform({ scale(tw, tw, Offset(10f, 10f)) }) {
                        drawPath(glyph, c)
                    }
                } else {
                    drawPath(glyph, c)
                }
            }
        }
        else -> {
            // Embers: a flat solid dot — exactly the WPF Ellipse
            // (Width = Height = size, solid fill, no glow halo).
            if (inferno) {
                // Glowing ember (upstream EmberGlow): a radial
                // gradient — hot core (#FFF1C2 every 5th, else
                // aura2), accent middle, transparent edge — on the
                // same size-diameter dot, with a flicker scale
                // 0.4 -> 1.25 (WPF AutoReverse, round trip
                // 2 * flickerDur).
                val flick = 0.4f + 0.85f * (0.5f + 0.5f * sin(2f * PI.toFloat() * t / (2f * s.flickerDur) + s.swayPhase))
                val radius = s.size * 0.5f * flick
                val core = if (s.colorIdx % 5 == 0) Color(0xFFFFF1C2) else b2
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to core.copy(alpha = alpha),
                        0.45f to b1.copy(alpha = alpha),
                        1.0f to b1.copy(alpha = 0f),
                        center = Offset(x, y),
                        radius = radius
                    ),
                    radius = radius,
                    center = Offset(x, y)
                )
            } else {
                drawCircle(c, radius = s.size / 2f, center = Offset(x, y))
            }
        }
    }
}

/**
 * Shadow Slave particles, layered like Aster's approved previews
 * (2026-12-16): soft halo glow, faint trail ghosts behind the
 * motion, main glyph, brighter inner glyph (~0.6x), white core,
 * depth alpha variation and a gentle flicker on flames/sparks.
 * A single flat glyph fill (vc23/vc24) looked nothing like the
 * previews. Older kinds keep their flat WPF-faithful look.
 */
private fun DrawScope.drawShadowSlaveParticle(
    s: ParticleSeed, p: KindParams, t: Float, glyph: Path,
    x: Float, y: Float, sizePx: Float, rot: Float, alpha: Float,
    b1: Color, b2: Color, b3: Color, type: String
) {
    // Depth: bigger seeds are nearer — brighter; smaller fade back.
    val depth = ((s.size - p.sizeMin) / (p.sizeMax - p.sizeMin).coerceAtLeast(1f))
        .coerceIn(0f, 1f)
    val a = alpha * (0.55f + 0.45f * depth)
    if (a <= 0.01f) return
    val flicker = when (type) {
        "souls", "whiteflames", "warsparks", "threads" ->
            1f + 0.13f * sin(2f * PI.toFloat() * t / (2f * s.flickerDur) + s.swayPhase)
        else -> 1f
    }
    val main = fillFor(type, s.colorIdx, b1, b2, b3)
    // Halo glow.
    val haloR = sizePx * 0.9f * flicker
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to main.copy(alpha = a * 0.30f),
            0.55f to main.copy(alpha = a * 0.12f),
            1.0f to main.copy(alpha = 0f),
            center = Offset(x, y), radius = haloR
        ),
        radius = haloR, center = Offset(x, y)
    )
    val dirY = if (p.rising) 1f else -1f // trail sits opposite motion
    fun layer(cx: Float, cy: Float, scale: Float, color: Color) {
        withTransform({
            translate(cx, cy)
            rotate(rot, Offset.Zero)
            scale(scale, scale, Offset.Zero)
            translate(-10f, -10f)
        }) { drawPath(glyph, color) }
    }
    val k = sizePx / 20f * flicker
    // Trail ghosts.
    for (i in 3 downTo 1) {
        layer(
            x, y + dirY * i * sizePx * 0.30f, k * (1f - i * 0.13f),
            main.copy(alpha = a * 0.10f)
        )
    }
    // Main glyph.
    layer(x, y, k, main.copy(alpha = a))
    // Inner brighter glyph, anchored low for flames (preview look).
    val innerPivotY = if (type == "souls" || type == "whiteflames") 14f else 10f
    withTransform({
        translate(x, y)
        rotate(rot, Offset.Zero)
        scale(k, k, Offset.Zero)
        translate(-10f, -10f)
        scale(0.6f, 0.6f, Offset(10f, innerPivotY))
    }) {
        drawPath(glyph, Color.White.copy(alpha = a * 0.80f))
        // Detail strokes the flat glyph cannot carry: feather
        // barbs, crystal/memory-shard facet lines.
        val detail = main.copy(alpha = a * 0.55f)
        when (type) {
            "feathers" -> {
                drawLine(Color.White.copy(alpha = a * 0.75f),
                    Offset(10f, 1f), Offset(10f, 19.5f), strokeWidth = 0.7f)
                for (yy in listOf(6f, 9f, 12f, 15f)) {
                    drawLine(detail, Offset(10f, yy), Offset(13f, yy - 3f), strokeWidth = 0.55f)
                    drawLine(detail, Offset(10f, yy), Offset(7f, yy - 3f), strokeWidth = 0.55f)
                }
            }
            "memoryshards", "shards" -> {
                drawLine(Color.White.copy(alpha = a * 0.65f),
                    Offset(10f, 0.5f), Offset(10f, 19.5f), strokeWidth = 0.6f)
                drawLine(detail, Offset(5.5f, 5.5f), Offset(14.5f, 5.5f), strokeWidth = 0.5f)
            }
        }
    }
    // Bright core where the preview had one.
    val coreAt = when (type) {
        "souls", "whiteflames" -> Offset(0f, sizePx * 0.26f)
        "threads" -> Offset(0f, -sizePx * 0.37f)
        "warsparks", "memoryshards", "shards" -> Offset.Zero
        else -> null
    }
    if (coreAt != null) {
        val cr = sizePx * 0.09f * flicker
        drawCircle(Color.White.copy(alpha = a), radius = cr,
            center = Offset(x + coreAt.x, y + coreAt.y))
        drawCircle(Color.White.copy(alpha = a * 0.35f), radius = cr * 2.1f,
            center = Offset(x + coreAt.x, y + coreAt.y))
    }
}
