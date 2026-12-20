package com.novelfa.reader.theme

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelfa.reader.R
import com.novelfa.reader.domain.CharacterTheme
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Shared pieces of the celebration rework (theme unlock, rank-up,
 * hidden achievement, quest): reduced-motion handling, the theme
 * emblem hero and the mystery reveal. All animations here are
 * finite one-shots; brushes/paths are remembered, never rebuilt
 * per frame.
 */

/**
 * True when the system animator duration scale is 0 (developer
 * options / accessibility "remove animations"): celebrations then
 * show their final state instantly — no springs, no flips, and
 * the particle layers do not tick (see CelebrationParticles and
 * ParticleLayer, which read the same helper).
 */
@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (e: Exception) {
            false
        }
    }
}

/**
 * One theme's emblem at [size]: the parsed emblem path filled
 * with the theme's dark accent→grad1 gradient (same treatment as
 * the picker rows in CharacterSheet), or — when the theme has no
 * emblem data — its initial letter on an accent disc.
 */
@Composable
private fun ThemeEmblem(
    theme: CharacterTheme,
    isEnglishUi: Boolean,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val emblem = remember(theme.id) { theme.emblemPath }
    val brush = remember(theme.id) {
        Brush.linearGradient(
            colors = listOf(
                parseHex(theme.dark.accent, Color(0xFFA78BFA)),
                parseHex(theme.dark.grad1, Color.White)
            )
        )
    }
    if (emblem != null) {
        Canvas(modifier = modifier.size(size)) {
            // Emblems live in a 100x100 space (see CharacterSheet).
            val scale = this.size.minDimension / 100f
            withTransform({ scale(scale, scale, Offset.Zero) }) {
                drawPath(path = emblem, brush = brush)
            }
        }
    } else {
        val disc = remember(theme.id) {
            parseHex(theme.dark.accent, Color(0xFFA78BFA))
        }
        val onDisc = remember(theme.id) {
            parseHex(theme.dark.bg, Color.White)
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(disc),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = theme.displayName(isEnglishUi).firstOrNull()?.toString() ?: "?",
                color = onDisc,
                fontSize = (size.value * 0.45f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Theme-unlock hero: the emblem springs in (scale + alpha) inside
 * an expanding glow ring in the theme's own accent, with the
 * theme name as the headline and its tagline under it. Extra
 * themes from a multi-theme unlock sit below as small emblems
 * with their names, so every unlocked theme is shown, not just
 * the hero. The caller puts the theme's own ParticleLayer behind
 * the dialog content.
 */
@Composable
fun ThemeUnlockHero(
    theme: CharacterTheme,
    others: List<CharacterTheme>,
    isEnglishUi: Boolean,
    light: Boolean,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val reveal = remember(theme.id) {
        Animatable(if (reducedMotion) 1f else 0f)
    }
    LaunchedEffect(reveal, reducedMotion) {
        if (reducedMotion) {
            reveal.snapTo(1f)
        } else if (reveal.value < 1f) {
            reveal.animateTo(
                1f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
    }
    // Deferred read: reveal is read only inside the Canvas /
    // graphicsLayer lambdas below (draw phase), never in
    // composition — the spring no longer recomposes the whole
    // hero (texts, emblems, rows) on every frame.
    val accent = remember(theme.id) {
        parseHex(theme.dark.accent, Color(0xFFA78BFA))
    }
    val aura = remember(theme.id) {
        parseHex(theme.dark.aura2, accent)
    }
    // Name in the theme's color, kept readable on the dialog card:
    // the bright gradient stop on dark cards, the deep accent on
    // light ones.
    val nameColor = remember(theme.id, light) {
        if (light) {
            parseHex(theme.light.accentDark, accent)
        } else {
            parseHex(theme.dark.grad1, accent)
        }
    }
    val glowBrush = remember(theme.id) {
        Brush.radialGradient(
            colors = listOf(aura.copy(alpha = 0.35f), aura.copy(alpha = 0f))
        )
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(140.dp),
            contentAlignment = Alignment.Center
        ) {
            // Expanding glow ring(s): radius grows with the spring,
            // alpha fades out as it settles — finite, ends invisible.
            Canvas(modifier = Modifier.size(140.dp)) {
                val p = reveal.value
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f
                val clamped = p.coerceIn(0f, 1f)
                drawCircle(brush = glowBrush, radius = maxR, center = center)
                if (clamped < 1f) {
                    drawCircle(
                        color = accent,
                        radius = maxR * (0.38f + 0.60f * clamped),
                        center = center,
                        alpha = (1f - clamped) * 0.55f,
                        style = Stroke(width = 3.dp.toPx())
                    )
                    val second = ((clamped - 0.25f) / 0.75f).coerceIn(0f, 1f)
                    if (second > 0f) {
                        drawCircle(
                            color = aura,
                            radius = maxR * (0.38f + 0.60f * second),
                            center = center,
                            alpha = (1f - second) * 0.35f,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }
            ThemeEmblem(
                theme = theme,
                isEnglishUi = isEnglishUi,
                size = 92.dp,
                modifier = Modifier.graphicsLayer {
                    // Spring overshoot (p > 1) is the bounce; alpha
                    // only ever fades in.
                    val p = reveal.value
                    val s = 0.55f + 0.45f * p
                    scaleX = s
                    scaleY = s
                    alpha = p.coerceIn(0f, 1f)
                }
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = theme.displayName(isEnglishUi),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = nameColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                alpha = reveal.value.coerceIn(0f, 1f)
            }
        )
        Text(
            text = theme.displayTagline(isEnglishUi),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                alpha = reveal.value.coerceIn(0f, 1f)
            }
        )
        if (others.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                others.forEach { other ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ThemeEmblem(
                            theme = other,
                            isEnglishUi = isEnglishUi,
                            size = 40.dp,
                            modifier = Modifier.graphicsLayer {
                                alpha = reveal.value.coerceIn(0f, 1f)
                            }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = other.displayName(isEnglishUi),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.graphicsLayer {
                                alpha = reveal.value.coerceIn(0f, 1f)
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Hidden-achievement mystery reveal: the row starts as «؟؟؟»
 * (the masked name the achievements list already uses), holds a
 * short beat, then flips over to the real name while the
 * description fades in. [xpText] is shown from the start — the
 * reward was never the secret. Reduced motion shows the final
 * state immediately, with no delay and no flip.
 */
@Composable
fun MysteryAchievementReveal(
    name: String,
    desc: String,
    xpText: String,
    nameColor: Color,
    descColor: Color,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    var revealed by remember(name) { mutableStateOf(reducedMotion) }
    LaunchedEffect(name, reducedMotion) {
        if (reducedMotion) {
            revealed = true
        } else if (!revealed) {
            delay(900)
            revealed = true
        }
    }
    // Deferred read: the flip value is read only inside the
    // graphicsLayer lambdas (draw phase). Composition sees just
    // the masked/revealed boolean, which flips once at the
    // halfway point — the row no longer recomposes per frame.
    val flipState = animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "mysteryFlip"
    )
    val masked by remember(flipState) {
        derivedStateOf { flipState.value < 0.5f }
    }
    val density = LocalDensity.current.density
    Column(modifier = modifier) {
        Text(
            text = "✦ " +
                (if (masked) {
stringResource(R.string.achievement_hidden_name)
                } else {
                    name
                }) +
                " · " + xpText,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = nameColor,
            modifier = Modifier.graphicsLayer {
                // Flip around the vertical axis: first half turns
                // the «؟؟؟» away, second half brings the name in.
                val flip = flipState.value
                rotationY = if (flip < 0.5f) flip * 180f else (flip - 1f) * 180f
                cameraDistance = 12f * density
                alpha = 0.35f + 0.65f * abs(flip - 0.5f) * 2f
            }
        )
        Text(
            text = desc,
            style = MaterialTheme.typography.bodySmall,
            color = descColor,
            modifier = Modifier.graphicsLayer {
                alpha = ((flipState.value - 0.5f) * 2f).coerceIn(0f, 1f)
            }
        )
    }
}
