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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.CropRect
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind

/**
 * Page content of [NativeImageBookViewer] (Phase 2 refactor,
 * part A): the error / loading states, the paged
 * [HorizontalPager] (single, dual and split-wide items) and
 * the continuous strip [LazyColumn], plus the thumbnail
 * strip ([LazyRow]) that floats over the bottom chrome.
 * The viewer keeps owning every state value and guard; this
 * file only receives plain values plus callbacks, so the UI
 * below is the exact block the viewer used to inline.
 */
@Composable
internal fun NativeViewerContent(
    openError: Boolean,
    source: NativePageSource?,
    isPaged: Boolean,
    errorRes: Int,
    loadingRes: Int,
    onClose: () -> Unit,
    screenWidthPx: Int,
    screenHeightPx: Int,
    dualPage: Boolean,
    dualPairs: List<DualPair>?,
    useSplit: Boolean,
    splitItems: List<SplitWideItem>?,
    pagerState: PagerState,
    directionRtl: Boolean,
    pageTransitions: Boolean,
    listState: LazyListState,
    stripZoomState: MutableState<PageZoomState>,
    stripFitFraction: Float,
    pageGapDp: Int,
    pageCount: Int,
    renderWidthPx: Int,
    zoomFactors: List<Float>,
    zoomIndex: Int,
    cutMargin: Boolean,
    cropPadH: Int,
    cropPadV: Int,
    paddingRatio: Float,
    maxContentWidthDp: Int,
    pageBg: Color,
    fitMode: String,
    sharpen: Boolean,
    sharpenLevel: Int,
    upscaleMode: String,
    filterGray: Boolean,
    filterContrast: Boolean,
    filterInvert: Boolean,
    manualCropRects: Map<Int, CropRect>,
    isPdf: Boolean,
    doubleTapZoom: Boolean,
    doubleTapZoomSpeed: Int,
    zoomStartPosition: String,
    navigatePan: Boolean,
    effectiveRtl: Boolean,
    tapZoneLayout: String,
    invertTapZones: Boolean,
    currentPage: Int,
    dualInvertOrder: Boolean,
    pairDirection: LayoutDirection,
    bookId: String,
    pageBitmapCache: NativePageBitmapCache,
    pdfTextUi: PdfTextUiState,
    pdfUi: PdfSearchUiState,
    pdfHitGeom: PdfHitGeom?,
    density: Density,
    onPageTap: (Float, Float) -> Unit,
    onTapSuppress: () -> Unit,
    onLongTap: () -> Unit,
    onNavigatePan: () -> Unit,
    onPagedZoomScale: (Float) -> Unit,
    stripTouchObserverModifier: Modifier.() -> Modifier,
    endOfSectionCard: @Composable () -> Unit,
    pdfSelectionLayer: @Composable (Int) -> Unit
) {
    when {
        openError -> {
            Box(
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { offset ->
                            onPageTap(
                                if (screenWidthPx > 0) {
                                    offset.x / screenWidthPx
                                } else {
                                    0.5f
                                },
                                if (screenHeightPx > 0) {
                                    offset.y / screenHeightPx
                                } else {
                                    0.5f
                                }
                            )
                        })
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(errorRes))
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onClose) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        }
        source == null -> {
            Box(
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { offset ->
                            onPageTap(
                                if (screenWidthPx > 0) {
                                    offset.x / screenWidthPx
                                } else {
                                    0.5f
                                },
                                if (screenHeightPx > 0) {
                                    offset.y / screenHeightPx
                                } else {
                                    0.5f
                                }
                            )
                        })
                    },
                contentAlignment = Alignment.Center
            ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(stringResource(loadingRes))
            }
        }
    }
    isPaged -> {
        val activeSource = source!!
        val pairs = dualPairs
        val useDual = dualPage && pairs != null
        HorizontalPager(
            state = pagerState,
            key = { pagerIdx ->
                when {
                    useDual -> "dual-$pagerIdx"
                    useSplit -> "split-$pagerIdx"
                    else -> "page-$pagerIdx"
                }
            },
            modifier = Modifier.fillMaxSize()
                .background(pageBg),
            // Page direction (ComicScreen's
            // set_img_page_direction_pager): the pager
            // already reads right-to-left in this RTL
            // layout, so left-to-right is the reversed
            // layout, not a different component.
            reverseLayout = !directionRtl,
            // Prefetch two pages each way, not one:
            // a paged turn used to compose its target
            // only as the swipe started, so the target's
            // whole decode (zip stream + pixels, or a
            // PDFium render, serialized inside the
            // native library) ran while the user was
            // already dragging — the lag users report.
            // With two, both neighbours of the current
            // page are decoded while the user is still
            // reading it, so an ordinary one-page turn
            // lands on a finished bitmap. The cost is
            // up to two more live bitmaps beside the
            // current page; the return-visit park stays
            // at 4, so the bitmap budget grows by that
            // much and no more. A fast multi-page fling
            // still decodes pages it passes — no pager
            // setting can decode pages that were never
            // composed — but the first turn, the common
            // case, no longer waits on a decode.
            beyondViewportPageCount = 2,
            // Easier page turns (2026-12-15, user video):
            // the default snap positional threshold is
            // 0.5, so a slow drag had to pass HALF the
            // screen or it snapped back — sliding felt
            // like fighting the page. 0.25 turns the page
            // once a quarter is dragged, like Mihon/Koma.
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapPositionalThreshold = 0.25f
            )
        ) { pagerIdx ->
            // One item, one set of parameters: the only
            // thing that varies between single and dual
            // is which page(s) the item shows.
            @Composable
            fun singleItem(page: Int, halfSide: Int = 0) {
                Box(Modifier.fillMaxSize()) {
                    NativePageItem(
                        source = activeSource,
                        page = page,
                        renderWidthPx = renderWidthPx,
                        paged = true,
                        zoomFactor = zoomFactors[zoomIndex],
                        cropMargin = cutMargin,
                        cropPadH = cropPadH,
                        cropPadV = cropPadV,
                        paddingRatio = paddingRatio,
                        pageBg = pageBg,
                        screenWidthPx = screenWidthPx,
                        screenHeightPx = screenHeightPx,
                        fitMode = fitMode,
                        sharpen = sharpen,
                        sharpenLevel = sharpenLevel,
                        upscaleMode = upscaleMode,
                        filterGray = filterGray,
                        filterContrast = filterContrast,
                        filterInvert = filterInvert,
                        manualCropRect = if (isPdf) null else manualCropRects[page],
                        halfSide = halfSide,
                        onTap = { fx, fy -> onPageTap(fx, fy) },
                        onDoubleTap = { onTapSuppress() },
                        onLongTap = { onLongTap() },
                        doubleTapZoomEnabled = doubleTapZoom,
                        doubleTapZoomAnimMs = doubleTapZoomSpeed,
                        zoomStartPosition = zoomStartPosition,
                        navigatePan = navigatePan,
                        effectiveRtl = effectiveRtl,
                        tapActionFor = { fx, fy ->
                            comicTapAction(
                                tapZoneLayout, fx, fy, isPaged,
                                effectiveRtl, invertTapZones
                            )
                        },
                        onNavigatePan = { onNavigatePan() },
                        onZoomScale = { scale ->
                            // Current page, plus its dual
                            // partner half when spread.
                            if (page == currentPage ||
                                (dualPage && page == currentPage + 1)
                            ) onPagedZoomScale(scale)
                        },
                        sessionKey = bookId,
                        slotKey = pagerIdx,
                        activeSlotKey = pagerState.currentPage,
                        zoomPageId = "pager-$pagerIdx-page-$page-half-$halfSide",
                        bitmapCache = pageBitmapCache,
                        pageOverlay = if (isPdf && halfSide == 0) {
                            { p -> pdfSelectionLayer(p) }
                        } else null,
                        gesturesLocked =
                            pdfTextUi.selection?.page == page
                    )
                    // PDF search highlight (task 4b): the
                    // overlay reproduces this item's own
                    // fit-width layout — full width x the
                    // padding shrink, the page's aspect,
                    // centered in a viewport-tall box (see
                    // the overlay note for the paths where
                    // it is skipped). It sits inside the
                    // turn box, so it tilts with the page
                    // on a turn; it takes no pointer input,
                    // so taps still reach the page.
                    val geom = pdfHitGeom
                    if (geom != null && pdfUi.result.current?.page == page &&
                        halfSide == 0 &&
                        fitMode != "height" && fitMode != "original" &&
                        fitMode != "stretch" &&
                        !cutMargin &&
                        manualCropRects[page] == null
                    ) {
                        val ratio = geom.pageWidth / geom.pageHeight
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val viewportHeight = maxHeight
                            Box(
                                modifier = Modifier.fillMaxWidth()
                                    .heightIn(min = viewportHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                PdfSearchHighlightOverlay(
                                    geom = geom,
                                    modifier = Modifier
                                        .fillMaxWidth(paddingShrink(paddingRatio))
                                        .aspectRatio(ratio)
                                )
                            }
                        }
                    }
                }
            }
            // Page-turn transition: a plain pager slide reads
            // flat, so each page tilts in 3D, shrinks slightly
            // and fades as it leaves — the turn reads as a page
            // turning, not a strip sliding. The offset is
            // signed, so the tilt follows the swipe direction
            // in both RTL and LTR layouts (reverseLayout
            // already mirrors it); in dual mode the whole
            // pair tilts as one spread.
            // The offset is read INSIDE the graphicsLayer
            // block (draw phase), never in composition:
            // reading currentPageOffsetFraction here used
            // to recompose every composed pager item (five,
            // with the prefetch) on every scroll frame —
            // the slide lag on the phone (2026-12-14). The
            // turn itself is deliberately plain now: no 3D
            // tilt (it re-rasters the whole page layer each
            // frame on a weak GPU), just a slight shrink
            // and fade as the page leaves.
            val turnModifier = if (!pageTransitions) {
                // Transitions off: a plain pager slide.
                Modifier
            } else Modifier.graphicsLayer {
                val pageOffset = (pagerState.currentPage - pagerIdx) +
                    pagerState.currentPageOffsetFraction
                val abs = kotlin.math.abs(pageOffset).coerceAtMost(1f)
                val scale = 1f - 0.04f * abs
                scaleX = scale
                scaleY = scale
                alpha = 1f - 0.25f * abs
            }
            if (!useDual && useSplit) {
                val item = splitItems?.getOrNull(pagerIdx)
                if (item != null) {
                    Box(turnModifier.fillMaxSize()) {
                        singleItem(item.page, item.halfSide)
                    }
                }
            } else if (!useDual) {
                Box(turnModifier.fillMaxSize()) {
                    singleItem(pagerIdx)
                }
            } else {
                val pair = pairs?.getOrNull(pagerIdx)
                when (pair) {
                    null -> Unit
                    is DualPair.Single -> Box(turnModifier.fillMaxSize()) {
                        singleItem(pair.firstPage)
                    }
                    is DualPair.Pair -> {
                        // The pair is laid out in the
                        // BOOK direction, not the UI
                        // locale's: the provider makes the
                        // first child sit on the reading
                        // side (right for RTL books, left
                        // for LTR) even when the UI locale
                        // disagrees — the old bare Row
                        // followed the UI locale and put
                        // LTR-book pairs backwards in an
                        // RTL UI. The provider also
                        // carries the 180 mirror (see
                        // pairDirection above).
                        CompositionLocalProvider(
                            LocalLayoutDirection provides pairDirection
                        ) {
                            Row(turnModifier.fillMaxSize()) {
                                // Invert dual order (Mihon):
                                // the spread's pages swap
                                // slots; progress and pairing
                                // are unchanged.
                                val firstSlot =
                                    if (dualInvertOrder) pair.secondPage
                                    else pair.firstPage
                                val secondSlot =
                                    if (dualInvertOrder) pair.firstPage
                                    else pair.secondPage
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    singleItem(firstSlot)
                                }
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    singleItem(secondSlot)
                                }
                            }
                        }
                    }
                    is DualPair.Split -> {
                        // One landscape page across the
                        // pair: the half read FIRST goes
                        // in the first slot — in RTL that
                        // is the RIGHT half (reading
                        // starts on the right), in LTR
                        // the LEFT half. Row lays the
                        // first child per direction, so
                        // (first-read half, second half)
                        // lands correctly in both.
                        // First-read half mirrors with
                        // the layout (see pairDirection):
                        // RTL reads the right half first,
                        // LTR the left half, 180 swaps it.
                        val (firstSide, secondSide) = when {
                            dualInvertOrder && effectiveRtl -> 1 to 2
                            dualInvertOrder -> 2 to 1
                            effectiveRtl -> 2 to 1
                            else -> 1 to 2
                        }
                        CompositionLocalProvider(
                            LocalLayoutDirection provides pairDirection
                        ) {
                            Row(turnModifier.fillMaxSize()) {
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    singleItem(pair.firstPage, firstSide)
                                }
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    singleItem(pair.firstPage, secondSide)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    else -> {
        val activeSource = source!!
        // One host per strip (not per page): every
        // strip item reads the same one.
        val stripHost = StripZoomHost(
            listState, horizontal = false,
            screenWidthPx.toFloat(), screenHeightPx.toFloat(),
            stripFitFraction
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .background(pageBg)
                .stripPinchDetector(
                    stripZoomState, listState, horizontal = false,
                    screenWidthPx.toFloat(), screenHeightPx.toFloat(),
                    stripFitFraction
                )
                .stripTouchObserverModifier(),
            horizontalAlignment = Alignment.CenterHorizontally,
            // Koma pageGap: 0 (default) = pages touch,
            // as before; up to 64dp between pages.
            verticalArrangement = Arrangement.spacedBy(pageGapDp.dp)
        ) {
            items(pageCount, key = { it }, contentType = { "page" }) { page ->
                Box {
                    NativePageItem(
                        source = activeSource,
                        page = page,
                        renderWidthPx = renderWidthPx,
                        paged = false,
                        zoomFactor = zoomFactors[zoomIndex],
                        cropMargin = cutMargin,
                        cropPadH = cropPadH,
                        cropPadV = cropPadV,
                        paddingRatio = paddingRatio,
                        maxStripWidthDp = maxContentWidthDp,
                        pageBg = pageBg,
                        screenWidthPx = screenWidthPx,
                        screenHeightPx = screenHeightPx,
                        fitMode = fitMode,
                        sharpen = sharpen,
                        sharpenLevel = sharpenLevel,
                        upscaleMode = upscaleMode,
                        filterGray = filterGray,
                        filterContrast = filterContrast,
                        filterInvert = filterInvert,
                        manualCropRect = if (isPdf) null else manualCropRects[page],
                        onTap = { fx, fy -> onPageTap(fx, fy) },
                        onDoubleTap = { onTapSuppress() },
                        onLongTap = { onLongTap() },
                        doubleTapZoomEnabled = doubleTapZoom,
                        doubleTapZoomAnimMs = doubleTapZoomSpeed,
                        zoomStartPosition = zoomStartPosition,
                        navigatePan = navigatePan,
                        effectiveRtl = effectiveRtl,
                        tapActionFor = { fx, fy ->
                            comicTapAction(
                                tapZoneLayout, fx, fy, isPaged,
                                effectiveRtl, invertTapZones
                            )
                        },
                        onNavigatePan = { onNavigatePan() },
                        sessionKey = bookId,
                        zoomPageId = "strip-$page",
                        externalZoomState = stripZoomState,
                        stripHost = stripHost,
                        bitmapCache = pageBitmapCache,
                        pageOverlay = if (isPdf) {
                            { p -> pdfSelectionLayer(p) }
                        } else null,
                        gesturesLocked =
                            pdfTextUi.selection?.page == page
                    )
                    // PDF search highlight (task 4b): the
                    // strip item IS the page (required
                    // width x the page's aspect), so the
                    // overlay takes the same size and rides
                    // the list scroll with it. Same plain
                    // path gate as the paged overlay (see
                    // the overlay note); the strip's pinch
                    // scale is in the width, but a
                    // cross-axis pan is not tracked, like
                    // the paged pinch.
                    val geom = pdfHitGeom
                    if (geom != null && pdfUi.result.current?.page == page &&
                        !cutMargin &&
                        manualCropRects[page] == null
                    ) {
                        val ratio = geom.pageWidth / geom.pageHeight
                        val crossDp = with(density) {
                            stripItemCrossPx(
                                screenWidthPx.toFloat(),
                                stripFitFraction,
                                stripZoomState.value.scale
                            ).toDp()
                        }
                        PdfSearchHighlightOverlay(
                            geom = geom,
                            modifier = Modifier
                                .requiredWidth(crossDp)
                                .aspectRatio(ratio)
                        )
                    }
                }
            }
            // End-of-section card as the last strip
            // item (index pageCount; tracking/restore
            // already clamp page indices, so it never
            // becomes the saved page).
            item(key = "end-of-section") {
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp)
                ) {
                    endOfSectionCard()
                }
            }
        }
    }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun NativeViewerThumbsStrip(
    showThumbs: Boolean,
    chromeVisible: Boolean,
    pageCount: Int,
    progressPage: Int,
    source: NativePageSource?,
    faUi: Boolean,
    onDismiss: () -> Unit,
    onJumpToPage: (Int) -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(
                start = 12.dp, end = 12.dp,
                bottom = if (chromeVisible) 150.dp else 16.dp
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = showThumbs && pageCount > 0,
            enter = slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(180)) { it / 3 } + fadeOut(tween(180))
        ) {
            val thumbShape = RoundedCornerShape(20.dp)
            Column(
                // Opaque, no shadow (see the chrome panels).
                modifier = Modifier.fillMaxWidth()
                    .clip(thumbShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        thumbShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.thumbnails_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        modifier = Modifier.size(32.dp),
                        onClick = { onDismiss() }
                    ) {
                        AppIcon(
                            AppIconKind.Close,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 16.dp
                        )
                    }
                }
                val thumbListState = rememberLazyListState()
                LaunchedEffect(showThumbs) {
                    if (showThumbs && pageCount > 0) {
                        // Centre the current page in the strip
                        // (item ~74dp wide incl. spacing).
                        thumbListState.scrollToItem(
                            progressPage.coerceIn(0, pageCount - 1),
                            -220
                        )
                    }
                }
                LazyRow(
                    state = thumbListState,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(pageCount, key = { it }, contentType = { "page" }) { page ->
                        val active = page == progressPage
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (active) {
                                        MaterialTheme.colorScheme.primaryContainer
                                            .copy(alpha = 0.55f)
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                            .copy(alpha = 0.5f)
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    onDismiss()
                                    onJumpToPage(page)
                                }
                                .padding(4.dp)
                        ) {
                            PageThumbnail(
                                source = source,
                                page = page,
                                modifier = Modifier.width(64.dp).height(96.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Text(
                                text = (page + 1).toString().localizedDigits(faUi),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (active) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
