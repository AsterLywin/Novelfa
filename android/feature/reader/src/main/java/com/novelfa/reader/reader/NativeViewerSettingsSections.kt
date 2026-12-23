package com.novelfa.reader.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Sections of the native viewer's settings sheet (Phase 2
 * refactor, part A), in the order the sheet shows them:
 * touch & navigation, zoom, display, layout, image,
 * behavior, per-series profile and actions. Each section is
 * the exact block [NativeViewerSettingsSheet] used to inline
 * in its scrolling column — the sections emit their rows as
 * direct children of that column, exactly as before — and
 * receives plain values plus callbacks; the viewer keeps
 * owning all state.
 */
@Composable
internal fun NativeSettingsTouchNavSection(
    scope: CoroutineScope,
    prefs: PrefsStore,
    tapZoneLayout: String,
    isPaged: Boolean,
    effectiveRtl: Boolean,
    invertTapZones: Boolean,
    longTapAction: String,
    navigatePan: Boolean
) {
    // Touch & navigation applies to PDF too: the tap
    // behavior below was never gated off for PDF, so
    // hiding its controls (2026-12-16 simplification)
    // left PDF taps navigating with no way to change
    // or disable them. Restored 2026-12-17.
    NativeSettingsSectionHeader(
        AppIconKind.Reading,
        R.string.comic_section_touch_nav,
        divider = false
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NativeSettingsSettingTitle(
            R.string.comic_tap_zones,
            R.string.comic_tap_zones_desc
        )
        NativeSettingsTapZoneDiagram(tapZoneLayout, isPaged, effectiveRtl, invertTapZones)
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(R.string.comic_tap_zone_default),
                    tapZoneLayout == "default"
                ) {
                    scope.launch {
                        prefs.setComicTapZoneLayout("default")
                    }
                },
                Triple(
                    stringResource(R.string.comic_tap_zone_lshape),
                    tapZoneLayout == "lshape"
                ) {
                    scope.launch {
                        prefs.setComicTapZoneLayout("lshape")
                    }
                },
                Triple(
                    stringResource(R.string.comic_tap_zone_edge),
                    tapZoneLayout == "edge"
                ) {
                    scope.launch {
                        prefs.setComicTapZoneLayout("edge")
                    }
                },
                Triple(
                    stringResource(
                        R.string.comic_tap_zone_rightleft
                    ),
                    tapZoneLayout == "rightleft"
                ) {
                    scope.launch {
                        prefs.setComicTapZoneLayout("rightleft")
                    }
                },
                Triple(
                    stringResource(R.string.comic_tap_zone_none),
                    tapZoneLayout == "none"
                ) {
                    scope.launch {
                        prefs.setComicTapZoneLayout("none")
                    }
                }
            )
        )
    }
    NativeSettingsMihonSwitch(
        R.string.comic_invert_tap_zones,
        R.string.comic_invert_tap_zones_desc,
        invertTapZones
    ) { checked ->
        scope.launch { prefs.setComicInvertTapZones(checked) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NativeSettingsSettingTitle(
            R.string.comic_long_tap,
            R.string.comic_long_tap_desc
        )
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(R.string.comic_long_tap_none),
                    longTapAction == "none"
                ) {
                    scope.launch {
                        prefs.setComicLongTapAction("none")
                    }
                },
                Triple(
                    stringResource(
                        R.string.comic_long_tap_bookmark
                    ),
                    longTapAction == "bookmark"
                ) {
                    scope.launch {
                        prefs.setComicLongTapAction("bookmark")
                    }
                },
                Triple(
                    stringResource(
                        R.string.comic_long_tap_overview
                    ),
                    longTapAction == "overview"
                ) {
                    scope.launch {
                        prefs.setComicLongTapAction("overview")
                    }
                },
                Triple(
                    stringResource(
                        R.string.comic_long_tap_settings
                    ),
                    longTapAction == "settings"
                ) {
                    scope.launch {
                        prefs.setComicLongTapAction("settings")
                    }
                }
            )
        )
    }
    NativeSettingsMihonSwitch(
        R.string.comic_navigate_pan,
        R.string.comic_navigate_pan_desc,
        navigatePan
    ) { checked ->
        scope.launch { prefs.setComicNavigatePan(checked) }
    }
}

@Composable
internal fun NativeSettingsZoomSection(
    scope: CoroutineScope,
    prefs: PrefsStore,
    faUi: Boolean,
    doubleTapZoom: Boolean,
    doubleTapZoomSpeed: Int,
    zoomStartPosition: String
) {
    NativeSettingsSectionHeader(AppIconKind.Fullscreen, R.string.comic_section_zoom)
    NativeSettingsMihonSwitch(
        R.string.comic_double_tap_zoom,
        R.string.comic_double_tap_zoom_desc,
        doubleTapZoom
    ) { checked ->
        scope.launch { prefs.setComicDoubleTapZoom(checked) }
    }
    Column(
        modifier = Modifier.padding(start = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    R.string.comic_double_tap_speed
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (doubleTapZoom) {
                    LocalContentColor.current
                } else {
                    LocalContentColor.current.copy(alpha = 0.38f)
                }
            )
            NativeSettingsValueChip(
                ("$doubleTapZoomSpeed ms").localizedDigits(faUi)
            )
        }
        Text(
            text = stringResource(
                R.string.comic_double_tap_speed_desc
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = doubleTapZoomSpeed.toFloat(),
            onValueChange = { v ->
                scope.launch {
                    prefs.setComicDoubleTapZoomSpeed(v.toInt())
                }
            },
            valueRange = 50f..400f,
            steps = 13,
            enabled = doubleTapZoom,
            modifier = Modifier.fillMaxWidth()
        )
    }
    Column(
        modifier = Modifier.padding(start = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NativeSettingsSettingTitle(
            R.string.comic_zoom_start,
            R.string.comic_zoom_start_desc,
            enabled = doubleTapZoom
        )
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(
                        R.string.comic_zoom_start_topleft
                    ),
                    zoomStartPosition == "topleft"
                ) {
                    scope.launch {
                        prefs.setComicZoomStartPosition("topleft")
                    }
                },
                Triple(
                    stringResource(
                        R.string.comic_zoom_start_center
                    ),
                    zoomStartPosition == "center"
                ) {
                    scope.launch {
                        prefs.setComicZoomStartPosition("center")
                    }
                },
                Triple(
                    stringResource(
                        R.string.comic_zoom_start_topright
                    ),
                    zoomStartPosition == "topright"
                ) {
                    scope.launch {
                        prefs.setComicZoomStartPosition("topright")
                    }
                }
            ),
            enabled = doubleTapZoom
        )
    }
}

@Composable
internal fun NativeSettingsDisplaySection(
    scope: CoroutineScope,
    prefs: PrefsStore,
    isPaged: Boolean,
    pageTransitions: Boolean,
    showModeToast: Boolean,
    comicTopSafeArea: Boolean
) {
    NativeSettingsSectionHeader(AppIconKind.Sparkle, R.string.comic_section_display)
    NativeSettingsMihonSwitch(
        R.string.comic_page_transitions,
        R.string.comic_page_transitions_desc,
        pageTransitions,
        enabled = isPaged
    ) { checked ->
        scope.launch { prefs.setComicPageTransitions(checked) }
    }
    if (!isPaged) NativeSettingsDimHint(R.string.comic_hint_paged_only)
    NativeSettingsMihonSwitch(
        R.string.comic_top_safe_area,
        R.string.comic_top_safe_area_desc,
        comicTopSafeArea
    ) { checked ->
        scope.launch { prefs.setComicTopSafeArea(checked) }
    }
    NativeSettingsMihonSwitch(
        R.string.comic_show_mode_toast,
        R.string.comic_show_mode_toast_desc,
        showModeToast
    ) { checked ->
        scope.launch { prefs.setComicShowModeToast(checked) }
    }
}

@Composable
internal fun NativeSettingsLayoutSection(
    scope: CoroutineScope,
    prefs: PrefsStore,
    faUi: Boolean,
    isPaged: Boolean,
    isPdf: Boolean,
    fitMode: String,
    directionRtl: Boolean,
    dualPage: Boolean,
    dualSoloCover: Boolean,
    splitWidePages: Boolean,
    dualInvertOrder: Boolean,
    zoomIndex: Int,
    zoomFactors: List<Float>,
    pageGapDp: Int,
    maxContentWidthDp: Int,
    defaultZoomPct: Int,
    autoScrollPlaying: Boolean,
    autoScrollSpeed: Int,
    onSetMode: (ReadingMode) -> Unit,
    onZoomIndexChange: (Int) -> Unit,
    onAutoScrollPlayingChange: (Boolean) -> Unit
) {
    NativeSettingsSectionHeader(AppIconKind.Layout, R.string.comic_section_layout)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.reading_mode),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(R.string.mode_horizontal),
                    isPaged
                ) { onSetMode(ReadingMode.PAGED_HORIZONTAL) },
                Triple(
                    stringResource(
                        R.string.mode_vertical_continuous
                    ),
                    !isPaged
                ) { onSetMode(ReadingMode.CONTINUOUS_VERTICAL) }
            ),
            icons = listOf(
                AppIconKind.DualPage,
                AppIconKind.FitPage
            )
        )
    }
    if (!isPdf) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                AppIconKind.FitPage,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 16.dp
            )
            Text(
                text = stringResource(R.string.comic_fit_mode),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(R.string.comic_fit_width),
                    fitMode == "width"
                ) {
                    scope.launch { prefs.setComicFitMode("width") }
                },
                Triple(
                    stringResource(R.string.comic_fit_height),
                    fitMode == "height"
                ) {
                    scope.launch { prefs.setComicFitMode("height") }
                }
            ),
            enabled = isPaged
        )
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(R.string.comic_fit_original),
                    fitMode == "original"
                ) {
                    scope.launch {
                        prefs.setComicFitMode("original")
                    }
                },
                Triple(
                    stringResource(R.string.comic_fit_stretch),
                    fitMode == "stretch"
                ) {
                    scope.launch {
                        prefs.setComicFitMode("stretch")
                    }
                }
            ),
            enabled = isPaged
        )
        if (!isPaged) NativeSettingsDimHint(R.string.comic_hint_paged_only)
    }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.comic_direction),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(R.string.comic_direction_rtl),
                    directionRtl
                ) {
                    scope.launch { prefs.setComicDirectionRtl(true) }
                },
                Triple(
                    stringResource(R.string.comic_direction_ltr),
                    !directionRtl
                ) {
                    scope.launch { prefs.setComicDirectionRtl(false) }
                }
            ),
            enabled = isPaged
        )
    }
    // Dual page (ComicScreen's 2p view): two pages
    // side by side per screen in paged mode, with a
    // landscape page split across the pair. Paged
    // only, like fit/direction/zoom — in vertical
    // mode the strip is one page wide by definition,
    // so the switch is dimmed there rather than
    // pretending to do something.
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(
            AppIconKind.DualPage,
            tint = if (isPaged) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
                    .copy(alpha = 0.38f)
            },
            size = 20.dp
        )
        Column(modifier = Modifier.weight(1f)) {
        Text(
            text = stringResource(R.string.comic_dual_page),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isPaged) {
                LocalContentColor.current
            } else {
                LocalContentColor.current.copy(alpha = 0.38f)
            },
        )
        Text(
            text = stringResource(R.string.comic_dual_page_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        }
        Switch(
            checked = dualPage,
            enabled = isPaged && !isPdf,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicDualPage(checked) }
            }
        )
    }
    // Solo cover: pairing starts from page 2, the
    // cover sits alone (print convention). Only
    // meaningful with dual page on in paged mode,
    // dimmed otherwise like the dual switch itself.
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
        Text(
            text = stringResource(R.string.comic_dual_solo_cover),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isPaged && dualPage) {
                LocalContentColor.current
            } else {
                LocalContentColor.current.copy(alpha = 0.38f)
            },
        )
        Text(
            text = stringResource(R.string.comic_dual_solo_cover_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        }
        Switch(
            checked = dualSoloCover,
            enabled = isPaged && dualPage,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicDualSoloCover(checked) }
            }
        )
    }
    // Split wide pages (Mihon): single paged
    // mode shows a wide page as two halves in
    // reading order. Dual mode already splits
    // across its pair, so this dims there.
    NativeSettingsMihonSwitch(
        R.string.comic_split_wide,
        R.string.comic_split_wide_desc,
        splitWidePages,
        enabled = isPaged && !dualPage
    ) { checked ->
        scope.launch { prefs.setComicSplitWidePages(checked) }
    }
    if (!isPaged || dualPage) {
        NativeSettingsDimHint(R.string.comic_split_wide_hint)
    }
    // Invert dual page order (Mihon): the two
    // pages of a spread swap slots.
    NativeSettingsMihonSwitch(
        R.string.comic_dual_invert,
        R.string.comic_dual_invert_desc,
        dualInvertOrder,
        enabled = isPaged && dualPage
    ) { checked ->
        scope.launch { prefs.setComicDualInvertOrder(checked) }
    }
    if (!isPaged || !dualPage) {
        NativeSettingsDimHint(R.string.comic_dual_invert_hint)
    }
    // Zoom steps: paged-original only. In vertical
    // mode pages fill the strip width and pinch
    // zooms, so the stepper is dimmed there rather
    // than pretending to do something.
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.comic_zoom),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isPaged) {
                LocalContentColor.current
            } else {
                LocalContentColor.current.copy(alpha = 0.38f)
            },
            modifier = Modifier.weight(1f)
        )
        IconButton(
            enabled = isPaged && zoomIndex > 0,
            onClick = { onZoomIndexChange(zoomIndex - 1) }
        ) {
            AppIcon(
                AppIconKind.Minus,
                tint = LocalContentColor.current,
                size = 18.dp
            )
        }
        Text(
            text = when (zoomFactors[zoomIndex]) {
                1.5f -> "1.5×"
                2f -> "2×"
                else -> "1×"
            },
            style = MaterialTheme.typography.bodyMedium
        )
        IconButton(
            enabled = isPaged && zoomIndex < zoomFactors.lastIndex,
            onClick = { onZoomIndexChange(zoomIndex + 1) }
        ) {
            AppIcon(
                AppIconKind.Plus,
                tint = LocalContentColor.current,
                size = 18.dp
            )
        }
        IconButton(
            enabled = isPaged && zoomIndex != 0,
            onClick = { onZoomIndexChange(0) }
        ) {
            AppIcon(
                AppIconKind.Fullscreen,
                tint = LocalContentColor.current,
                size = 18.dp
            )
        }
    }
    // Koma pageGap: strip spacing between pages,
    // dp 0..64. Strip only, dimmed in paged mode.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.comic_page_gap),
            style = MaterialTheme.typography.bodyMedium,
            color = if (!isPaged) {
                LocalContentColor.current
            } else {
                LocalContentColor.current.copy(alpha = 0.38f)
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Slider(
                value = pageGapDp.toFloat(),
                onValueChange = { v ->
                    scope.launch { prefs.setComicPageGap(v.toInt()) }
                },
                valueRange = 0f..64f,
                steps = 15,
                enabled = !isPaged,
                modifier = Modifier.weight(1f)
            )
            NativeSettingsValueChip(("$pageGapDp").localizedDigits(faUi))
        }
    }
    // Koma maxContentWidth: strip page width cap.
    // Slider 0..1200; below 480 snaps to off (full).
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.comic_max_content_width),
            style = MaterialTheme.typography.bodyMedium,
            color = if (!isPaged) {
                LocalContentColor.current
            } else {
                LocalContentColor.current.copy(alpha = 0.38f)
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Slider(
                value = maxContentWidthDp.toFloat(),
                onValueChange = { v ->
                    scope.launch {
                        prefs.setComicMaxContentWidth(
                            if (v < 480f) 0 else v.toInt()
                        )
                    }
                },
                valueRange = 0f..1200f,
                steps = 19,
                enabled = !isPaged,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (maxContentWidthDp == 0) {
                    stringResource(R.string.comic_max_width_off)
                } else {
                    "$maxContentWidthDp"
                },
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    // Koma default zoom percent, applied on open
    // (nearest viewer step; see defaultZoomPct).
    if (!isPdf) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.comic_default_zoom),
            style = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Slider(
                value = defaultZoomPct.toFloat(),
                onValueChange = { v ->
                    scope.launch {
                        prefs.setComicDefaultZoomPct(v.toInt())
                    }
                },
                valueRange = 25f..300f,
                steps = 10,
                modifier = Modifier.weight(1f)
            )
            NativeSettingsValueChip(("$defaultZoomPct%").localizedDigits(faUi))
        }
    }
    }

    // Koma auto-scroll: toggle + speed (px/s,
    // 20..600, default 140). Strip only, dimmed in
    // paged mode. Turning it on here starts when
    // the sheet closes (the effect pauses while
    // the sheet is open); the bottom-bar play/
    // pause button is the same state.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.comic_auto_scroll),
                style = MaterialTheme.typography.bodyMedium,
                color = if (!isPaged) {
                    LocalContentColor.current
                } else {
                    LocalContentColor.current.copy(alpha = 0.38f)
                }
            )
            Switch(
                checked = autoScrollPlaying,
                enabled = !isPaged,
                onCheckedChange = { checked ->
                    onAutoScrollPlayingChange(checked)
                }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    R.string.comic_auto_scroll_speed
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (!isPaged) {
                    LocalContentColor.current
                } else {
                    LocalContentColor.current.copy(alpha = 0.38f)
                }
            )
            Slider(
                value = autoScrollSpeed.toFloat(),
                onValueChange = { v ->
                    scope.launch {
                        prefs.setComicAutoScrollSpeed(v.toInt())
                    }
                },
                valueRange = 20f..600f,
                steps = 57,
                enabled = !isPaged && autoScrollPlaying,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = autoScrollSpeed.toString()
                    .localizedDigits(faUi),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    if (isPaged) NativeSettingsDimHint(R.string.comic_hint_strip_only)
}

@Composable
internal fun NativeSettingsImageSection(
    scope: CoroutineScope,
    prefs: PrefsStore,
    faUi: Boolean,
    isPdf: Boolean,
    savedBgKey: String,
    cutMargin: Boolean,
    cropPadH: Int,
    cropPadV: Int,
    paddingEnabled: Boolean,
    pageMarginPct: Int,
    brightness: Int,
    sharpen: Boolean,
    sharpenLevel: Int,
    filterGray: Boolean,
    filterContrast: Boolean,
    filterInvert: Boolean,
    upscaleMode: String
) {
    // PDF: no comic image processing (sharpen/filters/crop/upscale).
    if (!isPdf) {
    NativeSettingsSectionHeader(AppIconKind.Sparkle, R.string.comic_section_image)
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.comic_background),
            style = MaterialTheme.typography.bodyMedium
        )
        val bgOptions = listOf(
            Triple("dark", Color(0xFF1E1E1E), R.string.comic_bg_dark),
            Triple("black", Color.Black, R.string.comic_bg_black),
            Triple("white", Color.White, R.string.comic_bg_white)
        )
        bgOptions.forEach { (key, color, labelRes) ->
            val selected = savedBgKey == key
            val bgLabel = stringResource(labelRes)
            Box(
                modifier = Modifier.size(36.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = bgLabel }
                    .background(color)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            LocalContentColor.current.copy(alpha = 0.4f)
                        },
                        shape = CircleShape
                    )
                    .clickable {
                        scope.launch {
                            prefs.setComicBackground(key)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    AppIcon(
                        AppIconKind.Check,
                        tint = if (key == "white") {
                            Color.Black
                        } else {
                            Color.White
                        },
                        size = 16.dp
                    )
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                AppIconKind.Crop,
                tint = LocalContentColor.current,
                size = 16.dp
            )
            Text(
                text = stringResource(R.string.comic_cut_margin),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Switch(
            checked = cutMargin,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicCutMargin(checked) }
            }
        )
    }
    // Kept margins after auto-cropping (ComicScreen's
    // set_img_crop_auto_pad_h/v, 0..100): each side
    // grows by this percent of the larger margin on
    // that axis. 0 = crop exactly to the detected
    // content box, the ComicScreen default.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(
                    AppIconKind.MarginH,
                    tint = LocalContentColor.current,
                    size = 16.dp
                )
                Text(
                    text = stringResource(R.string.comic_crop_pad_h),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            NativeSettingsValueChip(("$cropPadH%").localizedDigits(faUi))
        }
        Slider(
            value = cropPadH.toFloat(),
            onValueChange = { v ->
                scope.launch { prefs.setComicCropPadH(v.toInt()) }
            },
            valueRange = 0f..100f,
            steps = 19
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(
                    AppIconKind.MarginV,
                    tint = LocalContentColor.current,
                    size = 16.dp
                )
                Text(
                    text = stringResource(R.string.comic_crop_pad_v),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            NativeSettingsValueChip(("$cropPadV%").localizedDigits(faUi))
        }
        Slider(
            value = cropPadV.toFloat(),
            onValueChange = { v ->
                scope.launch { prefs.setComicCropPadV(v.toInt()) }
            },
            valueRange = 0f..100f,
            steps = 19
        )
    }
    // Padding (ComicScreen's img_btn8 dialog): a
    // switch plus a ratio SeekBar, 0..40, displayed
    // as "- X%" because the image SHRINKS by that
    // much and the freed space becomes the margin.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                AppIconKind.Padding,
                tint = LocalContentColor.current,
                size = 16.dp
            )
            Text(
                text = stringResource(R.string.comic_page_margin),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Switch(
            checked = paddingEnabled,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicPaddingEnabled(checked) }
            }
        )
    }
    // The switch row above labels this slider, so
    // it carries no repeated label of its own — just
    // the slider and its value, indented as a sub-row
    // (the old header repeated "فاصله از حاشیه" and
    // made the sheet read as two identical settings).
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(start = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Slider(
            value = pageMarginPct.toFloat(),
            onValueChange = { v ->
                scope.launch { prefs.setComicPageMargin(v.toInt()) }
            },
            valueRange = 0f..40f,
            steps = 7,
            enabled = paddingEnabled,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (pageMarginPct == 0) {
                "0%"
            } else {
                "− $pageMarginPct%"
            },
            style = MaterialTheme.typography.bodyMedium
        )
    }
    // Brightness (Mihon): a colour wash over the
    // pages, -50 (dark) .. 50 (bright), 0 = off.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(
                    AppIconKind.Sun,
                    tint = LocalContentColor.current,
                    size = 16.dp
                )
                Text(
                    text = stringResource(R.string.comic_brightness),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NativeSettingsValueChip(
                    (if (brightness > 0) "+$brightness"
                    else "$brightness").localizedDigits(faUi)
                )
                if (brightness != 0) {
                    TextButton(onClick = {
                        scope.launch { prefs.setComicBrightness(0) }
                    }) {
                        Text(
                            text = stringResource(
                                R.string.comic_brightness_reset
                            ),
                            style = MaterialTheme.typography
                                .labelMedium
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.comic_brightness_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = brightness.toFloat(),
            onValueChange = { v ->
                scope.launch { prefs.setComicBrightness(v.toInt()) }
            },
            valueRange = -50f..50f,
            steps = 19
        )
    }
    // Sharpen (ComicScreen's filter dialog: sharp
    // checkbox + level SeekBar). Off by default, like
    // there; the level slider is dimmed while off.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.comic_sharpen),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.comic_sharpen_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = sharpen,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicSharpen(checked) }
            }
        )
    }
    // Same de-duplication as the margin slider: the
    // switch row above is the label, so this is just
    // the slider and its level, indented as a sub-row
    // (the old header repeated "تیز کردن تصویر" and
    // the sheet showed two identical rows).
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(start = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Slider(
            value = sharpenLevel.toFloat(),
            onValueChange = { v ->
                scope.launch { prefs.setComicSharpenLevel(v.toInt()) }
            },
            valueRange = 0f..10f,
            steps = 9,
            enabled = sharpen,
            modifier = Modifier.weight(1f)
        )
        NativeSettingsValueChip(("$sharpenLevel").localizedDigits(faUi))
    }
    // Colour filters (ComicScreen's filter dialog:
    // gray / contrast / invert). All default off,
    // bitmap pages only — animated pages play as-is.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.comic_filter_gray),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.comic_filter_gray_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = filterGray,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicFilterGray(checked) }
            }
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.comic_filter_contrast),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.comic_filter_contrast_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = filterContrast,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicFilterContrast(checked) }
            }
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.comic_filter_invert),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.comic_filter_invert_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = filterInvert,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicFilterInvert(checked) }
            }
        )
    }
    // Upscale interpolation (ComicScreen's
    // set_img_filter_upscale_mode): Linear is the
    // cheap 2-tap, Cubic the previous default,
    // Lanczos the sharpest (and slowest). Upscale
    // only — downscale stays area-average.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.comic_upscale_mode),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SheetChoiceRow(
            label = stringResource(R.string.comic_upscale_linear),
            description = stringResource(R.string.comic_upscale_linear_desc),
            selected = upscaleMode == "linear",
            onClick = {
                scope.launch { prefs.setComicUpscaleMode("linear") }
            }
        )
        SheetChoiceRow(
            label = stringResource(R.string.comic_upscale_cubic),
            description = stringResource(R.string.comic_upscale_cubic_desc),
            selected = upscaleMode == "cubic",
            onClick = {
                scope.launch { prefs.setComicUpscaleMode("cubic") }
            }
        )
        SheetChoiceRow(
            label = stringResource(R.string.comic_upscale_lanczos),
            description = stringResource(R.string.comic_upscale_lanczos_desc),
            selected = upscaleMode == "lanczos",
            onClick = {
                scope.launch { prefs.setComicUpscaleMode("lanczos") }
            }
        )
    }
    }
}

@Composable
internal fun NativeSettingsBehaviorSection(
    scope: CoroutineScope,
    prefs: PrefsStore,
    volumeKeysOn: Boolean,
    keepScreenOn: Boolean,
    showPageNumbers: Boolean,
    immersiveMode: Boolean,
    showStatusOverlay: Boolean,
    orientationLock: String
) {
    NativeSettingsSectionHeader(AppIconKind.Sliders, R.string.comic_section_behavior)
    // Volume-key turning (default off: volume keys
    // normally adjust volume, and hijacking them is
    // a choice, not a default).
    Text(
        text = stringResource(R.string.comic_section_behavior),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.comic_volume_keys),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.comic_volume_keys_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = volumeKeysOn,
            onCheckedChange = { checked ->
                scope.launch { prefs.setComicVolumeKeys(checked) }
            }
        )
    }
    // Koma reader settings: keep screen on, page
    // numbers, immersive start, status overlay,
    // orientation lock.
    @Composable
    fun komaSwitch(
        labelRes: Int,
        descRes: Int,
        checked: Boolean,
        enabled: Boolean = true,
        onChange: (Boolean) -> Unit
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) {
                        LocalContentColor.current
                    } else {
                        LocalContentColor.current.copy(alpha = 0.38f)
                    }
                )
                Text(
                    text = stringResource(descRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onChange
            )
        }
    }
    komaSwitch(R.string.comic_keep_screen_on, R.string.comic_keep_screen_on_desc, keepScreenOn) { checked ->
        scope.launch { prefs.setComicKeepScreenOn(checked) }
    }
    komaSwitch(R.string.comic_show_page_numbers, R.string.comic_show_page_numbers_desc, showPageNumbers) { checked ->
        scope.launch { prefs.setComicShowPageNumbers(checked) }
    }
    komaSwitch(R.string.comic_immersive_mode, R.string.comic_immersive_mode_desc, immersiveMode) { checked ->
        scope.launch { prefs.setComicImmersiveMode(checked) }
    }
    komaSwitch(
        R.string.comic_status_overlay,
        R.string.comic_status_overlay_desc,
        showStatusOverlay,
        enabled = immersiveMode
    ) { checked ->
        scope.launch { prefs.setComicShowStatusOverlay(checked) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.comic_orientation_lock),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        NativeSettingsSegmented(
            listOf(
                Triple(
                    stringResource(R.string.comic_orientation_auto),
                    orientationLock == "auto"
                ) {
                    scope.launch { prefs.setComicOrientationLock("auto") }
                },
                Triple(
                    stringResource(R.string.comic_orientation_portrait),
                    orientationLock == "portrait"
                ) {
                    scope.launch { prefs.setComicOrientationLock("portrait") }
                },
                Triple(
                    stringResource(R.string.comic_orientation_landscape),
                    orientationLock == "landscape"
                ) {
                    scope.launch { prefs.setComicOrientationLock("landscape") }
                }
            )
        )
    }
}

@Composable
internal fun NativeSettingsProfileSection(
    scope: CoroutineScope,
    prefs: PrefsStore,
    isPdf: Boolean,
    perSeriesProfiles: Boolean,
    seriesProfileActive: Boolean,
    seriesKey: String,
    bookCollectionName: String?,
    bookTitle: String
) {
    // PDF: no per-series comic profiles (2026-12-16 split).
    if (!isPdf) {
    NativeSettingsSectionHeader(AppIconKind.Bookmark, R.string.comic_section_profile)
    // Koma per-series profiles: toggle, active-series
    // badge, and reset (deletes this series' profile;
    // current settings stay, baseline keeps it from
    // being recreated until the next change).
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(
                    R.string.comic_per_series_profiles
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(
                    R.string.comic_per_series_profiles_desc
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = perSeriesProfiles,
            onCheckedChange = { checked ->
                scope.launch {
                    prefs.setComicPerSeriesProfiles(checked)
                }
            }
        )
    }
    if (seriesProfileActive) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(
                    R.string.comic_series_profile_active,
                    bookCollectionName?.takeIf {
                        it.isNotBlank()
                    } ?: bookTitle
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                scope.launch {
                    prefs.deleteComicSeriesProfile(seriesKey)
                }
            }) {
                Text(
                    stringResource(
                        R.string.comic_series_profile_reset
                    )
                )
            }
        }
    }
    }
}

@Composable
internal fun NativeSettingsActionsSection(
    onOpenCropSave: () -> Unit,
    onOpenCropEditor: () -> Unit,
    onOpenOverview: () -> Unit,
    onOpenBookmarks: () -> Unit
) {
    NativeSettingsSectionHeader(AppIconKind.Grid, R.string.comic_section_actions)
    // Actions: one-tap jobs, not settings. Capture
    // and the dialogs close the sheet.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SheetChoiceRow(
            icon = AppIconKind.Capture,
            label = stringResource(R.string.comic_capture),
            selected = false,
            onClick = {
                onOpenCropSave()
            }
        )
        SheetChoiceRow(
            icon = AppIconKind.Crop,
            label = stringResource(R.string.comic_manual_crop),
            selected = false,
            onClick = {
                onOpenCropEditor()
            }
        )
        SheetChoiceRow(
            icon = AppIconKind.Grid,
            label = stringResource(R.string.comic_overview),
            selected = false,
            onClick = {
                onOpenOverview()
            }
        )
        SheetChoiceRow(
            icon = AppIconKind.Bookmark,
            label = stringResource(R.string.comic_bookmarks),
            selected = false,
            onClick = {
                onOpenBookmarks()
            }
        )
    }
}
