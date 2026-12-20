package com.novelfa.reader.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.TextBookmark
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import kotlin.math.roundToInt

// Top/bottom chrome bars of the text reader, extracted from
// ReaderScreen's Scaffold topBar/bottomBar slots. Pure UI: the caller
// owns every piece of state (fullscreen, overflow, brightness draft,
// seek fraction, ...) and every side effect behind the callbacks, so
// the bar bodies below are the exact UI ReaderScreen used to inline.
// `rev` is read (and discarded) exactly as before: it is the reader's
// recomposition tick for ViewModel fields that are not Compose state.

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderTopChrome(
    vm: ReaderViewModel?,
    rev: Int,
    textBookmarks: List<TextBookmark>,
    fullscreenUi: Boolean,
    chromeAlpha: Float,
    chromeTouchReset: Modifier,
    faUi: Boolean,
    autoScrollRunning: Boolean,
    smartAutoScrollMode: String,
    chromePageNumbers: BookPageNumbers?,
    overflowOpen: Boolean,
    brightnessRowOpen: Boolean,
    brightnessDraft: Int?,
    smartBrightness: Int,
    onClose: () -> Unit,
    onAutoScrollRunningChange: (Boolean) -> Unit,
    onEnableSmartAutoScroll: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettingsPanel: () -> Unit,
    onOpenFont: () -> Unit,
    onOpenSpacing: () -> Unit,
    onStartChromeFade: () -> Unit,
    onOverflowOpenChange: (Boolean) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenQuotes: () -> Unit,
    onBrightnessRowOpenChange: (Boolean) -> Unit,
    onBrightnessDraftChange: (Int) -> Unit,
    onPersistBrightness: (Int) -> Unit
) {
    val v = vm
    @Suppress("UNUSED_EXPRESSION")
    rev
    val bookmarked = v?.index?.let { idx ->
        textBookmarks.any { it.chapter == idx }
    } == true
    // ReadEra layout, Novelfa style: icon row, then book
    // title + section/page subtitle, then the collapsible
    // brightness row. All colors/shapes/typography come
    // from the Novelfa (character) theme.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = if (fullscreenUi) (-400).dp else 0.dp)
            .graphicsLayer { alpha = chromeAlpha }
            .then(
                if (fullscreenUi) Modifier.clearAndSetSemantics {}
                else Modifier
            )
            .then(chromeTouchReset)
            .background(MaterialTheme.colorScheme.surface)
            // IgnoringVisibility: padding stays constant
            // while the system bars hide/show, so the
            // bar itself never jumps mid-toggle.
            .windowInsetsPadding(
                WindowInsets.statusBarsIgnoringVisibility
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                AppIcon(
                    if (faUi) AppIconKind.ArrowForward else AppIconKind.ArrowBack,
                    tint = MaterialTheme.colorScheme.onSurface, size = 20.dp
                )
            }
            Spacer(Modifier.weight(1f))
            // No TTS in Novelfa: auto-scroll takes the
            // speaker slot (play/pause the existing engine).
            IconButton(
                onClick = {
                    if (autoScrollRunning) {
                        onAutoScrollRunningChange(false)
                    } else {
                        if (smartAutoScrollMode == "off") {
                            onEnableSmartAutoScroll()
                        }
                        onAutoScrollRunningChange(true)
                    }
                },
                enabled = v != null,
                modifier = Modifier.semantics {
                    contentDescription = "auto-scroll"
                }
            ) {
                AppIcon(
                    if (autoScrollRunning) AppIconKind.Pause else AppIconKind.Play,
                    tint = if (autoScrollRunning) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    size = 20.dp
                )
            }
            IconButton(onClick = onOpenSearch, enabled = v != null) {
                AppIcon(AppIconKind.Search, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
            }
            IconButton(
                onClick = onOpenDrawer,
                enabled = v != null
            ) {
                AppIcon(AppIconKind.List, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
            }
            IconButton(onClick = onOpenSettingsPanel, enabled = v != null) {
                AppIcon(AppIconKind.Gear, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
            }
            IconButton(onClick = onOpenFont, enabled = v != null) {
                AppIcon(AppIconKind.Font, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
            }
            IconButton(onClick = onOpenSpacing, enabled = v != null) {
                AppIcon(AppIconKind.Spacing, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
            }
            IconButton(onClick = onStartChromeFade, enabled = v != null) {
                AppIcon(AppIconKind.Fullscreen, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
            }
            Box {
                IconButton(onClick = { onOverflowOpenChange(true) }) {
                    AppIcon(AppIconKind.DotsVertical, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                }
                DropdownMenu(
                    expanded = overflowOpen,
                    onDismissRequest = { onOverflowOpenChange(false) }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.reader_fullscreen)) },
                        onClick = { onOverflowOpenChange(false); onStartChromeFade() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.reader_bookmarks)) },
                        onClick = { onOverflowOpenChange(false); onOpenBookmarks() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.quotes_title)) },
                        onClick = { onOverflowOpenChange(false); onOpenQuotes() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.spacing_settings)) },
                        onClick = { onOverflowOpenChange(false); onOpenSpacing() }
                    )
                }
            }
        }
        Text(
            text = v?.bookTitle?.takeIf { it.isNotBlank() } ?: "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        val subtitle = when {
            v == null -> ""
            chromePageNumbers != null -> stringResource(
                R.string.reader_section_page,
                v.index + 1, chromePageNumbers.page, chromePageNumbers.total
            ).localizedDigits(faUi)
            else -> stringResource(
                R.string.reader_section_of, v.index + 1, v.chapters.size
            ).localizedDigits(faUi)
        }
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
        )
        if (brightnessRowOpen) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(24.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "A",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Slider(
                    value = (brightnessDraft ?: smartBrightness).toFloat(),
                    onValueChange = { onBrightnessDraftChange(it.roundToInt()) },
                    onValueChangeFinished = {
                        val v = brightnessDraft
                        if (v != null && v != smartBrightness) {
                            onPersistBrightness(v)
                        }
                    },
                    valueRange = 45f..100f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        .semantics { contentDescription = "reader brightness" },
                    thumb = {
                        Box(
                            Modifier.size(16.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    CircleShape
                                )
                                .border(
                                    2.dp,
                                    MaterialTheme.colorScheme.surface,
                                    CircleShape
                                )
                        )
                    },
                    track = { state ->
                        val range = state.valueRange
                        val fraction =
                            if (range.endInclusive > range.start) {
                                ((state.value - range.start) /
                                    (range.endInclusive - range.start))
                                    .coerceIn(0f, 1f)
                            } else 0f
                        Box(
                            Modifier.fillMaxWidth().height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant
                                        .copy(alpha = 0.45f)
                                )
                        ) {
                            Box(
                                Modifier.fillMaxHeight()
                                    .fillMaxWidth(fraction)
                                    .align(Alignment.CenterStart)
                                    .background(
                                        MaterialTheme.colorScheme.primary
                                    )
                            )
                        }
                    }
                )
                IconButton(onClick = { onBrightnessRowOpenChange(false) }) {
                    AppIcon(
                        AppIconKind.ChevronDown,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 18.dp
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable { onBrightnessRowOpenChange(true) }
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(
                    AppIconKind.Sun,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 16.dp
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.smart_brightness),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderBottomChrome(
    vm: ReaderViewModel?,
    rev: Int,
    textBookmarks: List<TextBookmark>,
    fullscreenUi: Boolean,
    chromeAlpha: Float,
    chromeTouchReset: Modifier,
    faUi: Boolean,
    chromePageNumbers: BookPageNumbers?,
    modeNow: ReadingMode,
    seekFraction: Float?,
    pagedPage: Int,
    pagedPageCount: Int,
    verticalSection: SectionPosition?,
    onToggleBookmark: () -> Unit,
    onJumpChapter: (ReaderViewModel, Int) -> Unit,
    onOpenMode: () -> Unit,
    onSeekFractionChange: (Float?) -> Unit,
    onSeekToChapter: (ReaderViewModel, Int) -> Unit
) {
    val v = vm
    @Suppress("UNUSED_EXPRESSION")
    rev
    val bookmarked = v?.index?.let { idx ->
        textBookmarks.any { it.chapter == idx }
    } == true
    val bookmarkDescription = stringResource(
        if (bookmarked) R.string.reader_bookmark_remove
        else R.string.reader_bookmark_add
    )
    // ReadEra layout, Novelfa style: bookmark / prev /
    // page X of Y / next / mode, then the progress slider
    // with one tick per section. Seeking jumps to that
    // section through the existing gotoChapter path.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = if (fullscreenUi) 400.dp else 0.dp)
            .graphicsLayer { alpha = chromeAlpha }
            .then(
                if (fullscreenUi) Modifier.clearAndSetSemantics {}
                else Modifier
            )
            .then(chromeTouchReset)
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(
                WindowInsets.navigationBarsIgnoringVisibility
            )
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onToggleBookmark,
                enabled = v != null,
                modifier = Modifier.semantics {
                    contentDescription = bookmarkDescription
                }
            ) {
                AppIcon(
                    if (bookmarked) AppIconKind.BookmarkCheck
                    else AppIconKind.Bookmark,
                    tint = if (bookmarked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    size = 20.dp
                )
            }
            IconButton(
                onClick = { v?.let { onJumpChapter(it, -1) } },
                enabled = v != null && v.index > 0,
                modifier = Modifier.semantics {
                    contentDescription = "previous"
                }
            ) {
                AppIcon(
                    if (faUi) AppIconKind.ChevronForward else AppIconKind.ChevronBack,
                    tint = MaterialTheme.colorScheme.onSurface, size = 20.dp
                )
            }
            Text(
                text = chromePageNumbers?.let { n ->
                    if (n.exact) stringResource(R.string.page_indicator, n.page, n.total)
                    else stringResource(R.string.page_indicator_approx, n.page, n.total)
                }?.localizedDigits(faUi) ?: "",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { v?.let { onJumpChapter(it, 1) } },
                enabled = v != null && v.index < v.chapters.size - 1,
                modifier = Modifier.semantics {
                    contentDescription = "next"
                }
            ) {
                AppIcon(
                    if (faUi) AppIconKind.ChevronBack else AppIconKind.ChevronForward,
                    tint = MaterialTheme.colorScheme.onSurface, size = 20.dp
                )
            }
            IconButton(onClick = onOpenMode, enabled = v != null) {
                AppIcon(
                    if (modeNow == ReadingMode.PAGED_HORIZONTAL) AppIconKind.DualPage
                    else AppIconKind.FitPage,
                    tint = MaterialTheme.colorScheme.onSurface, size = 20.dp
                )
            }
        }
        val chapterCount = v?.chapters?.size ?: 0
        val progress = seekFraction ?: if (chapterCount > 1 && v != null) {
            val within = if (modeNow == ReadingMode.PAGED_HORIZONTAL) {
                if (pagedPageCount > 0) (pagedPage - 1).toFloat() / pagedPageCount else 0f
            } else {
                verticalSection?.takeIf { it.chapter == v.index }?.fraction ?: 0f
            }
            ((v.index + within.coerceIn(0f, 1f)) / (chapterCount - 1))
                .coerceIn(0f, 1f)
        } else 0f
        Box(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            val tickColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                if (chapterCount > 1) {
                    for (i in 0 until chapterCount) {
                        val x = size.width * i / (chapterCount - 1)
                        drawLine(
                            color = tickColor,
                            start = Offset(x, size.height / 2 - 4f),
                            end = Offset(x, size.height / 2 + 4f),
                            strokeWidth = 1.5f
                        )
                    }
                }
            }
            Slider(
                value = progress,
                onValueChange = { onSeekFractionChange(it) },
                onValueChangeFinished = {
                    val frac = seekFraction
                    onSeekFractionChange(null)
                    if (frac != null && v != null && chapterCount > 1) {
                        val target = (frac * (chapterCount - 1)).roundToInt()
                            .coerceIn(0, chapterCount - 1)
                        if (target != v.index) {
                            onSeekToChapter(v, target)
                        }
                    }
                },
                enabled = v != null && chapterCount > 1,
                modifier = Modifier.fillMaxWidth(),
                    thumb = {
                        Box(
                            Modifier.size(16.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    CircleShape
                                )
                                .border(
                                    2.dp,
                                    MaterialTheme.colorScheme.surface,
                                    CircleShape
                                )
                        )
                    },
                    track = { state ->
                        val range = state.valueRange
                        val fraction =
                            if (range.endInclusive > range.start) {
                                ((state.value - range.start) /
                                    (range.endInclusive - range.start))
                                    .coerceIn(0f, 1f)
                            } else 0f
                        Box(
                            Modifier.fillMaxWidth().height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant
                                        .copy(alpha = 0.45f)
                                )
                        ) {
                            Box(
                                Modifier.fillMaxHeight()
                                    .fillMaxWidth(fraction)
                                    .align(Alignment.CenterStart)
                                    .background(
                                        MaterialTheme.colorScheme.primary
                                    )
                            )
                        }
                    }
            )
        }
    }
}
