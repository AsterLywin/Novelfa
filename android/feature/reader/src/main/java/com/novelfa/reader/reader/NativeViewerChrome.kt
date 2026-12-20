package com.novelfa.reader.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.parser.CbzBook.CbzChapter
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind

/**
 * Top and bottom chrome bars extracted from
 * [NativeImageBookViewer] (Phase 2 refactor, remainder):
 * the Koma-style floating panels overlaid on the pages.
 * Each composable receives plain state values plus
 * callbacks; the viewer keeps owning all state (chrome
 * visibility, the auto-hide tick, slider preview,
 * auto-scroll), so behaviour is unchanged. The only
 * state kept here is the top bar's overflow-menu open
 * flag, exactly where it lived before.
 */

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun NativeViewerTopChrome(
    chromeVisible: Boolean,
    chromeTapSource: MutableInteractionSource,
    onChromePress: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenOverview: () -> Unit,
    title: String,
    showPageNumbers: Boolean,
    progressPage: Int,
    pageCount: Int,
    faUi: Boolean,
    onOpenPageJump: () -> Unit,
    onOpenViewSettings: () -> Unit,
    isPaged: Boolean,
    onToggleMode: () -> Unit,
    isPdf: Boolean,
    cutMargin: Boolean,
    onToggleCutMargin: () -> Unit,
    paddingEnabled: Boolean,
    onTogglePadding: () -> Unit,
    onOpenPdfPageText: () -> Unit,
    onOpenPdfSearch: () -> Unit,
    onCloseViewer: () -> Unit
) {
    // Standard chrome overlay (2026-11-02, no
    // Scaffold): bars are plain overlay Boxes in
    // this same outer Box, top and bottom only.
    // The middle area has NO layout node above
    // the page at all, so page touches reach the
    // pager/list/Zoomable directly. Bar taps are
    // swallowed by each bar's own clickable
    // (empty onClick, no indication), so a tap
    // on a bar never falls through to the page.
    Box(
        modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.TopCenter
    ) {
            AnimatedVisibility(
                visible = chromeVisible,
                modifier = Modifier.fillMaxWidth()
                    .pointerInput(Unit) {
                        // Press only: ticking on every pointer
                        // event recomposed the viewer and
                        // relaunched the auto-hide timer per
                        // move event of a slider drag.
                        awaitPointerEventScope {
                            while (true) {
                                val event =
                                    awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press) {
                                    onChromePress()
                                }
                            }
                        }
                    }
                    .clickable(interactionSource = chromeTapSource, indication = null) {},
                enter = slideInVertically(tween(220), initialOffsetY = { -it }) + fadeIn(tween(220)),
                exit = slideOutVertically(tween(180), targetOffsetY = { -it }) + fadeOut(tween(180))
            ) {
                // Koma-style single-row floating panel,
                // Novelfa theme colors: hamburger
                // (chapters), grouped folder/bookmarks +
                // library/overview, title, page chip,
                // settings sliders, overflow for the
                // secondary actions (mode, crop, padding,
                // PDF search, close) so nothing is lost.
                val panelShape = RoundedCornerShape(20.dp)
                var overflowOpen by remember { mutableStateOf(false) }
                Row(
                    // Opaque, no shadow: a translucent panel
                    // with a 12dp shadow over the scrolling
                    // page re-blends/re-rasters every frame.
                    modifier = Modifier.fillMaxWidth()
                        .clip(panelShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            panelShape
                        )
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        modifier = Modifier.size(40.dp),
                        onClick = { onOpenDrawer() }
                    ) {
                        AppIcon(AppIconKind.List, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                    }
                    // Grouped buttons (Koma): folder+chevron
                    // = bookmarks list, library = overview.
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .clickable { onOpenBookmarks() }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(AppIconKind.Folder, tint = MaterialTheme.colorScheme.primary, size = 18.dp)
                        AppIcon(AppIconKind.ChevronDown, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 14.dp)
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .clickable { onOpenOverview() }
                            .padding(horizontal = 9.dp, vertical = 8.dp)
                    ) {
                        AppIcon(AppIconKind.Reading, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (showPageNumbers && pageCount > 0) {
                        Text(
                            text = "\u2066${progressPage + 1} / $pageCount\u2069".localizedDigits(faUi),
                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                                .clickable { onOpenPageJump() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                    IconButton(
                        modifier = Modifier.size(40.dp),
                        onClick = { onOpenViewSettings() }
                    ) {
                        AppIcon(AppIconKind.Sliders, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                    }
                    Box {
                        IconButton(
                            modifier = Modifier.size(40.dp),
                            onClick = { overflowOpen = true }
                        ) {
                            AppIcon(AppIconKind.DotsVertical, tint = MaterialTheme.colorScheme.onSurface, size = 20.dp)
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(if (isPaged) R.string.mode_horizontal else R.string.mode_vertical_continuous)) },
                                leadingIcon = { AppIcon(if (isPaged) AppIconKind.DualPage else AppIconKind.FitPage, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                onClick = { overflowOpen = false; onToggleMode() }
                            )
                                                            if (!isPdf) {
DropdownMenuItem(
                                text = { Text(stringResource(R.string.comic_cut_margin)) },
                                leadingIcon = { AppIcon(AppIconKind.Crop, tint = if (cutMargin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                onClick = { overflowOpen = false; onToggleCutMargin() }
                            )
                            }

                                                            if (!isPdf) {
DropdownMenuItem(
                                text = { Text(stringResource(R.string.comic_page_margin)) },
                                leadingIcon = { AppIcon(AppIconKind.Padding, tint = if (paddingEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                onClick = { overflowOpen = false; onTogglePadding() }
                            )
                            }

                            if (isPdf) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.pdf_page_text)) },
                                    leadingIcon = { AppIcon(AppIconKind.Font, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                    onClick = {
                                        overflowOpen = false
                                        onOpenPdfPageText()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.search_hint)) },
                                    leadingIcon = { AppIcon(AppIconKind.Search, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                    onClick = {
                                        overflowOpen = false
                                        onOpenPdfSearch()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.opening_back_to_library)) },
                                leadingIcon = { AppIcon(if (LocalLayoutDirection.current == LayoutDirection.Rtl) AppIconKind.ArrowForward else AppIconKind.ArrowBack, tint = MaterialTheme.colorScheme.onSurface, size = 18.dp) },
                                onClick = { overflowOpen = false; onCloseViewer() }
                            )
                        }
                    }
                }
            }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun NativeViewerBottomChrome(
    chromeVisible: Boolean,
    pageCount: Int,
    chromeTapSource: MutableInteractionSource,
    onChromePress: () -> Unit,
    sliderPreview: Int?,
    source: NativePageSource?,
    showPageNumbers: Boolean,
    progressPage: Int,
    faUi: Boolean,
    onOpenPageJump: () -> Unit,
    directionRtl: Boolean,
    isPaged: Boolean,
    stripPosition: Float,
    haptic: HapticFeedback,
    onSliderPreviewChange: (Int?) -> Unit,
    onJumpTo: (Int) -> Unit,
    chapters: List<CbzChapter>,
    prevChapter: CbzChapter?,
    nextChapter: CbzChapter?,
    canPrev: Boolean,
    canNext: Boolean,
    currentPage: Int,
    onStepTo: (Int) -> Unit,
    showThumbs: Boolean,
    onToggleThumbs: () -> Unit,
    bookmarks: Set<Int>,
    onToggleBookmark: () -> Unit,
    onOpenChaptersOrBookmarks: () -> Unit,
    autoScrollSpeed: Int,
    onSetAutoScrollSpeed: (Int) -> Unit,
    autoScrollPlaying: Boolean,
    onToggleAutoScrollPlaying: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
            AnimatedVisibility(
                visible = chromeVisible && pageCount > 0,
                modifier = Modifier.fillMaxWidth()
                    .pointerInput(Unit) {
                        // Press only: ticking on every pointer
                        // event recomposed the viewer and
                        // relaunched the auto-hide timer per
                        // move event of a slider drag.
                        awaitPointerEventScope {
                            while (true) {
                                val event =
                                    awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press) {
                                    onChromePress()
                                }
                            }
                        }
                    }
                    .clickable(interactionSource = chromeTapSource, indication = null) {},
                enter = slideInVertically(tween(220), initialOffsetY = { it }) + fadeIn(tween(220)),
                exit = slideOutVertically(tween(180), targetOffsetY = { it }) + fadeOut(tween(180))
            ) {
                // Koma-style two-row glass panel, Novelfa
                // theme: row1 page chip + slider, row2
                // chapter/page chevrons at the ends and
                // rotate / thumbnails / bookmark /
                // chapters / speed / play in the middle.
                val panelShape = RoundedCornerShape(20.dp)
                Column(
                    // Opaque, no shadow: a translucent panel
                    // with a 12dp shadow over the scrolling
                    // page re-blends/re-rasters every frame.
                    modifier = Modifier.fillMaxWidth()
                        .clip(panelShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            panelShape
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val preview = sliderPreview
                    if (preview != null) {
                        PageThumbnail(
                            source = source,
                            page = preview,
                            modifier = Modifier.width(120.dp)
                                .heightIn(max = 160.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showPageNumbers) {
                            Text(
                                text = "\u2066${(preview ?: progressPage) + 1} / $pageCount\u2069"
                                    .localizedDigits(faUi),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant
                                            .copy(alpha = 0.85f)
                                    )
                                    .clickable { onOpenPageJump() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (preview != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides
                                    if (directionRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                            ) {
                                Slider(
                                    value = sliderPreview?.toFloat()
                                        ?: if (isPaged) progressPage.toFloat() else stripPosition,
                                    onValueChange = { v ->
                                        val next = v.toInt().coerceIn(0, pageCount - 1)
                                        if (next != sliderPreview) {
                                            haptic.performHapticFeedback(
                                                HapticFeedbackType.TextHandleMove
                                            )
                                        }
                                        onSliderPreviewChange(next)
                                    },
                                    onValueChangeFinished = {
                                        val target = sliderPreview
                                        onSliderPreviewChange(null)
                                        if (target != null) onJumpTo(target)
                                    },
                                    valueRange = 0f..(pageCount - 1).coerceAtLeast(0).toFloat(),
                                    steps = (pageCount - 2).coerceIn(0, 1000),
                                    thumb = {
                                        Box(
                                            Modifier.size(20.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.primary,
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
                                            } else {
                                                0f
                                            }
                                        Box(
                                            Modifier.fillMaxWidth().height(6.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(
                                                    MaterialTheme.colorScheme.surfaceVariant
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Reading-start end: prev chapter/page.
                        if (chapters.size > 1) {
                            val prevChapterDescription =
                                stringResource(R.string.previous_chapter)
                            IconButton(
                                modifier = Modifier.size(38.dp).semantics {
                                    contentDescription = prevChapterDescription
                                },
                                enabled = prevChapter != null,
                                onClick = {
                                    prevChapter?.let {
                                        onJumpTo(it.firstPageIndex)
                                    }
                                }
                            ) {
                                AppIcon(
                                    if (faUi) AppIconKind.ChevronsForward else AppIconKind.ChevronsBack,
                                    tint = if (prevChapter != null) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    size = 18.dp
                                )
                            }
                        }
                        IconButton(
                            modifier = Modifier.size(38.dp),
                            enabled = canPrev,
                            onClick = { onStepTo(currentPage - 1) }
                        ) {
                            AppIcon(
                                if (faUi) AppIconKind.ChevronForward else AppIconKind.ChevronBack,
                                tint = if (canPrev) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                size = 18.dp
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            modifier = Modifier.size(38.dp),
                            onClick = { onToggleThumbs() }
                        ) {
                            AppIcon(
                                AppIconKind.Images,
                                tint = if (showThumbs) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                size = 19.dp
                            )
                        }
                        if (pageCount > 0) {
                            val bookmarked = currentPage in bookmarks
                            val bookmarkDescription =
                                stringResource(R.string.comic_bookmark)
                            IconButton(
                                modifier = Modifier.size(38.dp).semantics {
                                    contentDescription = bookmarkDescription
                                },
                                onClick = {
                                    onToggleBookmark()
                                }
                            ) {
                                AppIcon(
                                    if (bookmarked) AppIconKind.BookmarkCheck else AppIconKind.Bookmark,
                                    tint = if (bookmarked) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    size = 19.dp
                                )
                            }
                        }
                        IconButton(
                            modifier = Modifier.size(38.dp),
                            onClick = { onOpenChaptersOrBookmarks() }
                        ) {
                            AppIcon(AppIconKind.Bookmarks, tint = MaterialTheme.colorScheme.onSurface, size = 19.dp)
                        }
                        // Auto-scroll speed + play/pause grouped in
                        // one stroked container: they control the
                        // same feature, so they read as one unit.
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Auto-scroll speed: tap cycles presets.
                            Text(
                                text = autoScrollSpeed.toString().localizedDigits(faUi),
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val speeds = listOf(40, 60, 90, 140, 200, 300)
                                        val next = speeds.firstOrNull { it > autoScrollSpeed }
                                            ?: speeds.first()
                                        onSetAutoScrollSpeed(next)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            // Play/pause, highlighted while playing.
                            val autoScrollDescription = stringResource(
                                if (autoScrollPlaying) R.string.comic_auto_scroll_pause
                                else R.string.comic_auto_scroll_play
                            )
                            Box(
                                modifier = Modifier.size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (autoScrollPlaying) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                        }
                                    )
                                    .clickable(enabled = !isPaged) {
                                        onToggleAutoScrollPlaying()
                                    }
                                    .semantics {
                                        contentDescription = autoScrollDescription
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                AppIcon(
                                    if (autoScrollPlaying) AppIconKind.Pause else AppIconKind.Play,
                                    tint = if (isPaged) {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                    } else if (autoScrollPlaying) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    size = 19.dp
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        // Reading-end: next page/chapter.
                        IconButton(
                            modifier = Modifier.size(38.dp),
                            enabled = canNext,
                            onClick = { onStepTo(currentPage + 1) }
                        ) {
                            AppIcon(
                                if (faUi) AppIconKind.ChevronBack else AppIconKind.ChevronForward,
                                tint = if (canNext) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                size = 18.dp
                            )
                        }
                        if (chapters.size > 1) {
                            val nextChapterDescription =
                                stringResource(R.string.next_chapter)
                            IconButton(
                                modifier = Modifier.size(38.dp).semantics {
                                    contentDescription = nextChapterDescription
                                },
                                enabled = nextChapter != null,
                                onClick = {
                                    nextChapter?.let {
                                        onJumpTo(it.firstPageIndex)
                                    }
                                }
                            ) {
                                AppIcon(
                                    if (faUi) AppIconKind.ChevronsBack else AppIconKind.ChevronsForward,
                                    tint = if (nextChapter != null) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    size = 18.dp
                                )
                            }
                        }
                    }
                }
            }
    }
}
