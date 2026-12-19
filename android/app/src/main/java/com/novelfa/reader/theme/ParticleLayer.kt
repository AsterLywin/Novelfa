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
import androidx.compose.ui.graphics.drawscope.Stroke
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
    visible: Boolean = true,
    /**
     * One-shot celebration use (theme-unlock dialog): tick for at
     * most this long, then freeze on the last frame instead of
     * looping forever behind an open dialog. Null = ambience.
     */
    finiteDurationMillis: Long? = null,
    /**
     * Identifies one finite celebration: a new key restarts the
     * finite tick from 0 instead of inheriting the frozen last
     * frame of a previous celebration with the same particle
     * type. Null (ambience) never restarts on identity.
     */
    finiteKey: Any? = null,
    /**
     * False when the caller owns the size (a dialog's
     * matchParentSize): appending fillMaxSize there would stretch
     * the dialog to the window height.
     */
    fillParent: Boolean = true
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
    // Palette hex parsing is remembered per theme/light/type:
    // it used to re-parse 7 hex strings on every recomposition
    // of the layer (any parent state change, dialog opening…).
    val palette = remember(theme?.id, light, type) {
        val pal = theme?.palette(light)
        // Windows: b1 = accent, b2 = aura2, b3 = light ? accent : text.
        val b1 = pal?.let { parseHex(it.accent, Color(0xFFA78BFA)) }
            ?: fallbackColors(type)[0]
        val b2 = pal?.let { parseHex(it.aura2, Color(0xFFDDD6FE)) }
            ?: fallbackColors(type)[1]
        val b3 = (pal?.let {
            parseHex(if (light) it.accent else it.text, Color.White)
        } ?: fallbackColors(type)[2])
        // Upstream 07f935c kinds use more palette roles than the
        // older kinds: grad1/grad2 and the hot core color.
        val g1 = pal?.let { parseHex(it.grad1, Color.White) } ?: b1
        val g2 = pal?.let { parseHex(it.grad2, Color.White) } ?: b2
        val aura1 = pal?.let { parseHex(it.aura1, Color.White) } ?: b1
        ParticlePalette(
            b1 = b1, b2 = b2, b3 = b3, g1 = g1, g2 = g2,
            aura1 = aura1,
            hot = if (light) g1 else Color(0xFFFFF7DF)
        )
    }
    val b1 = palette.b1
    val b2 = palette.b2
    val b3 = palette.b3
    val g1 = palette.g1
    val g2 = palette.g2
    val aura1 = palette.aura1
    val hot = palette.hot
    // Per-particle radial glows (inferno embers, mist wisps, cat
    // eyes) as unit gradients, built once per palette and drawn
    // scaled/translated with the particle alpha — instead of a
    // fresh Brush.radialGradient per particle per frame.
    val glows = remember(b1, b2, hot, light) {
        ParticleGlows(
            infernoHot = unitRadial(
                Color(0xFFFFF1C2), 0.45f, b1, b1.copy(alpha = 0f)
            ),
            infernoAura = unitRadial(
                b2.copy(alpha = 1f), 0.45f, b1, b1.copy(alpha = 0f)
            ),
            mist = unitRadial(b1.copy(alpha = 1f), null, null, b2.copy(alpha = 0f)),
            foxMist = unitRadial(
                (if (light) b1 else Color.White).copy(alpha = 0.6f),
                null, null, b2.copy(alpha = 0f)
            ),
            catEye = unitRadial(hot.copy(alpha = 1f), null, null, b1.copy(alpha = 0.35f))
        )
    }
    // Ambient/inferno gradient brushes depend on canvas size, so
    // they are cached in the draw phase (rebuilt only when size,
    // theme, light mode, density or colors change); the pulse is
    // applied via draw alpha, not by rebuilding the gradient.
    val ambientBrushCache = remember { GradientBrushCache() }
    val infernoBrushCache = remember { GradientBrushCache() }
    val peak = if (light) p.peak * p.lightK else p.peak
    val emblem = remember(theme, type) {
        if (type == "butterflies") theme?.emblemPath else null
    }
    val glyphs = remember(type) {
        p.glyph?.let { g -> GLYPH_DATA[g]?.let { parseEmblemPath(it) } }
    }
    val extraGlyph = remember(type) {
        aliExtraGlyph(type)?.let { g ->
            GLYPH_DATA[g]?.let { parseEmblemPath(it) }
        }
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
    // Reduced motion: one static frame (particles already spread
    // through their envelopes at t≈3s), never a ticker.
    val reducedMotion = rememberReducedMotion()
    var tick by remember(type, reducedMotion, finiteKey) {
        mutableLongStateOf(if (reducedMotion) 90L else 0L)
    }
    LaunchedEffect(
        type, visible, resumed, finiteDurationMillis, reducedMotion, finiteKey
    ) {
        if (!visible || !resumed || reducedMotion) return@LaunchedEffect
        val maxTick = finiteDurationMillis?.let { it / 33L }
        while (maxTick == null || tick < maxTick) {
            tick++
            delay(33)
        }
    }
    if (!visible) return
    Canvas(modifier = if (fillParent) modifier.fillMaxSize() else modifier) {
        val t = tick * 0.033f
        // Upstream ambient glow behind the particles (not on
        // low-end, like PerfHint.LowEnd skipping AddAmbientGlow).
        val ambientId = theme?.id?.takeIf { it in AMBIENT_THEME_IDS }
        if (!lowEnd && ambientId != null) {
            drawAliAmbient(ambientId, t, light, aura1, b2, b1, ambientBrushCache)
        }
        for (idx in seeds.indices) {
            val s = seeds[idx]
            drawSeed(
                s, p, t, emblem, glyphs, b1, b2, b3, peak, type, inferno,
                emblemBounds, mainColors.getOrNull(idx),
                seeds.size, extraGlyph, g1, g2, hot, light, glows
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
            // Cached gradient at pulse = 1; the pulse scales it
            // via draw alpha (identical: every stop alpha was
            // base * pulse).
            drawRect(
                brush = infernoBrushCache.brush(
                    slot = 0,
                    width = size.width, height = size.height,
                    themeId = "inferno", light = light, density = density,
                    c1 = b1, c2 = b2, c3 = b1
                ) {
                    Brush.verticalGradient(
                        0.0f to b1.copy(alpha = 0f),
                        0.65f to b1.copy(alpha = 70f * k / 255f),
                        1.0f to b2.copy(alpha = 130f * k / 255f),
                        startY = size.height - glowH,
                        endY = size.height
                    )
                },
                topLeft = Offset(0f, size.height - glowH),
                size = Size(size.width, glowH),
                alpha = pulse
            )
        }
    }
}

/** Parsed palette roles for one theme/light/type (remembered). */
private data class ParticlePalette(
    val b1: Color, val b2: Color, val b3: Color,
    val g1: Color, val g2: Color, val aura1: Color, val hot: Color
)

/**
 * Unit radial gradients for the per-particle glows: center
 * (0,0), radius 1, stop alphas relative (the particle's alpha
 * is applied as draw alpha). Drawn under a translate+scale
 * transform, so one brush serves every particle/frame instead
 * of allocating a gradient per particle per frame. Stop colors
 * are normalized to the alpha the old per-frame brush set
 * explicitly (copy(alpha = particleAlpha) replaced any palette
 * alpha), so the rendered result is identical.
 */
private class ParticleGlows(
    val infernoHot: Brush,
    val infernoAura: Brush,
    val mist: Brush,
    val foxMist: Brush,
    val catEye: Brush
)

private fun unitRadial(
    start: Color, midStop: Float?, mid: Color?, end: Color
): Brush = if (midStop != null && mid != null) {
    Brush.radialGradient(
        0.0f to start,
        midStop to mid.copy(alpha = 1f),
        1.0f to end,
        center = Offset.Zero,
        radius = 1f
    )
} else {
    Brush.radialGradient(
        0.0f to start,
        1.0f to end,
        center = Offset.Zero,
        radius = 1f
    )
}

/** Draws a [unitRadial] brush as a circle of [radius] at (cx, cy). */
private fun DrawScope.drawUnitRadial(
    brush: Brush, cx: Float, cy: Float, radius: Float, alpha: Float
) {
    if (radius <= 0f || alpha <= 0f) return
    withTransform({
        translate(cx, cy)
        scale(radius, radius, Offset.Zero)
    }) {
        drawCircle(brush = brush, radius = 1f, center = Offset.Zero, alpha = alpha)
    }
}

/**
 * Draws a [unitRadial] brush clipped to an oval given in unit
 * space (the caller divides the old px oval by the old gradient
 * radius, so gradient and clip scale together exactly as the
 * per-frame brush did).
 */
private fun DrawScope.drawUnitRadialOval(
    brush: Brush, cx: Float, cy: Float, scale: Float,
    topLeft: Offset, size: Size, alpha: Float
) {
    if (scale <= 0f || alpha <= 0f) return
    withTransform({
        translate(cx, cy)
        scale(scale, scale, Offset.Zero)
    }) {
        drawOval(brush = brush, topLeft = topLeft, size = size, alpha = alpha)
    }
}

/**
 * Two-slot brush cache for the size-dependent ambient/inferno
 * gradients (same pattern as CelebrationParticles'
 * HaloBrushCache): rebuilt only when size, theme, light mode,
 * density or colors change; per-frame pulse is draw alpha.
 * Two slots cover roswaal's dual corner glow.
 */
private class GradientBrushCache {
    private var width = Float.NaN
    private var height = Float.NaN
    private var themeId: String? = null
    private var light: Boolean? = null
    private var density = Float.NaN
    private var c1: Color? = null
    private var c2: Color? = null
    private var c3: Color? = null
    private var brush0: Brush? = null
    private var brush1: Brush? = null

    fun brush(
        slot: Int, width: Float, height: Float, themeId: String,
        light: Boolean, density: Float,
        c1: Color, c2: Color, c3: Color,
        build: () -> Brush
    ): Brush {
        if (width != this.width || height != this.height ||
            themeId != this.themeId || light != this.light ||
            density != this.density ||
            c1 != this.c1 || c2 != this.c2 || c3 != this.c3
        ) {
            this.width = width; this.height = height
            this.themeId = themeId; this.light = light
            this.density = density
            this.c1 = c1; this.c2 = c2; this.c3 = c3
            brush0 = null; brush1 = null
        }
        val existing = if (slot == 0) brush0 else brush1
        if (existing != null) return existing
        val built = build()
        if (slot == 0) brush0 = built else brush1 = built
        return built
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
    val glyph: String?,
    /** Light-mode peak multiplier (upstream per-kind k; 0.8 legacy). */
    val lightK: Float = 0.8f
)

private fun paramsFor(type: String) = when (type) {
    "embers" -> KindParams(12, 3f, 7f, 8f, 16f, 0.7f, true, 18f, false, null)
    "petals" -> KindParams(10, 11f, 19f, 13f, 24f, 0.75f, false, 46f, true, "petal")
    "sparkles" -> KindParams(14, 13f, 25f, 11f, 22f, 0.8f, true, 14f, false, "spark")
    "butterflies" -> KindParams(5, 17f, 27f, 16f, 28f, 0.75f, true, 60f, false, "emblem")
    "leaves" -> KindParams(16, 10f, 20f, 10f, 22f, 0.9f, false, 48f, true, "leaf")
    "ash" -> KindParams(22, 3f, 9f, 14f, 28f, 0.6f, false, 22f, true, "shard")
    "snow" -> KindParams(18, 5f, 11f, 12f, 24f, 0.85f, false, 28f, true, "snow")
    // Upstream d2850b8b adds coin (otto) and orb (julius) glyphs;
    // coins fall and spin, orbs drift up like sparkles.
    "coins" -> KindParams(12, 8f, 16f, 12f, 22f, 0.75f, false, 30f, true, "coin")
    "orbs" -> KindParams(12, 15f, 29f, 12f, 22f, 0.8f, true, 20f, false, "orb")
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
    // Upstream 07f935c kinds: count/size/duration/peak/light-k
    // from ThemeParticles.cs Build* definitions (sizes in dp).
    "hells_snipe" -> KindParams(14, 54f, 110f, 1.6f, 3.2f, 0.9f, true, 0f, false, null, 0.72f)
    "yang_flame" -> KindParams(13, 16f, 48f, 5.5f, 10f, 0.85f, true, 10f, false, "yangblade", 0.70f)
    "ambush_blade" -> KindParams(12, 19f, 31f, 3f, 5.8f, 0.8f, false, 0f, true, "knife", 0.68f)
    "solar_corona" -> KindParams(17, 15f, 27f, 10f, 20f, 0.9f, false, 0f, true, "sunray", 0.58f)
    "territory_loop" -> KindParams(17, 13f, 23f, 3f, 5.5f, 0.9f, false, 0f, false, "alstar", 0.72f)
    "blue_lightning" -> KindParams(16, 46f, 90f, 1.8f, 3.6f, 0.95f, false, 0f, false, "cecilus_bolt", 0.72f)
    "ribbon_swirl" -> KindParams(15, 23f, 38f, 10f, 19f, 0.84f, false, 55f, false, "ribbon", 0.78f)
    "earth_bastion" -> KindParams(13, 21f, 40f, 7.5f, 14f, 0.88f, true, 0f, false, "hexshield", 0.72f)
    "arcane_sigils" -> KindParams(9, 36f, 64f, 10f, 18f, 0.88f, false, 0f, true, "sigil", 0.68f)
    "heavenly_cut" -> KindParams(8, 130f, 290f, 2.2f, 4.4f, 0.95f, false, 0f, false, null, 0.72f)
    "divine_scales" -> KindParams(17, 17f, 31f, 12f, 22f, 0.8f, false, 22f, false, "dragonscale", 0.68f)
    "unseen_shadows" -> KindParams(17, 38f, 68f, 4.2f, 7.6f, 0.86f, true, 0f, false, "unseen_hand", 0.62f)
    "velvet_spotlight" -> KindParams(15, 21f, 35f, 11f, 20f, 0.84f, false, 26f, false, "silk_fan", 0.62f)
    "fox_spirit_ledger" -> KindParams(24, 13f, 25f, 10f, 19f, 0.9f, false, 0f, true, "fox_star", 0.65f)
    "snake_shrine" -> KindParams(11, 21f, 37f, 14f, 24f, 0.84f, false, 26f, false, "snake_coil", 0.68f)
    "koyomi_bats" -> KindParams(10, 23f, 41f, 10f, 18f, 0.84f, true, 26f, false, "bat_wing", 0.68f)
    "crab_stapler" -> KindParams(12, 20f, 35f, 11f, 19f, 0.84f, false, 26f, false, "stapler_claw", 0.68f)
    "sawarineko_gaze" -> KindParams(13, 19f, 32f, 13f, 21f, 0.84f, false, 26f, false, "cat_paw", 0.55f)
    "unlimited_doll" -> KindParams(14, 17f, 30f, 9f, 16f, 0.84f, true, 26f, false, "doll_peace", 0.68f)
    "noir_deception" -> KindParams(11, 19f, 32f, 14f, 24f, 0.84f, false, 26f, false, "mask_coin", 0.68f)
    "kissshot_blood" -> KindParams(12, 20f, 35f, 12f, 22f, 0.84f, true, 26f, false, "vampire_fang", 0.68f)
    "aloha_ofuda" -> KindParams(11, 23f, 40f, 13f, 22f, 0.84f, false, 26f, false, "ofuda_slip", 0.68f)
    "shadow_eclipse" -> KindParams(10, 25f, 43f, 15f, 26f, 0.84f, false, 26f, false, "ougi_fan", 0.68f)
    "medusa_serpents" -> KindParams(18, 23f, 43f, 10f, 18f, 0.9f, true, 32f, false, "white_viper", 0.65f)
    "math_formula" -> KindParams(14, 17f, 30f, 14f, 24f, 0.84f, true, 26f, false, "math_sigma", 0.65f)
    "lost_snail" -> KindParams(11, 20f, 36f, 16f, 26f, 0.84f, false, 26f, false, "snail_shell", 0.68f)
    "rainy_devil" -> KindParams(30, 26f, 52f, 1.1f, 2.2f, 0.85f, false, 0f, false, null, 0.65f)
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
    "orb" to "F0 M0.5,10 A9.5,9.5 0 1 1 19.5,10 A9.5,9.5 0 1 1 0.5,10 Z M3,10 A7,7 0 1 1 17,10 A7,7 0 1 1 3,10 Z M6.6,10 A3.4,3.4 0 1 1 13.4,10 A3.4,3.4 0 1 1 6.6,10 Z",
    // Upstream 07f935c glyphs, verbatim from CharacterThemes.cs.
    "yangblade" to "F0 M10,0 C14,6 15,11 10,20 C5,11 6,6 10,0 Z M10,4 C8.2,8.5 8.5,12.5 10,16.5 C11.5,12.5 11.8,8.5 10,4 Z",
    "knife" to "F0 M10,0 L12.8,10 L11.2,10 L11.2,16 L13.5,16 L13.5,17.5 L6.5,17.5 L6.5,16 L8.8,16 L8.8,10 L7.2,10 Z",
    "sunray" to "F0 M10,0 L11.6,6.8 L18.5,3.5 L13.4,9 L20,10 L13.4,11 L18.5,16.5 L11.6,13.2 L10,20 L8.4,13.2 L1.5,16.5 L6.6,11 L0,10 L6.6,9 L1.5,3.5 L8.4,6.8 Z",
    "alstar" to "F1 M10,1 A9,9 0 1 1 9.99,1 Z M10,3.2 A6.8,6.8 0 1 0 10.01,3.2 Z M10,4.5 L11.4,8.6 L15.5,10 L11.4,11.4 L10,15.5 L8.6,11.4 L4.5,10 L8.6,8.6 Z",
    "cecilus_bolt" to "F0 M12.5,0 L4,9.8 L9.2,9.8 L6.2,19.8 L16.2,7.8 L11,7.8 Z M13.8,10 L19,14 L15.8,15.2 Z",
    "ribbon" to "F0 M10,9 C6.5,4 1.5,4.5 1,8.5 C0.5,12 5.5,13 9.5,10.5 Z M10,9 C13.5,4 18.5,4.5 19,8.5 C19.5,12 14.5,13 10.5,10.5 Z M9,10.5 L4.5,19 L7.5,17 L10,11.8 Z M11,10.5 L15.5,19 L12.5,17 L10,11.8 Z",
    "star" to "F0 M10,0 L12.4,7 L20,10 L12.4,13 L10,20 L7.6,13 L0,10 L7.6,7 Z",
    "hexshield" to "F1 M10,1 L18,5.5 L18,14.5 L10,19 L2,14.5 L2,5.5 Z M10,4.2 L4.8,7.2 L4.8,12.8 L10,15.8 L15.2,12.8 L15.2,7.2 Z",
    "clawmark" to "F0 M3,18 L8,2 L10,2 L5,18 Z M8,19 L13,1 L15,1 L10,19 Z M13,18 L17,4 L18.6,4 L14.6,18 Z",
    "sigil" to "F1 M10,1 A9,9 0 1 1 9.99,1 Z M10,2.8 A7.2,7.2 0 1 0 10.01,2.8 Z M10,3 L16,13.5 L4,13.5 Z M10,17 L4,6.5 L16,6.5 Z",
    "dragonscale" to "F1 M10,1 C14.5,3 17,7.5 17,12.5 C14.5,16 12,18 10,19.5 C8,18 5.5,16 3,12.5 C3,7.5 5.5,3 10,1 Z M10,5 C12.5,6.5 13.8,9 13.8,11.5 C12.3,13.6 11,15 10,16 C9,15 7.7,13.6 6.2,11.5 C6.2,9 7.5,6.5 10,5 Z",
    "unseen_hand" to "F0 M6,19 L5.5,11 C4,9.5 2.8,8 3.2,6.2 C3.8,5.5 5,6.8 6,8.2 L6.5,2.5 C7.5,2 8.2,2.8 8.3,7.5 L9.7,1.2 C10.7,1 11.4,1.8 11.3,7.3 L13,2.2 C14,2.2 14.5,3.2 13.6,8.4 L15.7,5 C16.7,5.2 16.8,6.5 14.6,11.8 L13.5,19 Z",
    "silk_fan" to "F0 M10,17.5 L1.8,7.5 Q10,1.5 18.2,7.5 Z M10,15.5 L4.5,8.5 Q10,4.8 15.5,8.5 Z M10,9.5 L10,16",
    "fox_star" to "F0 M10,1 L12.2,7.4 L19,10 L12.2,12.6 L10,19 L7.8,12.6 L1,10 L7.8,7.4 Z",
    "snake_coil" to "F0 M4,15 Q6,8 10,10 Q14,12 16,5 Q17,2 14,3 Q11,4 13,7 Q11,8 9,7 Q5,5 3,13 Z",
    "bat_wing" to "F0 M10,7 L12,4 L13,8 Q16.5,6 19,10 Q15,10.5 14,14 Q11.5,11.5 10,15 Q8.5,11.5 6,14 Q5,10.5 1,10 Q3.5,6 7,8 L8,4 Z",
    "stapler_claw" to "F0 M2,7 L18,4 L18,9 L8,11 L18,13 L18,17 L2,14 Z M6,10 L14,8.5 L14,12.5 L6,11.5 Z",
    "cat_paw" to "F0 M10,10 C13.5,10 15.5,13 15.5,15.5 C15.5,17.5 13,18.5 10,17.5 C7,18.5 4.5,17.5 4.5,15.5 C4.5,13 6.5,10 10,10 Z M5,7 A2,2.5 0 1 1 5,12 A2,2.5 0 1 1 5,7 Z M8.5,3.5 A2,2.5 0 1 1 8.5,8.5 A2,2.5 0 1 1 8.5,3.5 Z M11.5,3.5 A2,2.5 0 1 1 11.5,8.5 A2,2.5 0 1 1 11.5,3.5 Z M15,7 A2,2.5 0 1 1 15,12 A2,2.5 0 1 1 15,7 Z",
    "doll_peace" to "F0 M10,2 L17,10 L10,18 L3,10 Z M10,6 L13,10 L10,14 L7,10 Z",
    "mask_coin" to "F1 M10,1 A9,9 0 1 1 10,19 A9,9 0 1 1 10,1 Z M10,4 A6,6 0 1 0 10,16 A6,6 0 1 0 10,4 Z M7.5,7.5 L12.5,7.5 L12.5,12.5 L7.5,12.5 Z",
    "vampire_fang" to "F0 M4,4 L16,4 L12,18 L10,10 L8,18 Z",
    "ofuda_slip" to "F0 M5,1 L15,1 L15,19 L5,19 Z M7.5,4 L12.5,4 L12.5,16 L7.5,16 Z M10,6 L10,14",
    "ougi_fan" to "F0 M10,17 L2,8 Q10,2 18,8 Z M10,14 L5.5,9 Q10,5.5 14.5,9 Z",
    "white_viper" to "F0 M10,18 C6,12 14,10 10,3 L14,6 C10,11 16,13 10,18 Z",
    "math_sigma" to "F0 M3,3 L17,3 L17,6 L8,6 L13,10 L8,14 L17,14 L17,17 L3,17 L3,14 L8.5,10 L3,6 Z",
    "snail_shell" to "F0 M10,3 A7,7 0 1 1 3,10 A5,5 0 1 1 10,14 A3,3 0 1 1 10,7",
    "rain_claw" to "F0 M4,2 L10,18 L7,18 L2,2 Z M9,1 L15,18 L12,18 L7,1 Z M14,3 L19,17 L16.5,17 L12,3 Z"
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
    // Upstream 07f935c kinds: static-position fraction + two
    // spare randoms (angle/target/secondary duration). Appended
    // after the legacy fields so existing seeds keep their values.
    val y0 = rnd.nextFloat()
    val aux = rnd.nextFloat()
    val aux2 = rnd.nextFloat()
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
    mainColor: Color? = null,
    total: Int = 0,
    extraGlyph: Path? = null,
    g1: Color = b1,
    g2: Color = b2,
    hot: Color = b3,
    light: Boolean = false,
    glows: ParticleGlows
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    if (type in ALI_KINDS) {
        drawAliParticle(
            s, p, t, total, glyph, extraGlyph,
            b1, b2, g1, g2, hot, peak, type, light, glows
        )
        return
    }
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
            val sizePx = if (type in SHADOW_SLAVE_KINDS || type == "orbs" ||
                type == "sparkles"
            ) s.size * density else s.size
            val k = sizePx / 20f
            val rot = if (p.rotates) {
                s.spinDir * 360f * (((t + s.t0) / s.spinDur) % 1f)
            } else 0f
            if (type in SHADOW_SLAVE_KINDS) {
                drawShadowSlaveParticle(s, p, t, glyph, x, y, sizePx, rot, alpha, b1, b2, b3, type, mainColor)
            } else if (type == "orbs" || type == "sparkles") {
                // Aurora orbs / candle sparkles: layered like the
                // other new kinds (flat px glyphs were specks).
                val tw = if (type == "sparkles") {
                    0.55f + 0.55f * (0.5f + 0.5f * sin(
                        2f * PI.toFloat() * t / (2f * s.twinkleDur) +
                            s.swayPhase
                    ))
                } else 1f
                drawGlyphAt(glyph, x, y, sizePx * tw, rot, 1f, c)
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
                drawUnitRadial(
                    brush = if (s.colorIdx % 5 == 0) {
                        glows.infernoHot
                    } else {
                        glows.infernoAura
                    },
                    cx = x, cy = y, radius = radius, alpha = alpha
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

/**
 * Upstream 07f935c particle kinds (14 Re:Zero + 13 Monogatari;
 * aurora/candle reuse orbs/sparkles). Each kind keeps Ali's
 * ThemeParticles.cs definition — element groups (beams+reticles,
 * knives+eyes, rays+rings+sparks…), counts, size/duration ranges,
 * alpha envelopes, light-mode dimming factor and palette-color
 * roles — adapted to this layer's procedural Canvas style: sizes
 * are dp (WPF px rendered ~3x too small on the phone, the Shadow
 * Slave lesson), gradients become solid palette colors, and the
 * ambient glow (AddAmbientGlow) is drawn for the 29 new themes.
 * `lowEnd` halves the seed count like PerfHint.LowEnd; role
 * fractions keep both element groups present at half count.
 */
private val ALI_KINDS = setOf(
    "hells_snipe", "yang_flame", "ambush_blade", "solar_corona",
    "territory_loop", "blue_lightning", "ribbon_swirl",
    "earth_bastion", "arcane_sigils", "heavenly_cut",
    "divine_scales", "unseen_shadows", "velvet_spotlight",
    "fox_spirit_ledger", "snake_shrine", "koyomi_bats",
    "crab_stapler", "sawarineko_gaze", "unlimited_doll",
    "noir_deception", "kissshot_blood", "aloha_ofuda",
    "shadow_eclipse", "medusa_serpents", "math_formula",
    "lost_snail", "rainy_devil"
)

/** Themes whose upstream build adds an ambient glow band/corner. */
private val AMBIENT_THEME_IDS = setOf(
    "aurora", "candle", "shaula", "vincent", "todd", "priscilla",
    "aldebaran", "cecilus", "petra", "garfiel", "roswaal", "reid",
    "volcanica", "satella", "natsumi", "anastasia", "nadeko",
    "araragi", "hitagi", "hanekawa", "yotsugi", "kaiki",
    "shinobu", "meme", "ougi", "nadeko_medusa", "sodachi",
    "mayoi", "kanbaru"
)

/** Extra glyphs a kind draws besides its primary [KindParams.glyph]. */
private fun aliExtraGlyph(type: String): String? = when (type) {
    "ribbon_swirl" -> "star"
    "earth_bastion" -> "clawmark"
    "medusa_serpents" -> "fox_star"
    "rainy_devil" -> "rain_claw"
    else -> null
}

/** Cycle position 0..1 for a seed on its own duration. */
private fun cycleOf(s: ParticleSeed, t: Float, dur: Float = s.dur): Float {
    var cyc = ((t + s.t0) % dur) / dur
    if (cyc < 0) cyc += 1f
    return cyc
}

/** WPF keyframe envelope: 0 -> 1 by [fadeIn], hold, -> 0 at 1. */
private fun envelope(cyc: Float, fadeIn: Float, fadeOutStart: Float): Float =
    when {
        cyc < fadeIn -> cyc / fadeIn
        cyc > fadeOutStart -> (1f - cyc) / (1f - fadeOutStart)
        else -> 1f
    }

/** Sine auto-reverse 0..1 (WPF Anim + AutoReverse + SineEase). */
private fun sinePulse(t: Float, period: Float, phase: Float): Float =
    0.5f + 0.5f * sin(2f * PI.toFloat() * t / (2f * period) + phase)

/** Raw 20x20-box glyph centered at (cx, cy), size in px. */
private fun DrawScope.drawGlyphRaw(
    path: Path, cx: Float, cy: Float, sizePx: Float,
    rotDeg: Float, scaleX: Float, color: Color
) {
    val k = sizePx / 20f
    withTransform({
        translate(cx, cy)
        rotate(rotDeg, Offset.Zero)
        scale(k * scaleX, k, Offset.Zero)
        translate(-10f, -10f)
    }) {
        drawPath(path, color)
    }
}

/**
 * Layered glyph (2026-12-18 rework, Shadow Slave standard):
 * halo discs, an echo silhouette, the motif glyph, a pale
 * inner copy and a bright core — the flat single-fill glyphs
 * read as faint specks on the phone. Dark silhouettes (Satella
 * hands) skip the inner/core so they stay shadow.
 */
private fun DrawScope.drawGlyphAt(
    path: Path?,
    cx: Float,
    cy: Float,
    sizePx: Float,
    rotDeg: Float,
    scaleX: Float,
    color: Color
) {
    if (path == null || color.alpha <= 0.004f) return
    val a = color.alpha
    val dark = color.red + color.green + color.blue < 0.35f
    if (!dark) {
        drawCircle(
            color.copy(alpha = a * 0.05f),
            radius = sizePx * 0.62f, center = Offset(cx, cy)
        )
        drawCircle(
            color.copy(alpha = a * 0.09f),
            radius = sizePx * 0.42f, center = Offset(cx, cy)
        )
        drawGlyphRaw(
            path, cx, cy, sizePx * 1.16f, rotDeg, scaleX,
            color.copy(alpha = a * 0.20f)
        )
    }
    drawGlyphRaw(path, cx, cy, sizePx, rotDeg, scaleX, color)
    if (!dark) {
        drawGlyphRaw(
            path, cx, cy, sizePx * 0.58f, rotDeg, scaleX,
            lerp(color, Color.White, 0.55f).copy(alpha = a * 0.55f)
        )
        drawCircle(
            Color.White.copy(alpha = a * 0.85f),
            radius = maxOf(1.2f * density, sizePx * 0.05f),
            center = Offset(cx, cy)
        )
    }
}

/** Stroked ring, optionally dashed (territory/math rings). */
private fun DrawScope.drawRing(
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    strokePx: Float,
    dashed: Boolean = false,
    dashPhaseDeg: Float = 0f
) {
    if (radius <= 0f || color.alpha <= 0.004f) return
    val topLeft = Offset(cx - radius, cy - radius)
    val sz = Size(radius * 2f, radius * 2f)
    if (!dashed) {
        drawArc(color, 0f, 360f, false, topLeft, sz, style = Stroke(strokePx))
    } else {
        // WPF StrokeDashArray 6,4 on a 100-unit ring ≈ 24 dashes.
        for (d in 0 until 24) {
            drawArc(
                color, dashPhaseDeg + d * 15f, 9f, false,
                topLeft, sz, style = Stroke(strokePx)
            )
        }
    }
}

/**
 * Ambient glow, upstream AddAmbientGlow: a pulsing aura band
 * (top for aurora/cecilus/aldebaran, bottom otherwise, deep for
 * satella) or corner radials (roswaal dual, priscilla sun corner,
 * volcanica sky dome). Alphas are Ali's byte values / 255.
 */
private fun DrawScope.drawAliAmbient(
    themeId: String,
    t: Float,
    light: Boolean,
    aura1: Color,
    aura2: Color,
    accent: Color,
    cache: GradientBrushCache
) {
    val k = if (light) 0.48f else 1f
    val w = size.width
    val h = size.height
    // Cached gradient at pulse = 1; pulse applied as draw alpha
    // (identical: every stop alpha was base * pulse).
    fun corner(
        slot: Int, col: Color, cx: Float, cy: Float, r: Float, maxAlpha: Float
    ) {
        val pulse = 0.55f + 0.45f * sinePulse(t, 5.2f, 0f)
        drawRect(
            brush = cache.brush(
                slot = slot, width = w, height = h, themeId = themeId,
                light = light, density = density,
                c1 = aura1, c2 = aura2, c3 = accent
            ) {
                Brush.radialGradient(
                    0f to col.copy(alpha = maxAlpha * k),
                    0.5f to col.copy(alpha = maxAlpha * 0.35f * k),
                    1f to col.copy(alpha = 0f),
                    center = Offset(cx, cy),
                    radius = r
                )
            },
            size = size,
            alpha = pulse
        )
    }
    when (themeId) {
        "roswaal" -> {
            corner(0, aura1, 0f, 0f, maxOf(w, h) * 0.75f, 66f / 255f)
            corner(1, aura2, w, h, maxOf(w, h) * 0.75f, 62f / 255f)
            return
        }
        "priscilla" -> {
            corner(0, aura1, w, 0f, maxOf(w, h) * 0.8f, 78f / 255f)
            return
        }
        "volcanica" -> {
            corner(0, aura1, w / 2f, 0f, maxOf(w, h) * 0.7f, 68f / 255f)
            return
        }
    }
    val fromTop = themeId == "aurora" || themeId == "cecilus" ||
        themeId == "aldebaran"
    val deep = themeId == "satella"
    val bandH = maxOf(95f * density, h * if (deep) 0.36f else 0.24f)
    val mid = (if (deep) 74f else 34f) / 255f * k
    val edge = (if (deep) 136f else 68f) / 255f * k
    val pulse = 0.48f + 0.52f * sinePulse(t, 4.8f, 0f)
    val top = if (fromTop) 0f else h - bandH
    drawRect(
        brush = cache.brush(
            slot = 0, width = w, height = h, themeId = themeId,
            light = light, density = density,
            c1 = aura1, c2 = aura2, c3 = accent
        ) {
            Brush.verticalGradient(
                0f to (if (fromTop) aura1.copy(alpha = edge)
                else accent.copy(alpha = 0f)),
                0.42f to (if (fromTop) aura2.copy(alpha = mid)
                else accent.copy(alpha = mid)),
                1f to (if (fromTop) accent.copy(alpha = 0f)
                else aura2.copy(alpha = edge)),
                startY = top,
                endY = top + bandH
            )
        },
        topLeft = Offset(0f, top),
        size = Size(w, bandH),
        alpha = pulse
    )
}

/**
 * One upstream-07f935c particle. Colors follow Ali's Build()
 * argument roles: b1 = accent, b2 = aura2, g1 = grad1,
 * g2 = grad2, hot = light ? grad1 : #FFF7DF. [peak] already
 * carries the kind's light-mode dimming factor.
 */
private fun DrawScope.drawAliParticle(
    s: ParticleSeed,
    p: KindParams,
    t: Float,
    total: Int,
    glyph: Path?,
    extraGlyph: Path?,
    b1: Color,
    b2: Color,
    g1: Color,
    g2: Color,
    hot: Color,
    peak: Float,
    type: String,
    light: Boolean,
    glows: ParticleGlows
) {
    val w = size.width
    val h = size.height
    val i = s.colorIdx
    val dp = density
    // Primary element-group size, keeping both groups at lowEnd.
    fun primary(frac: Float): Int =
        maxOf(1, (total * frac + 0.5f).toInt()).coerceAtMost(total)
    val cyc = cycleOf(s, t)
    val swayX = s.swayAmp * dp *
        sin(2f * PI.toFloat() * (t + s.t0) / (2f * s.swayPeriod) + s.swayPhase)
    val fallY = -30f * dp + cyc * (h + 60f * dp)
    val riseY = h + 30f * dp - cyc * (h + 60f * dp)
    val fade = envelope(cyc, 0.16f, 0.84f)
    // Normalized seed size 0..1 within the kind's range.
    val u = ((s.size - p.sizeMin) / (p.sizeMax - p.sizeMin).coerceAtLeast(1f))
        .coerceIn(0f, 1f)

    when (type) {
        "hells_snipe" -> {
            if (i < primary(10f / 14f)) {
                // Laser beam shooting up at an angle, gradient tail.
                val len = s.size * dp
                val angle = (s.aux - 0.5f) * 68f
                val rad = angle * PI.toFloat() / 180f
                val y = h + 60f * dp - cyc * (h + len + 120f * dp)
                val x = (0.06f + 0.88f * s.x0) * w +
                    sin(rad) * cyc * (h + len) * 0.55f
                val a = peak * envelope(cyc, 0.18f, 0.7f)
                val col = if (i % 3 == 0) b2 else hot
                val dx = sin(rad) * len
                val dy = cos(rad) * len
                // Head bright, tail transparent (3 segments).
                for (seg in 0 until 3) {
                    val f0 = seg / 3f
                    val f1 = (seg + 1) / 3f
                    drawLine(
                        col.copy(alpha = a * (1f - f0 * 0.85f)),
                        Offset(x + dx * f0, y + dy * f0),
                        Offset(x + dx * f1, y + dy * f1),
                        strokeWidth = (3f + u * 2.2f) * dp,
                        cap = StrokeCap.Round
                    )
                }
            } else {
                // Three-dot scorpion reticle: ring shrinking in,
                // rotating 120 degrees, fading by 65%.
                val dur = 3.2f + s.aux * 2f
                val c = cycleOf(s, t, dur)
                val a = peak * 0.83f * envelope(c, 0.2f, 0.45f) *
                    if (c > 0.65f) 0f else 1f
                if (a <= 0.004f) return
                val cx = (0.12f + 0.76f * s.x0) * w
                val cy = (0.1f + 0.8f * s.y0) * h
                val scale = 1.6f - 0.85f * c
                val r = 17f * dp * scale
                drawRing(cx, cy, r, b2.copy(alpha = a * 0.85f), 1.7f * dp)
                for (d in 0 until 3) {
                    val ang = (d * 120f - 90f + c * 120f) *
                        PI.toFloat() / 180f
                    drawCircle(
                        b2.copy(alpha = a),
                        radius = 3f * dp * scale,
                        center = Offset(
                            cx + cos(ang) * 16f * dp * scale,
                            cy + sin(ang) * 16f * dp * scale
                        )
                    )
                }
            }
        }
        "yang_flame" -> {
            // Royal flame blades rising part-way and breathing.
            val tall = i % 2 == 0
            val sz = if (tall) 32f + u * 20f else 17f + u * 11f
            val target = h * (0.12f + s.aux * 0.36f)
            val ease = 0.5f - 0.5f * cos(cyc * PI.toFloat())
            val y = (h + 20f * dp) + (target - h - 20f * dp) * ease
            val breathe = 0.75f + 0.5f * sinePulse(t, s.twinkleDur, s.swayPhase)
            val a = (if (tall) 0.62f else 0.85f) / 0.85f * peak *
                envelope(cyc, 0.22f, 0.78f)
            val col = if (i % 3 == 0) b2 else lerp(hot, b1, 0.45f)
            drawGlyphAt(
                glyph, s.x0 * w + swayX * 0.4f, y,
                sz * dp * breathe, 0f, 0.52f, col.copy(alpha = a)
            )
        }
        "ambush_blade" -> {
            if (i < primary(8f / 11f)) {
                // Thrown knife crossing the screen, spinning.
                val fromLeft = i % 2 == 0
                val travel = (w + 60f * dp) * cyc
                val x = if (fromLeft) -30f * dp + travel
                else w + 30f * dp - travel
                val y = h * (0.1f + s.y0 * 0.75f) +
                    (s.aux - 0.35f) * 105f * dp * cyc
                val spin = (if (fromLeft) 720f else -720f) *
                    ((t + s.t0) / (0.9f + s.aux2 * 0.6f) % 1f)
                val a = peak * envelope(cyc, 0.1f, 0.8f)
                drawGlyphAt(
                    glyph, x, y, s.size * dp, spin, 1f,
                    lerp(hot, g1, 0.45f).copy(alpha = a)
                )
            } else {
                // Werewolf eye pair flashing in the dark.
                val dur = 4.5f + s.aux * 3f
                val c = cycleOf(s, t, dur)
                val a = if (c < 0.5f || c > 0.76f) 0f
                else peak * 0.88f / 0.8f *
                    envelope((c - 0.5f) / 0.26f, 0.46f, 0.62f)
                if (a <= 0.004f) return
                val cx = (0.12f + 0.76f * s.x0) * w
                val cy = (0.1f + 0.8f * s.y0) * h
                for (side in 0 until 2) {
                    val ex = cx + (if (side == 0) -10f else 10f) * dp
                    drawOval(
                        b2.copy(alpha = a),
                        topLeft = Offset(ex - 5f * dp, cy - 2.3f * dp),
                        size = Size(10f * dp, 4.6f * dp)
                    )
                }
            }
        }
        "solar_corona" -> {
            val rays = primary(5f / 16f)
            val rings = primary(3f / 16f)
            when {
                i < rays -> {
                    // Sun ray sweeping from the top-right corner.
                    val baseAngle = 16f + i * 16f
                    val sweep = baseAngle - 8f + 16f *
                        sinePulse(t, 7f + s.aux * 5f, s.swayPhase)
                    val pulse = 0.28f + 0.57f *
                        sinePulse(t, 4f + s.aux2 * 3f, s.swayPhase)
                    val len = maxOf(w, h) * 0.95f
                    val rad = (180f - sweep) * PI.toFloat() / 180f
                    val ox = w - 12f * dp
                    val oy = -10f * dp
                    val halfW = (13f + u * 15f) * dp
                    val px = cos(rad + PI.toFloat() / 2f) * halfW
                    val py = sin(rad + PI.toFloat() / 2f) * halfW
                    val ex = ox + cos(rad) * len
                    val ey = oy + sin(rad) * len
                    val path = shadowScratchPath
                    path.reset()
                    path.moveTo(ox - px, oy - py)
                    path.lineTo(ox + px, oy + py)
                    path.lineTo(ex + px * 2.2f, ey + py * 2.2f)
                    path.lineTo(ex - px * 2.2f, ey - py * 2.2f)
                    path.close()
                    drawPath(
                        path,
                        lerp(b2, b1, 0.35f).copy(
                            alpha = peak * 0.22f * pulse
                        )
                    )
                }
                i < rays + rings -> {
                    // Corona ring expanding from the corner.
                    val idx = i - rays
                    val dur = 6.5f
                    var c = ((t - idx * dur / maxOf(1, rings)) % dur) / dur
                    if (c < 0) c += 1f
                    val r = 70f * dp * (0.4f + 2.4f * c)
                    val a = peak * 0.55f * envelope(c, 0.2f, 0.55f)
                    drawRing(
                        w - 25f * dp, -22f * dp, r,
                        b2.copy(alpha = a), 1.6f * dp
                    )
                }
                else -> {
                    // Royal sun spark, spinning and twinkling in place.
                    val tw = 0.4f + 0.6f *
                        sinePulse(t, s.twinkleDur * 1.8f, s.swayPhase)
                    val spin = 360f * ((t + s.t0) / s.dur % 1f)
                    val col = if (i % 2 == 0) lerp(hot, b1, 0.5f) else b2
                    drawGlyphAt(
                        glyph, s.x0 * w, s.y0 * h, s.size * dp,
                        spin, 1f, col.copy(alpha = peak * tw)
                    )
                }
            }
        }
        "territory_loop" -> {
            if (i < primary(4f / 16f)) {
                // Dashed territory ring expanding and rotating.
                val dur = 5f + s.aux * 3.5f
                val c = cycleOf(s, t, dur)
                val r = 50f * dp * (0.35f + 1.85f * c)
                val a = peak * envelope(c, 0.18f, 0.7f) *
                    (0.9f - 0.35f * c) / 0.9f
                val col = if (i % 2 == 0) b1 else b2
                val spin = (if (i % 2 == 0) 180f else -180f) *
                    ((t + s.t0) / (dur * 2f) % 1f)
                drawRing(
                    (0.18f + 0.64f * s.x0) * w,
                    (0.15f + 0.7f * s.y0) * h,
                    r, col.copy(alpha = a), 2.1f * dp,
                    dashed = true, dashPhaseDeg = spin
                )
            } else {
                // Aldebaran star with a time-loop glitch jump.
                val glitch = when {
                    cyc < 0.74f -> 0f
                    cyc < 0.78f -> -14f * dp
                    cyc < 0.82f -> 9f * dp
                    else -> 0f
                }
                val tw = 0.4f + 0.6f *
                    sinePulse(t, s.twinkleDur * 1.4f, s.swayPhase)
                val col = if (i % 3 == 0) b2 else b1
                drawGlyphAt(
                    glyph,
                    (0.08f + 0.84f * s.x0) * w + glitch,
                    (0.06f + 0.88f * s.y0) * h,
                    s.size * dp, 0f, 1f, col.copy(alpha = peak * tw)
                )
            }
        }
        "blue_lightning" -> {
            if (i < primary(9f / 16f)) {
                // Branching bolt flashing in bursts.
                val a = peak * when {
                    cyc < 0.04f -> cyc / 0.04f
                    cyc < 0.08f -> 1f - 0.79f * (cyc - 0.04f) / 0.04f
                    cyc < 0.11f -> 0.21f + 0.68f * (cyc - 0.08f) / 0.03f
                    cyc < 0.22f -> 0.89f * (1f - (cyc - 0.11f) / 0.11f)
                    else -> 0f
                }
                if (a <= 0.004f) return
                val col = if (i % 3 == 0) hot else b1
                drawGlyphAt(
                    glyph,
                    (0.1f + 0.8f * s.x0) * w,
                    (0.08f + 0.84f * s.y0) * h,
                    s.size * dp, (s.aux - 0.5f) * 76f, 1f,
                    col.copy(alpha = a)
                )
            } else {
                // Afterimage speed streak zipping across.
                val dur = 0.9f + s.aux * 0.9f
                val c = cycleOf(s, t, dur)
                val len = (90f + s.aux2 * 120f) * dp
                val x = -len + c * (w + len * 2f)
                val y = (0.06f + 0.88f * s.y0) * h
                val a = peak * 0.9f * envelope(c, 0.2f, 0.8f)
                for (seg in 0 until 3) {
                    val f0 = seg / 3f
                    val f1 = (seg + 1) / 3f
                    drawLine(
                        b2.copy(alpha = a * (0.25f + 0.75f * f0)),
                        Offset(x + len * f0, y),
                        Offset(x + len * f1, y),
                        strokeWidth = (2.5f + u * 1.7f) * dp,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
        "ribbon_swirl" -> {
            // Silk ribbons (2/3) and stitching stars (1/3) falling.
            val isRibbon = i % 3 != 0
            val sz = if (isRibbon) s.size else 12f + u * 8f
            val tilt = -32f + 64f *
                sinePulse(t, 2.2f + s.aux * 1.8f, s.swayPhase)
            val col = if (i % 2 == 0) lerp(g1, b1, 0.5f)
            else lerp(b2, b1, 0.5f)
            drawGlyphAt(
                if (isRibbon) glyph else extraGlyph,
                s.x0 * w + swayX * if (isRibbon) 1f else 0.4f,
                fallY, sz * dp, tilt, 1f,
                col.copy(alpha = peak * fade)
            )
        }
        "earth_bastion" -> {
            if (i < primary(10f / 12f)) {
                // Hex shield rising part-way, tilting.
                val target = h * (0.05f + s.aux * 0.4f)
                val ease = 1f - (1f - cyc) * (1f - cyc) * (1f - cyc)
                val y = (h + 25f * dp) + (target - h - 25f * dp) * ease
                val tilt = -20f + 40f *
                    sinePulse(t, 3.5f + s.aux2 * 2.5f, s.swayPhase)
                val a = peak * envelope(cyc, 0.16f, 0.76f)
                val col = if (i % 3 == 0) b1 else lerp(g1, g2, 0.5f)
                drawGlyphAt(
                    glyph, s.x0 * w, y, s.size * dp, tilt, 1f,
                    col.copy(alpha = a)
                )
            } else {
                // Golden tiger claw mark flashing open.
                val dur = 4.2f + s.aux * 2.3f
                val c = cycleOf(s, t, dur)
                val a = if (c > 0.36f) 0f
                else peak * 0.93f * envelope(c / 0.36f, 0.33f, 0.55f)
                if (a <= 0.004f) return
                val scale = 0.6f + 0.75f * c
                drawGlyphAt(
                    extraGlyph,
                    (0.2f + 0.6f * s.x0) * w,
                    h * (0.25f + s.y0 * 0.47f),
                    74f * dp * scale, (s.aux2 - 0.5f) * 50f, 1f,
                    b1.copy(alpha = a)
                )
            }
        }
        "arcane_sigils" -> {
            // Six-element magic circle floating and spinning.
            val spin = (if (i % 2 == 0) 360f else -360f) *
                ((t + s.t0) / s.dur % 1f)
            val floatY = -18f * dp + 36f * dp *
                sinePulse(t, 3.5f + s.aux * 2.7f, s.swayPhase)
            val pulse = 0.42f + (peak - 0.42f) *
                sinePulse(t, 2.6f + s.aux2 * 2.4f, s.swayPhase)
            val col = when (i % 3) {
                0 -> g1
                1 -> b2
                else -> b1
            }
            drawGlyphAt(
                glyph,
                (0.12f + 0.76f * s.x0) * w,
                (0.1f + 0.8f * s.y0) * h + floatY,
                s.size * dp, spin, 1f, col.copy(alpha = pulse)
            )
        }
        "heavenly_cut" -> {
            // Space slash snapping open and vanishing.
            val a = peak * when {
                cyc < 0.05f -> cyc / 0.05f
                cyc < 0.22f -> 1f - (cyc - 0.05f) / 0.17f
                else -> 0f
            }
            if (a <= 0.004f) return
            val scaleX = when {
                cyc < 0.06f -> 0.05f + 1.1f * cyc / 0.06f
                cyc < 0.18f -> 1.15f + 0.15f * (cyc - 0.06f) / 0.12f
                else -> 1.3f
            }
            val len = minOf(s.size * dp, w * 0.85f) * scaleX
            val angle = (s.aux - 0.5f) * 96f
            val rad = angle * PI.toFloat() / 180f
            val cx = (0.15f + 0.7f * s.x0) * w
            val cy = (0.1f + 0.8f * s.y0) * h
            val dx = cos(rad) * len / 2f
            val dy = sin(rad) * len / 2f
            val col = if (i % 2 == 0) hot else b1
            val thick = (if (i % 2 == 0) 4.8f else 3.4f) * dp *
                if (cyc < 0.2f) 1f + 1.4f * (1f - cyc / 0.2f) else 1f
            for (seg in 0 until 3) {
                val f0 = seg / 3f
                val f1 = (seg + 1) / 3f
                drawLine(
                    col.copy(alpha = a * (0.3f + 0.7f * f0)),
                    Offset(cx - dx + dx * 2f * f0, cy - dy + dy * 2f * f0),
                    Offset(cx - dx + dx * 2f * f1, cy - dy + dy * 2f * f1),
                    strokeWidth = thick,
                    cap = StrokeCap.Round
                )
            }
        }
        "divine_scales" -> {
            if (i < primary(14f / 16f)) {
                // Dragon scale drifting down, flipping.
                val flip = 1f - 0.75f *
                    sinePulse(t, 2.2f + s.aux * 2f, s.swayPhase)
                val col = if (i % 4 == 0) lerp(hot, b2, 0.5f)
                else lerp(g1, b1, 0.5f)
                drawGlyphAt(
                    glyph, s.x0 * w + swayX * 0.5f, fallY,
                    s.size * dp, 0f, flip,
                    col.copy(alpha = peak * envelope(cyc, 0.18f, 0.82f))
                )
            } else {
                // Divine halo ring breathing at the top.
                val idx = i - primary(14f / 16f)
                val breathe = 0.92f + 0.16f *
                    sinePulse(t, 6f + idx * 2f, 0f)
                val r = (110f + idx * 45f) * dp * breathe
                drawRing(
                    w / 2f, -r * 0.16f, r,
                    b2.copy(alpha = peak * 0.48f), 1.8f * dp
                )
            }
        }
        "unseen_shadows" -> {
            if (i < primary(7f / 17f)) {
                // Shadow hand creeping up from the bottom edge.
                val sz = s.size * dp
                val hands = primary(7f / 17f)
                val cx = (i + 0.5f) * (w / hands) + (s.aux - 0.5f) * 48f * dp
                val creep = sz * 0.45f - sz * 0.7f *
                    sinePulse(t, 4.2f + s.aux2 * 3.4f, s.swayPhase)
                val curl = -12f + 24f *
                    sinePulse(t, 3.5f + s.aux * 2.7f, s.swayPhase)
                val pulse = peak * (0.37f + 0.63f *
                    sinePulse(t, 3f + s.aux2 * 2.8f, s.swayPhase))
                val handCol = if (light) b2.copy(alpha = pulse * 0.55f)
                else Color(0xFF0A0412).copy(alpha = pulse)
                drawGlyphAt(
                    glyph, cx, h - sz * 0.35f + creep,
                    sz * 1.15f, curl, 0.87f, handCol
                )
                // Violet outline pass (upstream Stroke).
                drawGlyphAt(
                    glyph, cx, h - sz * 0.35f + creep,
                    sz * 1.15f, curl, 0.87f,
                    b1.copy(alpha = pulse * 0.38f)
                )
            } else {
                // Amethyst mist wisp rising part-way.
                val dur = 9f + s.aux * 7f
                val c = cycleOf(s, t, dur)
                val target = h * (0.15f + s.aux2 * 0.45f)
                val y = (h + 20f * dp) + (target - h - 20f * dp) * c
                val sz = (27f + u * 23f) * dp
                val a = peak * 0.8f * envelope(c, 0.2f, 0.6f)
                drawUnitRadial(
                    brush = glows.mist,
                    cx = s.x0 * w + swayX, cy = y,
                    radius = sz / 2f, alpha = a
                )
            }
        }
        "velvet_spotlight" -> {
            if (i < primary(2f / 14f)) {
                // Stage spotlight beam sweeping from a top corner.
                val fromLeft = i == 0
                val sweep = (if (fromLeft) -12f else 12f) +
                    (if (fromLeft) 22f else -22f) *
                    sinePulse(t, 7.5f + i * 2f, 0f)
                val ox = if (fromLeft) 30f * dp else w - 30f * dp
                val rad = (90f + sweep) * PI.toFloat() / 180f
                val len = h * 0.95f
                val ex = ox + cos(rad) * len
                val ey = sin(rad) * len
                val halfTop = 55f * dp
                val halfBot = 135f * dp
                val path = shadowScratchPath
                path.reset()
                path.moveTo(ox - halfTop, -20f * dp)
                path.lineTo(ox + halfTop, -20f * dp)
                path.lineTo(ex + halfBot, ey)
                path.lineTo(ex - halfBot, ey)
                path.close()
                val col = if (fromLeft) b1 else g1
                drawPath(path, col.copy(alpha = peak * 0.24f))
            } else {
                // Silk fan falling and rocking.
                val rock = -22f + 44f *
                    sinePulse(t, 2.4f + s.aux * 1.6f, s.swayPhase)
                val col = if (i % 3 == 0) lerp(g1, b2, 0.5f)
                else lerp(hot, b1, 0.5f)
                drawGlyphAt(
                    glyph, s.x0 * w + swayX, fallY,
                    s.size * dp, rock, 1f,
                    col.copy(alpha = peak * envelope(cyc, 0.18f, 0.82f))
                )
            }
        }
        "fox_spirit_ledger" -> {
            if (i < primary(9f / 24f)) {
                // White fox-scarf mist wisp drifting sideways.
                val dur = 14f + s.aux * 10f
                val c = cycleOf(s, t, dur)
                val sz = (29f + u * 25f) * dp
                val x = -60f * dp + c * (w + 120f * dp)
                val bob = -14f * dp + 28f * dp *
                    sinePulse(t, 3.5f + s.aux2 * 2.7f, s.swayPhase)
                val y = (0.12f + 0.76f * s.y0) * h + bob
                val a = peak * 0.78f * envelope(c, 0.22f, 0.78f)
                // Unit-space oval: old px oval / old gradient
                // radius (sz * 0.7); brush start alpha 0.6 is
                // baked in, draw alpha carries `a`.
                drawUnitRadialOval(
                    brush = glows.foxMist,
                    cx = x, cy = y, scale = sz * 0.7f,
                    topLeft = Offset(-1f, -0.425f / 0.7f),
                    size = Size(2f, 0.85f / 0.7f),
                    alpha = a
                )
            } else {
                // Kararagi star falling, spinning, twinkling.
                val spin = 360f * ((t + s.t0) / (8f + s.aux * 6f) % 1f)
                val tw = 0.45f + 0.55f *
                    sinePulse(t, s.twinkleDur * 1.8f, s.swayPhase)
                val col = when (i % 3) {
                    0 -> lerp(hot, g2, 0.5f)
                    1 -> lerp(hot, b2, 0.5f)
                    else -> lerp(hot, b1, 0.5f)
                }
                drawGlyphAt(
                    glyph, s.x0 * w, fallY, s.size * dp, spin, 1f,
                    col.copy(alpha = peak * fade * tw)
                )
            }
        }
        "sawarineko_gaze" -> {
            if (i < primary(4f / 12f)) {
                // Amber cat-eye pair blinking in shadow.
                val dur = 7f + s.aux * 5f
                val c = cycleOf(s, t, dur)
                val a = peak * 0.89f * when {
                    c < 0.25f -> c / 0.25f
                    c < 0.45f -> 1f
                    c < 0.6f -> 1f - (c - 0.45f) / 0.15f
                    else -> 0f
                }
                if (a <= 0.004f) return
                val cx = (0.15f + 0.7f * s.x0) * w
                val cy = (0.12f + 0.76f * s.y0) * h
                for (side in 0 until 2) {
                    val ex = cx + (if (side == 0) -18f else 18f) * dp
                    // Unit-space oval: old px oval / old gradient
                    // radius (12.5dp); end-stop alpha 0.35 baked
                    // in, draw alpha carries `a`.
                    drawUnitRadialOval(
                        brush = glows.catEye,
                        cx = ex, cy = cy, scale = 12.5f * dp,
                        topLeft = Offset(-9f / 12.5f, -1f),
                        size = Size(18f / 12.5f, 25f / 12.5f),
                        alpha = a
                    )
                    // Slit pupil.
                    drawOval(
                        Color(0xFF0A0A0A).copy(alpha = a * 0.85f),
                        topLeft = Offset(ex - 1.5f * dp, cy - 8f * dp),
                        size = Size(3f * dp, 16f * dp)
                    )
                }
            } else {
                // Quiet paw prints drifting down.
                val rock = -24f + 48f *
                    sinePulse(t, 2.4f + s.aux * 2.4f, s.swayPhase)
                val col = if (i % 3 == 0) lerp(b1, g1, 0.5f)
                else lerp(hot, g1, 0.5f)
                drawGlyphAt(
                    glyph, s.x0 * w + swayX, fallY,
                    s.size * dp, rock, 1f,
                    col.copy(alpha = peak * envelope(cyc, 0.18f, 0.82f))
                )
            }
        }
        "medusa_serpents" -> {
            if (i < primary(13f / 18f)) {
                // White serpent weaving upward, alpha breathing.
                val weave = -32f * dp + 64f * dp *
                    sinePulse(t, 2.2f + s.aux * 1.8f, s.swayPhase)
                val pulse = 0.31f + 0.69f *
                    sinePulse(t, 2.5f + s.aux2 * 2f, s.swayPhase)
                val col = lerp(hot, if (light) g1 else b1, 0.4f)
                drawGlyphAt(
                    glyph, s.x0 * w + weave, riseY,
                    s.size * 1.2f * dp, 0f, 0.83f,
                    col.copy(alpha = peak * fade * pulse)
                )
            } else {
                // Shrine-gold star rising (upstream fox_star drift).
                val rock = -24f + 48f *
                    sinePulse(t, 2.4f + s.aux * 2.4f, s.swayPhase)
                val col = if (i % 3 == 0) lerp(g1, b2, 0.5f)
                else lerp(hot, b2, 0.5f)
                drawGlyphAt(
                    extraGlyph, s.x0 * w + swayX, riseY,
                    (13f + u * 8f) * dp, rock, 1f,
                    col.copy(alpha = peak * envelope(cyc, 0.18f, 0.82f))
                )
            }
        }
        "math_formula" -> {
            if (i < primary(2f / 13f)) {
                // Chalk geometry ring rotating in the corner.
                val d = (160f + i * 95f) * dp
                val spin = (if (i == 0) 360f else -360f) *
                    ((t + s.t0) / (36f + i * 14f) % 1f)
                drawRing(
                    w - d * 0.22f, h - d * 0.22f, d / 2f,
                    g2.copy(alpha = peak * 0.58f), 1.7f * dp,
                    dashed = true, dashPhaseDeg = spin
                )
            } else {
                // Sigma glyph rising like chalk dust.
                val rock = -24f + 48f *
                    sinePulse(t, 2.4f + s.aux * 2.4f, s.swayPhase)
                val col = if (i % 3 == 0) lerp(g1, b1, 0.5f)
                else lerp(hot, b1, 0.5f)
                drawGlyphAt(
                    glyph, s.x0 * w + swayX, riseY,
                    s.size * dp, rock, 1f,
                    col.copy(alpha = peak * envelope(cyc, 0.18f, 0.82f))
                )
            }
        }
        "rainy_devil" -> {
            if (i < primary(24f / 30f)) {
                // Slanted midnight rain streak.
                val len = s.size * dp
                val y = -60f * dp + cyc * (h + 120f * dp)
                val x = s.x0 * (w + 80f * dp) - 40f * dp -
                    cyc * h * 0.24f
                val rad = 14f * PI.toFloat() / 180f
                val dx = -sin(rad) * len
                val dy = cos(rad) * len
                for (seg in 0 until 2) {
                    val f0 = seg / 2f
                    val f1 = (seg + 1) / 2f
                    drawLine(
                        g2.copy(alpha = peak * (0.25f + 0.75f * f0)),
                        Offset(x + dx * f0, y + dy * f0),
                        Offset(x + dx * f1, y + dy * f1),
                        strokeWidth = 2.5f * dp,
                        cap = StrokeCap.Round
                    )
                }
            } else {
                // Rainy-devil claw glyph falling.
                val col = if (i % 3 == 0) lerp(b1, g1, 0.5f)
                else lerp(g2, g1, 0.5f)
                drawGlyphAt(
                    extraGlyph, s.x0 * w + swayX, fallY,
                    (19f + u * 13f) * dp, 0f, 1f,
                    col.copy(alpha = peak * envelope(cyc, 0.18f, 0.82f))
                )
            }
        }
        else -> {
            // Monogatari glyph drift (upstream BuildGlyphDrift):
            // unique glyph per character, sway, optional rock,
            // gradient fill approximated by palette colors.
            val rockKind = type != "crab_stapler" &&
                type != "kissshot_blood"
            val rock = if (rockKind) {
                -24f + 48f * sinePulse(t, 2.4f + s.aux * 2.4f, s.swayPhase)
            } else {
                0f
            }
            val cB = when (type) {
                "koyomi_bats", "lost_snail" -> b2
                "crab_stapler", "noir_deception", "shadow_eclipse" -> g2
                else -> g1
            }
            val col = if (i % 3 == 0) lerp(cB, hot, 0.45f)
            else lerp(hot, b1, 0.35f)
            drawGlyphAt(
                glyph, s.x0 * w + swayX,
                if (p.rising) riseY else fallY,
                s.size * dp, rock, 1f,
                col.copy(alpha = peak * envelope(cyc, 0.18f, 0.82f))
            )
        }
    }
}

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
