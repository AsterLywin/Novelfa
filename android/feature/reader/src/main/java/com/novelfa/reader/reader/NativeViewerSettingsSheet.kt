package com.novelfa.reader.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import kotlinx.coroutines.CoroutineScope

/**
 * View-settings sheet of [NativeImageBookViewer] (Phase 2
 * refactor, part A): the [ModalBottomSheet] shell with its
 * sticky header and scrolling column, the small sheet
 * helpers every section shares, and one call per section
 * (the sections themselves live in
 * NativeViewerSettingsSections.kt). The viewer keeps owning
 * the open/closed guard, the sheet state and every state
 * write behind the callbacks; the UI below is the exact
 * block the viewer used to inline.
 */
// Sheet helpers: consistent section headers,
// segmented choices and slider value chips.
@Composable
internal fun NativeSettingsSectionHeader(
    icon: AppIconKind,
    labelRes: Int,
    divider: Boolean = true
) {
    if (divider) {
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth()
                .padding(top = 20.dp, bottom = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(
            icon,
            tint = MaterialTheme.colorScheme.primary,
            size = 18.dp
        )
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
@Composable
internal fun NativeSettingsSegmented(
    options: List<Triple<String, Boolean, () -> Unit>>,
    enabled: Boolean = true,
    icons: List<AppIconKind?> = emptyList()
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                MaterialTheme.colorScheme.surfaceVariant
                    .copy(alpha = 0.55f)
            )
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { index, (label, selected, onClick) ->
            Box(
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        }
                    )
                    .clickable(enabled = enabled) { onClick() }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                icons.getOrNull(index)?.let { kind ->
                    AppIcon(
                        kind,
                        tint = when {
                            !enabled -> LocalContentColor.current
                                .copy(alpha = 0.38f)
                            selected ->
                                MaterialTheme.colorScheme.onPrimary
                            else -> LocalContentColor.current
                        },
                        size = 16.dp
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        !enabled -> LocalContentColor.current
                            .copy(alpha = 0.38f)
                        selected ->
                            MaterialTheme.colorScheme.onPrimary
                        else -> LocalContentColor.current
                    },
                    maxLines = 1
                )
              }
            }
        }
    }
}
@Composable
internal fun NativeSettingsValueChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                MaterialTheme.colorScheme.surfaceVariant
                    .copy(alpha = 0.55f)
            )
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium
        )
    }
}
@Composable
internal fun NativeSettingsDimHint(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
// Mihon reader settings (2026-12-15), where
// the quick presets were: navigation first,
// then zoom. Every control here is wired to
// real viewer behaviour (see PrefsStore).
@Composable
internal fun NativeSettingsMihonSwitch(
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
// --- Mihon settings, UX pass 2026-12-15 ---
// Grouped by what the user is trying to do:
// touch & navigation / zoom / display. Every
// control carries a one-line plain description;
// the tap-zone picker shows a live mini-diagram
// sampled from comicTapAction itself, so what
// the user sees is exactly what a tap does
// (current mode, direction and invert applied).
@Composable
internal fun NativeSettingsSettingTitle(
    labelRes: Int,
    descRes: Int,
    enabled: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
}
@Composable
fun NativeSettingsTapZoneDiagram(
    tapZoneLayout: String,
    isPaged: Boolean,
    effectiveRtl: Boolean,
    invertTapZones: Boolean
) {
    val prevColor = MaterialTheme.colorScheme.secondary
        .copy(alpha = 0.45f)
    val nextColor = MaterialTheme.colorScheme.primary
        .copy(alpha = 0.55f)
    val menuColor = MaterialTheme.colorScheme.surfaceVariant
    // Preview matches the device orientation (2026-12-23):
    // it used to be a fixed wide landscape box even on a
    // portrait phone, so the zones looked nothing like the
    // real screen. Aspect follows the current configuration
    // (recomposes live on rotation), clamped to sane bounds.
    val config = LocalConfiguration.current
    val portrait = config.screenHeightDp >= config.screenWidthDp
    val aspect = (config.screenWidthDp.toFloat() /
        config.screenHeightDp.coerceAtLeast(1))
        .coerceIn(0.4f, 2.5f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
        Canvas(
            modifier = Modifier
                .then(
                    if (portrait) Modifier.width(150.dp)
                    else Modifier.fillMaxWidth()
                )
                .aspectRatio(aspect)
                .testTag("tapZoneDiagram")
                .clip(RoundedCornerShape(12.dp))
                .background(menuColor.copy(alpha = 0.5f))
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(12.dp)
                )
        ) {
            val rows = 36
            val cols = (36 * aspect).toInt().coerceIn(12, 64)
            val cw = size.width / cols
            val ch = size.height / rows
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val action = comicTapAction(
                        tapZoneLayout,
                        (c + 0.5f) / cols,
                        (r + 0.5f) / rows,
                        isPaged,
                        effectiveRtl,
                        invertTapZones
                    )
                    if (action != 0) {
                        drawRect(
                            color = if (action < 0) {
                                prevColor
                            } else {
                                nextColor
                            },
                            topLeft = Offset(c * cw, r * ch),
                            size = Size(cw + 1f, ch + 1f)
                        )
                    }
                }
            }
        }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                prevColor to R.string.comic_tap_legend_prev,
                nextColor to R.string.comic_tap_legend_next,
                menuColor to R.string.comic_tap_legend_menu
            ).forEach { (color, labelRes) ->
                Row(
                    horizontalArrangement =
                        Arrangement.spacedBy(5.dp),
                    verticalAlignment =
                        Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(color)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme
                                    .outlineVariant,
                                RoundedCornerShape(3.dp)
                            )
                    )
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography
                            .labelMedium,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeViewerSettingsSheet(
    sheetState: SheetState,
    onDismiss: () -> Unit,
    scope: CoroutineScope,
    prefs: PrefsStore,
    faUi: Boolean,
    isPaged: Boolean,
    isPdf: Boolean,
    tapZoneLayout: String,
    invertTapZones: Boolean,
    longTapAction: String,
    navigatePan: Boolean,
    effectiveRtl: Boolean,
    doubleTapZoom: Boolean,
    doubleTapZoomSpeed: Int,
    zoomStartPosition: String,
    pageTransitions: Boolean,
    showModeToast: Boolean,
    comicTopSafeArea: Boolean,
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
    upscaleMode: String,
    volumeKeysOn: Boolean,
    keepScreenOn: Boolean,
    showPageNumbers: Boolean,
    immersiveMode: Boolean,
    showStatusOverlay: Boolean,
    orientationLock: String,
    perSeriesProfiles: Boolean,
    seriesProfileActive: Boolean,
    seriesKey: String,
    bookCollectionName: String?,
    bookTitle: String,
    onSetMode: (ReadingMode) -> Unit,
    onZoomIndexChange: (Int) -> Unit,
    onAutoScrollPlayingChange: (Boolean) -> Unit,
    onOpenCropSave: () -> Unit,
    onOpenCropEditor: () -> Unit,
    onOpenOverview: () -> Unit,
    onOpenBookmarks: () -> Unit
) {
// View settings sheet (the gear in the top bar): everything
// that used to crowd the top bar as text buttons, plus the
// page background. It stays open while adjusting, so zoom,
// mode and background can be tried in one visit; the close
// button or a drag dismisses it. Nothing here touches the
// reading position: mode keeps pendingModeTarget, zoom
// re-lands on the same page, background only repaints the
// letterbox.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .heightIn(max = 720.dp)
        ) {
            // Sticky header: title + close stay put while
            // the settings scroll underneath.
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.comic_view_settings),
                    style = MaterialTheme.typography.titleMedium
                )
                IconButton(onClick = onDismiss) {
                    AppIcon(
                        AppIconKind.Close,
                        tint = LocalContentColor.current,
                        size = 18.dp
                    )
                }
            }
        // LazyColumn, not a scrolling Column: the sheet has
        // 8 heavy sections (sliders, diagrams, switches) and
        // composing/measuring ALL of them on every scroll
        // frame was the settings scroll lag. Only visible
        // sections compose now; keys keep their state.
        LazyColumn(
            modifier = Modifier.fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = 20.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "touchnav") {
            NativeSettingsTouchNavSection(
                scope = scope,
                prefs = prefs,
                tapZoneLayout = tapZoneLayout,
                isPaged = isPaged,
                effectiveRtl = effectiveRtl,
                invertTapZones = invertTapZones,
                longTapAction = longTapAction,
                navigatePan = navigatePan
            )
            }
            item(key = "zoom") {
            NativeSettingsZoomSection(
                scope = scope,
                prefs = prefs,
                faUi = faUi,
                doubleTapZoom = doubleTapZoom,
                doubleTapZoomSpeed = doubleTapZoomSpeed,
                zoomStartPosition = zoomStartPosition
            )
            }
            item(key = "display") {
            NativeSettingsDisplaySection(
                scope = scope,
                prefs = prefs,
                isPaged = isPaged,
                pageTransitions = pageTransitions,
                showModeToast = showModeToast,
                comicTopSafeArea = comicTopSafeArea
            )
            }
            item(key = "layout") {
            NativeSettingsLayoutSection(
                scope = scope,
                prefs = prefs,
                faUi = faUi,
                isPaged = isPaged,
                isPdf = isPdf,
                fitMode = fitMode,
                directionRtl = directionRtl,
                dualPage = dualPage,
                dualSoloCover = dualSoloCover,
                splitWidePages = splitWidePages,
                dualInvertOrder = dualInvertOrder,
                zoomIndex = zoomIndex,
                zoomFactors = zoomFactors,
                pageGapDp = pageGapDp,
                maxContentWidthDp = maxContentWidthDp,
                defaultZoomPct = defaultZoomPct,
                autoScrollPlaying = autoScrollPlaying,
                autoScrollSpeed = autoScrollSpeed,
                onSetMode = onSetMode,
                onZoomIndexChange = onZoomIndexChange,
                onAutoScrollPlayingChange = onAutoScrollPlayingChange
            )
            }
            item(key = "image") {
            NativeSettingsImageSection(
                scope = scope,
                prefs = prefs,
                faUi = faUi,
                isPdf = isPdf,
                savedBgKey = savedBgKey,
                cutMargin = cutMargin,
                cropPadH = cropPadH,
                cropPadV = cropPadV,
                paddingEnabled = paddingEnabled,
                pageMarginPct = pageMarginPct,
                brightness = brightness,
                sharpen = sharpen,
                sharpenLevel = sharpenLevel,
                filterGray = filterGray,
                filterContrast = filterContrast,
                filterInvert = filterInvert,
                upscaleMode = upscaleMode
            )
            }
            item(key = "behavior") {
            NativeSettingsBehaviorSection(
                scope = scope,
                prefs = prefs,
                volumeKeysOn = volumeKeysOn,
                keepScreenOn = keepScreenOn,
                showPageNumbers = showPageNumbers,
                immersiveMode = immersiveMode,
                showStatusOverlay = showStatusOverlay,
                orientationLock = orientationLock
            )
            }
            item(key = "profile") {
            NativeSettingsProfileSection(
                scope = scope,
                prefs = prefs,
                isPdf = isPdf,
                perSeriesProfiles = perSeriesProfiles,
                seriesProfileActive = seriesProfileActive,
                seriesKey = seriesKey,
                bookCollectionName = bookCollectionName,
                bookTitle = bookTitle
            )
            }
            item(key = "actions") {
            NativeSettingsActionsSection(
                onOpenCropSave = onOpenCropSave,
                onOpenCropEditor = onOpenCropEditor,
                onOpenOverview = onOpenOverview,
                onOpenBookmarks = onOpenBookmarks
            )
            }
        }
        }
    }
}
