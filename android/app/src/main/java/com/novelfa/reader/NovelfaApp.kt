package com.novelfa.reader
import com.novelfa.reader.theme.emblemPath
import com.novelfa.reader.theme.isEmblemCached

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import android.net.Uri
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.theme.Accent
import com.novelfa.reader.theme.rememberAppTypography
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.theme.buildPlainPalette
import com.novelfa.reader.theme.hexToColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import com.novelfa.reader.theme.AppPaletteExtras
import com.novelfa.reader.theme.LocalAppPaletteExtras
import com.novelfa.reader.theme.parseHex

/**
 * Root: the Material3 color scheme is fully driven by the user's settings.
 *
 * - Settings → dark/light picks the base scheme (this used to be a bare
 *   MaterialTheme — always light — so the switch did nothing; fixed earlier).
 * - Settings → accent ("رنگ برنامه") recolors the scheme's primary roles.
 *   The picker saved the pref but nothing read it, so picking a color had
 *   no visible effect until now.
 * - Settings → special themes ("تم‌های خاص") applies the selected character
 *   theme's dark/light palette to the whole app UI (picking "بدون تم شخصیت"
 *   goes back to plain app colors). Also saved-but-never-read until now.
 */
@Composable
fun NovelfaApp(
    appearance: PrefsStore.Appearance? = null,
    openBookUri: Uri? = null,
    onBookUriConsumed: () -> Unit = {},
    openBookId: String? = null,
    onBookIdConsumed: () -> Unit = {},
    openStats: Boolean = false,
    onStatsConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { PrefsStore(context.applicationContext) } // applicationContext: the DataStore delegate is process-wide; an Activity context would leak on recreation
    // The initials come from the pre-first-frame snapshot MainActivity
    // read synchronously (see PrefsStore.appearanceSnapshot): with the
    // old hardcoded defaults every cold start flashed the default
    // dark/purple/Persian theme for a few frames before snapping to the
    // user's real appearance.
    val themeKey by prefs.theme.collectAsState(initial = appearance?.theme ?: "dark")
    val accentHex by prefs.accent.collectAsState(initial = appearance?.accent ?: Accent.DEFAULT)
    val charThemeId by prefs.charTheme.collectAsState(initial = appearance?.charTheme ?: "")
    // App layout direction follows the IN-APP language choice (not the
    // system locale): Persian -> RTL, English -> LTR.
    val appLang by prefs.lang.collectAsState(initial = appearance?.lang ?: "fa")
    val layoutDirection =
        if (appLang.startsWith("en")) LayoutDirection.Ltr else LayoutDirection.Rtl
    val isLight = themeKey == "light"
    val colorScheme = remember(isLight, accentHex, charThemeId) {
        buildAppColorScheme(isLight, accentHex, charThemeId)
    }
    // Character-theme aura/gradient extras (Windows ThemeManager parity).
    // Colors resolve synchronously (first frame must already wear
    // the theme); the emblem path does NOT: parsing tens of KB of
    // path data on the main thread sat inside the first composition
    // of every cold start with a character theme. It parses on
    // Default and the watermark (6-7% alpha decoration) joins a
    // frame or two later; an already-cached emblem (theme switch
    // back, recomposition) is a map lookup and stays synchronous.
    val baseExtras = remember(charThemeId, isLight) {
        val theme = charThemeId.takeIf { it.isNotBlank() }?.let { CharacterThemes.find(it) }
        if (theme != null) {
            val p = theme.palette(isLight)
            AppPaletteExtras(
                aura1 = parseHex(p.aura1),
                aura2 = parseHex(p.aura2),
                accentGrad1 = parseHex(p.grad1),
                accentGrad2 = parseHex(p.grad2),
                hasCharacterTheme = true,
                charThemeId = theme.id
            )
        } else {
            AppPaletteExtras()
        }
    }
    // Keyed state: a theme change starts from null (or the cached
    // path) in the same composition, so the previous theme's
    // emblem can never paint over the new theme's colors.
    var emblem by remember(charThemeId) {
        mutableStateOf<Path?>(
            charThemeId.takeIf { it.isNotBlank() && isEmblemCached(it) }
                ?.let { CharacterThemes.find(it)?.emblemPath }
        )
    }
    LaunchedEffect(charThemeId) {
        if (emblem == null && charThemeId.isNotBlank()) {
            emblem = withContext(Dispatchers.Default) {
                CharacterThemes.find(charThemeId)?.emblemPath
            }
        }
    }
    val paletteExtras = remember(baseExtras, emblem) {
        if (emblem == null) baseExtras else baseExtras.copy(emblemPath = emblem)
    }
    // One language source for the whole UI: string resources,
    // LocalConfiguration (fa/en name pairs) and layout
    // direction all follow the IN-APP choice. Before this,
    // resources resolved from the Activity configuration
    // (mutated via deprecated updateConfiguration, reset by
    // the system on config changes / Android 16) while
    // direction and some names followed prefs — Persian and
    // English mixed on the same screen.
    val localizedContext = remember(appLang) {
        val locale = java.util.Locale.forLanguageTag(
            if (appLang.startsWith("en")) "en" else "fa"
        )
        val config = android.content.res.Configuration(
            context.resources.configuration
        )
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        context.createConfigurationContext(config)
    }
    MaterialTheme(colorScheme = colorScheme, typography = rememberAppTypography()) {
        // The localized context is a wrapper, not the Activity:
        // rememberLauncherForActivityResult casts LocalContext
        // to an ActivityResultRegistryOwner and crashed the
        // library (CI 2026-12-23). Re-provide the real owner.
        val registryOwner = context as? ComponentActivity
        val appContent: @Composable () -> Unit = {
        CompositionLocalProvider(
            LocalContext provides localizedContext,
            LocalConfiguration provides localizedContext.resources.configuration,
            LocalLayoutDirection provides layoutDirection,
            LocalAppPaletteExtras provides paletteExtras,
            // Bare texts drawn straight on the app background (empty states,
            // hints) used to fall back to LocalContentColor's BLACK default
            // because the root is a plain Box, not a Surface — on a dark
            // palette they were unreadable (Aster's report). Pin the root
            // content color to the scheme; Surfaces/cards still override
            // it locally as before.
            LocalContentColor provides colorScheme.onBackground
        ) {
            // The app background MUST come from the color scheme: screens like
            // the library use a transparent Scaffold, so without this the
            // dark Activity window background shows through even in light mode.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // Aura background layer (behind all content), Windows parity:
                // two radial gradients at 0.22-0.30 alpha.
                if (paletteExtras.hasCharacterTheme) {
                    AuraBackground(
                        aura1 = paletteExtras.aura1,
                        aura2 = paletteExtras.aura2
                    )
                }
                NavGraph(
                    openBookUri = openBookUri,
                    onBookUriConsumed = onBookUriConsumed,
                    openBookId = openBookId,
                    onBookIdConsumed = onBookIdConsumed,
                    openStats = openStats,
                    onStatsConsumed = onStatsConsumed
                )
            }
        }
        }
        if (registryOwner != null) {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides registryOwner
            ) { appContent() }
        } else {
            appContent()
        }
    }
}

/** Straight RGB blend of two colors ([f] = share of [b]). */
private fun blend(a: Color, b: Color, f: Float): Color = Color(
    red = a.red + (b.red - a.red) * f,
    green = a.green + (b.green - a.green) * f,
    blue = a.blue + (b.blue - a.blue) * f,
    alpha = 1f
)

/**
 * The container/inverse roles Material 3 actually paints dialogs, menus,
 * sheets and snackbars with. buildAppColorScheme used to leave them at
 * the baseline scheme's values, so every stock dialog rendered in the
 * DEFAULT dark gray instead of the active palette (Aster's report).
 * Derived from the palette's own bg/card/text so they always follow it.
 */
private fun ColorScheme.withSurfaceRoles(
    bg: Color,
    card: Color,
    text: Color,
    accent: Color
): ColorScheme = copy(
    surfaceContainerLowest = blend(bg, card, 0.35f),
    surfaceContainerLow = blend(bg, card, 0.65f),
    surfaceContainer = card,
    surfaceContainerHigh = blend(card, text, 0.05f),
    surfaceContainerHighest = blend(card, text, 0.10f),
    surfaceBright = blend(card, text, 0.10f),
    surfaceDim = blend(card, bg, 0.45f),
    inverseSurface = text,
    inverseOnSurface = bg,
    inversePrimary = accent
)

/** Builds the app [ColorScheme] from the stored theme/accent/character-theme. */
private fun buildAppColorScheme(
    isLight: Boolean,
    accentHex: String,
    charThemeId: String
): ColorScheme {
    val base = if (isLight) lightColorScheme() else darkColorScheme()

    // A selected character theme wins: recolor the app with its dark/light
    // palette (background, cards, text, accent, ...).
    charThemeId.takeIf { it.isNotBlank() }?.let { id ->
        CharacterThemes.All.firstOrNull { it.id == id }?.let { theme ->
            val p = theme.palette(isLight)
            val accent = parseHex(p.accent, Accent.DEFAULT)
            val pBg = parseHex(p.bg, base.background)
            val pCard = parseHex(p.card, base.surface)
            val pText = parseHex(p.text, base.onSurface)
            return base.copy(
                primary = accent,
                onPrimary = accent.contrastOn(),
                primaryContainer = parseHex(p.accentDark, accent),
                onPrimaryContainer = accent.contrastOn(),
                secondary = parseHex(p.hero1, base.secondary),
                tertiary = parseHex(p.hero2, base.tertiary),
                background = pBg,
                onBackground = pText,
                surface = pCard,
                onSurface = pText,
                surfaceVariant = parseHex(p.soft, base.surfaceVariant),
                onSurfaceVariant = parseHex(p.muted, base.onSurfaceVariant),
                outline = parseHex(p.border, base.outline)
            ).withSurfaceRoles(pBg, pCard, pText, accent)
        }
    }

    // Otherwise the accent preset tints the whole UI via the HSL palette
    // (Windows ThemeManager parity): backgrounds, cards, text, borders, etc.
    // all derive from the accent hue.
    val palette = buildPlainPalette(isLight, accentHex)
    return base.copy(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        primaryContainer = palette.accentDark,
        onPrimaryContainer = palette.onAccent,
        secondary = palette.hero1,
        tertiary = palette.hero2,
        background = palette.bg,
        onBackground = palette.text,
        surface = palette.card,
        onSurface = palette.text,
        surfaceVariant = palette.soft,
        onSurfaceVariant = palette.muted,
        outline = palette.border
    ).withSurfaceRoles(palette.bg, palette.card, palette.text, palette.accent)
}

/** Parses "#RRGGBB" safely; falls back instead of returning magenta. */
private fun parseHex(hex: String, fallbackHex: String): Color =
    parseHex(hex, hexToColor(fallbackHex))

private fun parseHex(hex: String, fallback: Color): Color {
    val t = hex.trim().trimStart('#')
    val expanded = if (t.length == 3) t.map { "$it$it" }.joinToString("") else t
    val ok = expanded.length == 6 &&
        expanded.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    return if (ok) hexToColor(hex) else fallback
}

/** Black or white text — whichever reads better on this background color. */
private fun Color.contrastOn(): Color {
    val lum = 0.2126f * red + 0.7152f * green + 0.0722f * blue
    return if (lum > 0.55f) Color.Black else Color.White
}

/**
 * Two radial-gradient aura blobs behind the app content,
 * port of MainWindow.xaml:32-36 (ThemeAuraA/B borders).
 */
@androidx.compose.runtime.Composable
private fun AuraBackground(aura1: Color, aura2: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        // Top aura (0.85 radius, 0.22 alpha like Windows)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    aura1.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                center = androidx.compose.ui.geometry.Offset(w * 0.85f, h * 0.15f),
                radius = w * 0.85f
            ),
            size = size
        )
        // Bottom aura (0.30 alpha)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    aura2.copy(alpha = 0.30f),
                    Color.Transparent
                ),
                center = androidx.compose.ui.geometry.Offset(w * 0.15f, h * 0.85f),
                radius = w * 0.85f
            ),
            size = size
        )
    }
}
