package com.novelfa.reader.theme
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.CharacterTheme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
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
    lowEnd: Boolean = false,
    /**
     * False while the layer is covered by opaque content (the
     * text reader's WebView document): the 30fps ticker and the
     * fullscreen Canvas both stop instead of drawing particles
     * nobody can see. Visuals are identical when visible again.
     */
    visible: Boolean = true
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
    // Butterfly emblem bounds are constant per emblem; reading
    // them per particle per frame was pure churn.
    val emblemBounds = remember(emblem) { emblem?.getBounds() }
    // Shadow Slave main colours depend only on seed index/type/
    // palette — precompute once instead of lerp()-ing per
    // particle per frame.
    val mainColors = remember(type, b1, b2, b3, seeds) {
        seeds.map { shadowSlaveMainColor(type, it.colorIdx, b1, b2, b3) }
    }
    // Pause off-screen/backgrounded: a covered or backgrounded
    // layer must not keep a 30fps fullscreen draw alive.
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState
                .isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        resumed = lifecycleOwner.lifecycle.currentState
            .isAtLeast(Lifecycle.State.RESUMED)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(type, visible, resumed) {
        if (!visible || !resumed) return@LaunchedEffect
        while (true) {
            tick++
            delay(33)
        }
    }
    if (!visible) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val t = tick * 0.033f
        for (idx in seeds.indices) {
            val s = seeds[idx]
            drawSeed(
                s, p, t, emblem, glyphs, b1, b2, b3, peak, type, inferno,
                emblemBounds, mainColors.getOrNull(idx)
            )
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
    "memoryshards" -> KindParams(11, 20f, 38f, 12f, 22f, 0.85f, false, 26f, false, "memoryshard")
    "warsparks" -> KindParams(14, 16f, 32f, 8f, 15f, 0.85f, true, 20f, true, "warspark")
    "feathers" -> KindParams(10, 24f, 44f, 14f, 26f, 0.8f, false, 44f, false, "feather")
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
    inferno: Boolean = false,
    emblemBounds: androidx.compose.ui.geometry.Rect? = null,
    mainColor: Color? = null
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
            val bounds = emblemBounds ?: emblem.getBounds()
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
                drawShadowSlaveParticle(s, p, t, glyph, x, y, sizePx, rot, alpha, b1, b2, b3, type, mainColor)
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
 * Design colour ratios (preview CFG cols), from palette colours.
 * Pure in (type, index, palette), so the composable precomputes
 * one per seed instead of lerp()-ing per particle per frame.
 */
private fun shadowSlaveMainColor(
    type: String, i: Int, b1: Color, b2: Color, b3: Color
): Color = when (type) {
    // gold 62% / pale gold
    "threads" -> if (i % 5 < 3) b1 else lerp(b1, Color.White, 0.55f)
    // silver 62% / white
    "shards" -> if (i % 5 < 3) b1 else b3
    // violet 62% / pale violet
    "souls" -> if (i % 5 < 3) b1 else lerp(b1, Color.White, 0.5f)
    // silver-white flame (226,234,243 in the preview)
    "whiteflames" -> lerp(b1, Color.White, 0.72f)
    // blue 55% / pale gold 30% / pale blue 15%
    "memoryshards" -> when {
        i % 20 < 11 -> b1
        i % 20 < 17 -> Color(0xFFD8C58A)
        else -> lerp(b1, Color.White, 0.55f)
    }
    // bronze 55% / light bronze 30% / pale 15%
    "warsparks" -> when {
        i % 20 < 11 -> b1
        i % 20 < 17 -> lerp(b1, Color.White, 0.38f)
        else -> lerp(b1, Color.White, 0.65f)
    }
    // emerald 55% / light emerald 30% / pale 15%
    else -> when {
        i % 20 < 11 -> b1
        i % 20 < 17 -> lerp(b1, Color.White, 0.42f)
        else -> lerp(b1, Color.White, 0.68f)
    }
}

/**
 * Shadow Slave particles, drawn procedurally from Aster's approved
 * preview generators (glyphs.py / cohort_particles.py /
 * cohort_particles_shards.py / nephis_particles3.py), NOT as a
 * filled glyph with a white inner copy: that generic layering
 * (vc23-vc29) made every kind look like a two-tone leaf and none
 * of them matched its preview (feather verdict 2026-12-17).
 * Each kind below reproduces its preview formula: silhouette,
 * facet/inner layers, halo only where the design has one, sway
 * vs spin, and the design colour ratios. Trail ghosts (alpha
 * 0.10, scale 1-0.13k, offset opposite the motion) and depth
 * alpha come from the same previews. Older kinds untouched.
 */
private fun DrawScope.drawShadowSlaveParticle(
    s: ParticleSeed, p: KindParams, t: Float, glyph: Path,
    x: Float, y: Float, sizePx: Float, rot: Float, alpha: Float,
    b1: Color, b2: Color, b3: Color, type: String,
    mainColor: Color? = null
) {
    val depth = ((s.size - p.sizeMin) / (p.sizeMax - p.sizeMin).coerceAtLeast(1f))
        .coerceIn(0f, 1f)
    val a = alpha * (0.45f + 0.55f * depth)
    if (a <= 0.01f) return
    val i = s.colorIdx
    val main = mainColor ?: shadowSlaveMainColor(type, i, b1, b2, b3)
    // Motion: shards/warsparks spin (preview spin 20-70 deg/s);
    // the rest sway, they never tumble.
    val ang = when (type) {
        "shards", "warsparks" -> rot * PI.toFloat() / 180f
        "threads", "souls" -> sin(t * 1.15f + s.swayPhase) * 0.32f
        "whiteflames" -> 0f // lean is inside the flame formula
        "memoryshards" -> sin(t * 1.2f + s.swayPhase) * 0.275f
        else -> sin(t * 1.2f + s.swayPhase) * 0.55f // feathers
    }
    val pulse = when (type) {
        "souls" -> 1f + 0.16f * sin(t * 4.2f + s.swayPhase)
        "whiteflames" -> 1f + 0.14f * sin(t * 4.2f + s.swayPhase)
        else -> 1f
    }
    // Design-unit scale: each preview glyph's own height maps to
    // roughly sizePx (thread/memory 48, shard 41, soul ~31,
    // white flame 42, spark 27, feather 48 incl. quill tail).
    val unit = sizePx / when (type) {
        "threads", "memoryshards" -> 48f
        "shards" -> 44f
        "souls" -> 36f
        "whiteflames" -> 46f
        "warsparks" -> 30f
        else -> 50f // feathers
    } * pulse
    val dirY = if (p.rising) 1f else -1f
    for (k in 3 downTo 0) {
        val scale = unit * (1f - k * 0.13f)
        val aa = if (k == 0) a else a * 0.10f
        drawShadowSlaveShape(
            type, s, t, x, y + dirY * k * sizePx * 0.22f,
            scale, ang, main, aa
        )
    }
}

/**
 * Reusable draw scratch for [drawShadowSlaveShape]: one Path and
 * one point buffer, reset per shape. Canvas drawing is
 * main-thread only and every shape is drawn immediately, so
 * sharing them cannot interleave. This replaces a fresh Path +
 * List<Pair<Float, Float>> per shape per trail ghost (4x) per
 * particle per frame — the Shadow Slave kinds' allocation churn.
 * 128 floats = 64 points; the largest shape (white-flame tongue)
 * needs 50.
 */
private val shadowScratchPath = Path()
private val shadowScratchPts = FloatArray(128)

/** One Shadow Slave particle shape in preview design units. */
private fun DrawScope.drawShadowSlaveShape(
    type: String, s: ParticleSeed, t: Float,
    cx: Float, cy: Float, u: Float, ang: Float,
    col: Color, a: Float
) {
    if (a <= 0.004f) return
    val c = cos(ang); val sn = sin(ang)
    fun pxX(px: Float, py: Float) = cx + (px * c - py * sn) * u
    fun pxY(px: Float, py: Float) = cy + (px * sn + py * c) * u
    fun pt(px: Float, py: Float) = Offset(pxX(px, py), pxY(px, py))
    // Polygon from the scratch buffer: [count] points as x,y pairs
    // in design units. Drawn immediately; buffer is then reusable.
    fun polyBuf(count: Int, color: Color) {
        val path = shadowScratchPath
        path.reset()
        for (i in 0 until count) {
            val ox = pxX(shadowScratchPts[i * 2], shadowScratchPts[i * 2 + 1])
            val oy = pxY(shadowScratchPts[i * 2], shadowScratchPts[i * 2 + 1])
            if (i == 0) path.moveTo(ox, oy) else path.lineTo(ox, oy)
        }
        path.close()
        drawPath(path, color)
    }
    // Polygon from literal design-unit coordinates (x,y pairs).
    fun poly(color: Color, vararg pts: Float) {
        pts.copyInto(shadowScratchPts)
        polyBuf(pts.size / 2, color)
    }
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Color, w: Float) {
        drawLine(color, pt(x1, y1), pt(x2, y2),
            strokeWidth = maxOf(1f, w * u), cap = StrokeCap.Round)
    }
    fun halo(r: Float, alphaMul: Float) {
        drawCircle(col.copy(alpha = a * alphaMul), radius = r * u,
            center = Offset(cx, cy))
    }
    when (type) {
        "threads" -> {
            // glyphs.thread: tapering S-curve stroke, bead head,
            // white core, four-point spark at the head. No halo
            // disc, no filled ribbon.
            fun threadX(i: Int): Float {
                val tt = i / 20f
                return sin(tt * PI.toFloat() * 1.35f) * 11f * (1f - tt * 0.35f)
            }
            fun threadY(i: Int) = -24f + (i / 20f) * 48f
            for (i in 0 until 20) {
                line(threadX(i), threadY(i), threadX(i + 1), threadY(i + 1),
                    col.copy(alpha = a), 3.4f - 2.4f * i / 21f)
            }
            val head = pt(threadX(0), threadY(0))
            drawCircle(col.copy(alpha = a * 26f / 255f), 9f * u, head)
            drawCircle(col.copy(alpha = a * 44f / 255f), 6f * u, head)
            drawCircle(col.copy(alpha = a), 3.6f * u, head)
            drawCircle(Color(0xFFFFF6DC).copy(alpha = a), 1.6f * u, head)
            val hx = threadX(0); val hy = threadY(0)
            poly(Color(0xFFFFF6DC).copy(alpha = a * 0.85f),
                hx, hy - 7f, hx + 1.5f, hy - 1.5f, hx + 7f, hy,
                hx + 1.5f, hy + 1.5f, hx, hy + 7f, hx - 1.5f, hy + 1.5f,
                hx - 7f, hy, hx - 1.5f, hy - 1.5f)
        }
        "shards" -> {
            // glyphs.shard: three facets (dark .45 / mid .75 /
            // bright top), centre edge line. No halo, no core dot.
            fun tone(f: Float) = Color(
                col.red * f, col.green * f, col.blue * f, a)
            poly(tone(0.75f), 0f, -20f, 8f, -6f, 4f, 16f, 0f, 21f, -3f, 4f)
            poly(tone(0.45f), 0f, -20f, -3f, 4f, 0f, 21f, -8f, 9f, -7f, -7f)
            poly(Color.White.copy(alpha = a * 0.9f), 0f, -20f, 8f, -6f, 1f, -2f)
            line(0f, -20f, 0f, 21f, Color.White.copy(alpha = a * 0.65f), 1.2f)
        }
        "souls" -> {
            // glyphs.soul: halo, outer wisp, inner flame .62,
            // white innermost .34, two dark eyes.
            halo(17f, 20f / 255f); halo(12f, 34f / 255f)
            fun flame(scale: Float, dy: Float, color: Color) {
                for (i in 0..36) {
                    val aa2 = i / 36f * 2f * PI.toFloat()
                    val sa = sin(aa2)
                    val r = if (sa > 0) 10.5f * (1f - 0.55f * sa)
                        else 10.5f * (1f + 0.05f * sa)
                    val up = maxOf(0f, sa)
                    shadowScratchPts[i * 2] =
                        (cos(aa2) * r * 0.66f + 3.2f * up * up) * scale
                    shadowScratchPts[i * 2 + 1] =
                        (-sa * r * 1.62f - 7f * up * up) * scale + dy
                }
                polyBuf(37, color)
            }
            flame(1f, 0f, col.copy(alpha = a))
            flame(0.62f, 5.5f, lerp(col, Color.White, 0.65f).copy(alpha = a * 0.75f))
            flame(0.34f, 9.5f, Color.White.copy(alpha = a))
            for (exi in 0..1) {
                val ex = if (exi == 0) -2.2f else 2.2f
                val o = pt(ex, 1.6f)
                drawOval(Color(0xFF140E28).copy(alpha = a),
                    topLeft = Offset(o.x - 0.95f * u, o.y - 1.45f * u),
                    size = Size(1.9f * u, 2.9f * u))
            }
        }
        "whiteflames" -> {
            // nephis_particles3.flame: halo, two side tongues at
            // .7, main tongue, white inner .6, bright core; ~30%
            // of seeds are the small four-point ember instead.
            if (s.colorIdx % 10 < 3) {
                halo(7f, 30f / 255f); halo(4f, 60f / 255f)
                poly(Color.White.copy(alpha = a),
                    0f, -6f, 1.4f, -1.4f, 6f, 0f, 1.4f, 1.4f,
                    0f, 6f, -1.4f, 1.4f, -6f, 0f, -1.4f, -1.4f)
            } else {
                val lean = sin(t * 1.7f + s.swayPhase) * 0.9f
                halo(17f, 14f / 255f); halo(12f, 26f / 255f); halo(8f, 40f / 255f)
                fun tongue(scale: Float, dy: Float, leanMul: Float, color: Color) {
                    var n = 0
                    for (i in 0..24) {
                        val tt = i / 24f
                        val w = sin(tt * PI.toFloat()) * 8.2f * (1f - tt * 0.5f) +
                            sin(tt * PI.toFloat() * 2.2f) * 1.6f * (1f - tt)
                        shadowScratchPts[n++] = w * scale + lean * leanMul * tt * tt * 8f
                        shadowScratchPts[n++] = 13f * scale - tt * 42f * scale + dy
                    }
                    for (i in 24 downTo 0) {
                        val tt = i / 24f
                        val w = sin(tt * PI.toFloat()) * 8.2f * (1f - tt * 0.5f) -
                            sin(tt * PI.toFloat() * 2.2f) * 1.6f * (1f - tt)
                        shadowScratchPts[n++] = -w * scale + lean * leanMul * tt * tt * 8f
                        shadowScratchPts[n++] = 13f * scale - tt * 42f * scale + dy
                    }
                    polyBuf(n / 2, color)
                }
                fun side(sideSign: Float, color: Color) {
                    var n = 0
                    for (i in 0..14) {
                        val tt = i / 14f
                        shadowScratchPts[n++] =
                            sideSign * (5f + sin(tt * PI.toFloat()) * 3.4f) + lean * tt * 4f
                        shadowScratchPts[n++] = 11f - tt * 24f
                    }
                    for (i in 14 downTo 0) {
                        val tt = i / 14f
                        shadowScratchPts[n++] =
                            sideSign * (5f - sin(tt * PI.toFloat()) * 3.4f) + lean * tt * 4f
                        shadowScratchPts[n++] = 11f - tt * 24f
                    }
                    polyBuf(n / 2, color)
                }
                side(-1f, col.copy(alpha = a * 0.7f))
                side(1f, col.copy(alpha = a * 0.7f))
                tongue(1f, 0f, 1f, col.copy(alpha = a))
                tongue(0.6f, 6f, 0.7f, Color.White.copy(alpha = a * 0.9f))
                val o = pt(0f, 6.5f)
                drawOval(Color.White.copy(alpha = a),
                    topLeft = Offset(o.x - 1.9f * u, o.y - 3.5f * u),
                    size = Size(3.8f * u, 7f * u))
            }
        }
        "memoryshards" -> {
            // cohort fate(): halo, left facet .62 / right full,
            // white centre + cross lines, dark rune strokes.
            halo(16f, 22f / 255f); halo(11f, 44f / 255f)
            poly(col.copy(alpha = a * 0.62f), 0f, -24f, -8f, -4f, -5f, 18f, 0f, 24f)
            poly(col.copy(alpha = a), 0f, -24f, 8f, -4f, 5f, 18f, 0f, 24f)
            line(0f, -24f, 0f, 24f, Color.White.copy(alpha = a * 0.85f), 1.5f)
            line(-8f, -4f, 8f, -4f, Color.White.copy(alpha = a * 0.5f), 1.2f)
            val rune = Color(0xFF080E1A).copy(alpha = a * 0.9f)
            line(0f, -13f, 0f, 9f, rune, 1.8f)
            line(-3.4f, -6f, 3.4f, -6f, rune, 1.5f)
            line(-3f, 2f, 3f, 2f, rune, 1.5f)
        }
        "warsparks" -> {
            // cohort spark(): halo, elongated spark silhouette,
            // pale core ellipse. No four-point star overlay.
            halo(9f, 26f / 255f); halo(5.5f, 52f / 255f)
            poly(col.copy(alpha = a),
                0f, -13f, 2.6f, -3f, 1.4f, 11f, 0f, 14f, -1.8f, 6f, -3f, -4f)
            val o = pt(0f, 0.5f)
            drawOval(Color(0xFFFFF4D6).copy(alpha = a),
                topLeft = Offset(o.x - 2f * u, o.y - 2.5f * u),
                size = Size(4f * u, 5f * u))
        }
        else -> {
            // feathers — cohort feather() / approved panel 3:
            // narrow asymmetric vane, white shaft with quill tail
            // below the body, three pairs of dark barbs. No halo,
            // no white inner copy.
            var n = 0
            for (i in 0..16) {
                val tt = i / 16f
                shadowScratchPts[n++] = sin(tt * PI.toFloat()) * 7.5f * (1f - tt * 0.4f)
                shadowScratchPts[n++] = -22f + tt * 44f
            }
            for (i in 16 downTo 0) {
                val tt = i / 16f
                shadowScratchPts[n++] = -sin(tt * PI.toFloat()) * 6.5f * (1f - tt * 0.4f)
                shadowScratchPts[n++] = -22f + tt * 44f
            }
            polyBuf(n / 2, col.copy(alpha = a))
            line(0f, -22f, 0f, 26f, Color.White.copy(alpha = a * 0.75f), 1.4f)
            val barb = Color(0xFF061210).copy(alpha = a * 0.55f)
            for (tti in 0..2) {
                val tt = 0.25f + tti * 0.2f
                val yy = -22f + tt * 44f
                line(0f, yy, 5.5f, yy - 6f, barb, 1.1f)
                line(0f, yy, -5f, yy - 6f, barb, 1.1f)
            }
        }
    }
}
