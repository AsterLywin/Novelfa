package com.novelfa.reader.theme
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.CharacterTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.Log
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.novelfa.reader.R
import com.novelfa.reader.domain.localizedDigits

/**
 * Unlock condition for one character theme under the star gate:
 * its unique (title, star) step. The caller (settings) fills the
 * localized title name and the current XP.
 */
data class ThemeUnlockInfo(
    val xpNow: Int,
    val xpNeed: Int,
    val xpTitleName: String,
    val xpStars: Int
)

/**
 * Character-theme picker. Each row shows an initial-letter avatar in
 * palette colors (per the binding ruling: no WPF Geometry emblems on
 * mobile), the fa name, tagline, a lock mark when locked, and
 * night/day preview dots.
 *
 * Selection is persisted by the caller via PrefsStore CHAR_THEME
 * ("charTheme"); pass null id to go back to plain app colors.
 */
@Composable
fun CharacterSheet(
    activeId: String?,
    isUnlocked: (CharacterTheme) -> Boolean,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
    particlesEnabled: Boolean = false,
    onToggleParticles: (Boolean) -> Unit = {},
    /** Weak-phone mode: halve the particle count (WPF PerfHint.LowEnd). */
    lowEndParticles: Boolean = false,
    onToggleLowEndParticles: (Boolean) -> Unit = {},
    /**
     * Loads unlock conditions for a theme on demand. When provided,
     * tapping a locked row loads its conditions and opens the
     * unlock-conditions dialog instead of doing nothing. Loading on
     * tap (not when the sheet opens) avoids a race where a tap before
     * the preload finished would silently do nothing.
     */
    unlockInfoLoader: (suspend (CharacterTheme) -> ThemeUnlockInfo?)? = null,
    /**
     * Whether to show the Windows «باز شد · با یک راز ✦» line under a
     * theme's tagline. The caller decides the rule (secret-unlocked
     * and not unlocked by either rank gate); the sheet only renders
     * it. No success-green token exists on Android, so the line uses
     * the accent (primary), like the earned-mark names in the
     * celebration dialog.
     */
    showSecretMark: (CharacterTheme) -> Boolean = { false }
) {
    val isEnglishUi = LocalConfiguration.current.locales[0].language.startsWith("en")
    var pendingTheme by remember { mutableStateOf<CharacterTheme?>(null) }
    // Accordion: categories start collapsed; the active theme's
    // category opens so the current pick is visible.
    // Categories alphabetical by localized label (Aster,
    // 2026-12-18): fa collation in Persian UI, en in English.
    val categoryLabels = mapOf(
        "rezero" to stringResource(R.string.theme_category_rezero),
        "shadowslave" to stringResource(R.string.theme_category_shadowslave),
        "monogatari" to stringResource(R.string.theme_category_monogatari),
        "other" to stringResource(R.string.theme_category_other)
    )
    // Stable remember key: [isUnlocked] is a fresh lambda on every
    // recomposition of the caller, so keying remember on it (the old
    // code) rebuilt + re-sorted the categories every recomposition.
    // Snapshot the unlocked theme ids instead — a Set compares by
    // content, so the categories rebuild only when the unlocked set
    // (or language/labels) actually changes. The snapshot is also
    // what visibleByCategory consults, so one recomposition always
    // sees one consistent unlock state.
    val unlockedIds = CharacterThemes.All
        .filter { isUnlocked(it) }
        .map { it.id }
        .toSet()
    val categories = remember(unlockedIds, isEnglishUi, categoryLabels) {
        CharacterThemes.sortCategoriesAlphabetically(
            CharacterThemes.visibleByCategory { it.id in unlockedIds },
            english = isEnglishUi
        ) { category -> categoryLabels[category] ?: category }
    }
    var expanded by remember {
        mutableStateOf(
            categories.filter { (_, themes) -> themes.any { it.id == activeId } }
                .map { it.first }.toSet()
        )
    }
    // Pre-warm emblem paths off the main thread as soon as the
    // picker opens: first-expanding a category (Shadow Slave above
    // all: 177 KB of emblem data) used to parse its emblems on the
    // main thread mid expand-animation, so the first tap lagged /
    // seemed not to open and later taps were fine (cache warm).
    LaunchedEffect(categories) {
        withContext(Dispatchers.Default) {
            prewarmEmblems(categories.flatMap { it.second })
        }
    }
    var showParticlesNotice by remember { mutableStateOf(false) }
    var infoTheme by remember { mutableStateOf<Pair<CharacterTheme, ThemeUnlockInfo>?>(null) }
    LaunchedEffect(pendingTheme) {
        val theme = pendingTheme ?: return@LaunchedEffect
        val loader = unlockInfoLoader
        if (loader == null) {
            pendingTheme = null
            return@LaunchedEffect
        }
        try {
            loader(theme)?.let { infoTheme = theme to it }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // A second theme tap restarts this effect; swallowing
            // cancellation here cleared pendingTheme and muted
            // the new theme's info dialog.
            throw e
        } catch (e: Exception) {
            Log.w("NovelfaTheme", "Theme unlock info load failed", e)
        }
        pendingTheme = null
    }
    Dialog(onDismissRequest = onDismiss) {
        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                CharacterRow(
                    letter = "✦",
                    name = stringResource(R.string.no_character_theme),
                    tagline = stringResource(R.string.no_character_theme_tagline),
                    nightBg = "#1C1A29",
                    dayBg = "#FFFFFF",
                    accent = "#7C3AED",
                    locked = false,
                    active = activeId == null,
                    onClick = { onPick(null) }
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    // Themes grouped under category headers (ری:زیرو /
                    // سایر). Windows parity (CharacterThemeWindow
                    // .RebuildCards) is kept inside visibleByCategory:
                    // a secret-only theme that is not unlocked is skipped
                    // entirely — it is not shown as a locked row. Before
                    // this, reif sat in the list locked, while Windows
                    // hides it until the PEIDE code opens it.
                    categories.forEachIndexed { index, (category, themes) ->
                        item(key = "theme-category-$category") {
                            val isOpen = category in expanded
                            val headerFrom =
                                MaterialTheme.colorScheme.primaryContainer
                            val headerTo =
                                MaterialTheme.colorScheme.surfaceVariant
                            val headerBrush = remember(headerFrom, headerTo) {
                                Brush.horizontalGradient(
                                    listOf(headerFrom, headerTo)
                                )
                            }
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (index == 0) 4.dp else 16.dp, bottom = 8.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(headerBrush)
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant,
                                            RoundedCornerShape(16.dp)
                                        )
                                        .clickable {
                                            expanded = if (isOpen) {
                                                expanded - category
                                            } else {
                                                expanded + category
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AppIcon(
                                            if (category == "rezero") {
                                                AppIconKind.Sparkle
                                            } else {
                                                AppIconKind.Grid
                                            },
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            size = 17.dp
                                        )
                                    }
                                    Text(
                                        text = categoryLabels[category]
                                            ?: categoryLabels.getValue("other"),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                                            .padding(horizontal = 9.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = themes.size.localizedDigits(!isEnglishUi),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    // Deferred read: rotation applied in
                                    // the graphicsLayer (draw phase), so
                                    // the chevron animation does not
                                    // recompose the category header.
                                    val chevron = animateFloatAsState(
                                        targetValue = if (isOpen) 180f else 0f,
                                        label = "categoryChevron"
                                    )
                                    AppIcon(
                                        AppIconKind.ChevronDown,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        size = 18.dp,
                                        modifier = Modifier.graphicsLayer {
                                            rotationZ = chevron.value
                                        }
                                    )
                                }
                                AnimatedVisibility(
                                    visible = isOpen,
                                    enter = expandVertically(),
                                    exit = shrinkVertically()
                                ) {
                                    Column {
                                        themes.forEachIndexed { rowIndex, theme ->
                                            val locked = !isUnlocked(theme)
                                            val top = if (rowIndex == 0) 16.dp else 0.dp
                                            val bottom = if (rowIndex == themes.lastIndex) 16.dp else 0.dp
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(
                                                        RoundedCornerShape(
                                                            topStart = top, topEnd = top,
                                                            bottomStart = bottom, bottomEnd = bottom
                                                        )
                                                    )
                                                    .background(
                                                        MaterialTheme.colorScheme.surfaceContainerLow
                                                    )
                                                    .padding(horizontal = 10.dp)
                                            ) {
                                                CharacterRow(
                                                    letter = theme.displayName(isEnglishUi).firstOrNull()?.toString() ?: "?",
                                                    theme = theme,
                                                    name = theme.displayName(isEnglishUi),
                                                    tagline = theme.displayTagline(isEnglishUi),
                                                    nightBg = theme.dark.card,
                                                    dayBg = theme.light.hero1,
                                                    accent = theme.dark.accent,
                                                    locked = locked,
                                                    active = activeId == theme.id,
                                                    secretMark = showSecretMark(theme),
                                                    onClick = {
                                                        if (locked) {
                                                            pendingTheme = theme
                                                        } else {
                                                            onPick(theme.id)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                // WPF parity: particle layer toggle in the picker footer,
                // plus the weak-phone mode (half the particles) below it.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.animated_particles),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = particlesEnabled,
                        onCheckedChange = { checked ->
                            // Particles render only when a character
                            // theme supplies their type (ParticleLayer
                            // returns early on a blank type), so turning
                            // them on with plain colors shows nothing.
                            // The choice is still saved — it takes
                            // effect as soon as a theme is picked — but
                            // the user must be told why nothing appears.
                            if (checked && activeId == null) showParticlesNotice = true
                            onToggleParticles(checked)
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.fewer_particles),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = lowEndParticles,
                        enabled = particlesEnabled,
                        onCheckedChange = { checked -> onToggleLowEndParticles(checked) }
                    )
                }
            }
        }
    }
    if (showParticlesNotice) {
        AlertDialog(
            onDismissRequest = { showParticlesNotice = false },
            title = { Text(stringResource(R.string.particles_no_theme_title)) },
            text = { Text(stringResource(R.string.particles_no_theme_message)) },
            confirmButton = {
                TextButton(onClick = { showParticlesNotice = false }) {
                    Text(stringResource(R.string.ok))
                }
            }
        )
    }
    infoTheme?.let { (theme, info) ->
        ThemeUnlockDialog(
            theme = theme,
            info = info,
            isEnglishUi = isEnglishUi,
            onDismiss = { infoTheme = null }
        )
    }
}

@Composable
private fun ThemeUnlockDialog(
    theme: CharacterTheme,
    info: ThemeUnlockInfo,
    isEnglishUi: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(theme.displayName(isEnglishUi)) },
        text = {
            Column {
                Text(
                    text = theme.displayTagline(isEnglishUi),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(
                        R.string.theme_unlock_star,
                        info.xpNow, info.xpNeed, info.xpTitleName, info.xpStars
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = {
                        if (info.xpNeed > 0) {
                            (info.xpNow.toFloat() / info.xpNeed.toFloat()).coerceIn(0f, 1f)
                        } else 1f
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ok_2))
            }
        }
    )
}

@Composable
private fun CharacterRow(
    letter: String,
    theme: CharacterTheme? = null,
    name: String,
    tagline: String,
    nightBg: String,
    dayBg: String,
    accent: String,
    locked: Boolean,
    active: Boolean,
    secretMark: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val accentColor = remember(accent) { hexToColor(accent) }
        val nightColor = remember(nightBg) { hexToColor(nightBg) }
        val dayColor = remember(dayBg) { hexToColor(dayBg) }
        val emblemBrush = remember(theme?.id) {
            theme?.let {
                Brush.linearGradient(
                    colors = listOf(hexToColor(it.dark.accent), hexToColor(it.dark.grad1))
                )
            }
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(accentColor),
            contentAlignment = Alignment.Center
        ) {
            val emblem = remember(theme?.id) { theme?.emblemPath }
            if (emblem != null && emblemBrush != null) {
                Canvas(modifier = Modifier.size(28.dp)) {
                    // Scale the 100x100 emblem to fit
                    val scale = size.minDimension / 100f
                    withTransform({ scale(scale, scale, androidx.compose.ui.geometry.Offset.Zero) }) {
                        drawPath(
                            path = emblem,
                            brush = emblemBrush,
                            alpha = 0.9f
                        )
                    }
                }
            } else if (letter == "✦") {
                // The no-theme row's mark: the Windows sparkle, drawn.
                AppIcon(AppIconKind.Sparkle, tint = nightColor, size = 20.dp)
            } else {
                Text(text = letter, color = nightColor)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (locked) {
                    // Windows locked-card badge: IcoLock in a dark circle.
                    Box(
                        modifier = Modifier
                            .size(19.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF262335)),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcon(AppIconKind.Lock, tint = Color.White, size = 11.dp)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = name,
                    // Trim the font's built-in padding/leading so the
                    // lock badge and check center on the visible glyphs
                    // (Persian fonts carry very tall ascent metrics,
                    // which pushed the row's icons a line too high).
                    style = MaterialTheme.typography.titleMedium.copy(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = LineHeightStyle(
                            alignment = LineHeightStyle.Alignment.Center,
                            trim = LineHeightStyle.Trim.Both
                        )
                    )
                )
                if (active) {
                    Spacer(modifier = Modifier.width(6.dp))
                    AppIcon(
                        AppIconKind.Check,
                        tint = MaterialTheme.colorScheme.primary,
                        size = 15.dp
                    )
                }
            }
            Text(
                text = tagline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (locked && theme != null) {
                // Star gate: a locked row names its exact step —
                // title + stars — so the goal is always visible.
                Text(
                    text = stringResource(
                        R.string.theme_locked_step,
                        com.novelfa.reader.domain.XpRank.Titles[theme.stepTitle]
                            .displayName(
                                androidx.compose.ui.platform.LocalConfiguration.current
                                    .locales[0].language.startsWith("en")
                            ),
                        theme.stepStar
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (secretMark) {
                Text(
                    text = stringResource(R.string.theme_unlocked_secret),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(nightColor)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(dayColor)
        )
    }
}
