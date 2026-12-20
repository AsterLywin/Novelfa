package com.novelfa.reader.reader

/**
 * One page's finger-zoom state, session-only.
 *
 * This is the per-page zoom model: each page (more precisely, each
 * page box — a dual-page split's two halves are two boxes of one
 * page) owns one of these in the pager; strip boxes each own one
 * too, held in the viewer's per-page registry (see
 * ZoomablePageContainer) — ComicScreen's method, so zooming one
 * strip page never moves another. The state is deliberately NOT
 * into the database, DataStore, backup or reading progress.
 * [pageId] is a session-scoped label only ("pager-3-half-0",
 * "strip-12") — it identifies the box inside one reader session
 * so a stale state can never be mistaken for another page's, and
 * it is never stored anywhere.
 *
 * Pure Kotlin, no Compose dependency, so the whole zoom math is
 * unit-testable on the JVM (see PageZoomStateTest).
 *
 * - [scale]: the user zoom multiplier on top of the page's own
 *   fit size (1 = the fit size itself, never smaller).
 * - [offsetX]/[offsetY]: the pan of the zoomed content inside its
 *   own box, in pixels, clamped by [clampPan] so the content can
 *   never leave its allowed range.
 */
internal data class PageZoomState(
    val pageId: String,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    /** True once the page is zoomed past its fit size. */
    val isZoomed: Boolean get() = scale > 1f

    /** The fit-size identity: scale 1, no pan. */
    fun reset(): PageZoomState = copy(scale = 1f, offsetX = 0f, offsetY = 0f)
}

/** Zoom never goes below the page's fit size. */
private const val MIN_PAGE_ZOOM = 1f

/** Zoom never goes above 4x the fit size (the project's existing cap). */
private const val MAX_PAGE_ZOOM = 4f

/**
 * Double-tap toggles back to 1x only once the page is clearly
 * zoomed; a scale barely above 1 still counts as "at fit size"
 * for the toggle, so a rounding wobble never traps the user.
 */
private const val PAGE_ZOOM_DOUBLE_TAP_THRESHOLD = 1.05f

/** Coerces a scale into [MIN_PAGE_ZOOM, MAX_PAGE_ZOOM]; non-finite input becomes 1x. */
internal fun coerceZoomScale(scale: Float): Float =
    if (scale.isFinite()) scale.coerceIn(MIN_PAGE_ZOOM, MAX_PAGE_ZOOM) else MIN_PAGE_ZOOM

/**
 * Pinch-span noise floor, in pixels: below it the finger
 * distance carries no usable zoom signal. A pinch is a ratio
 * (new span / old span), so when the span is a few pixels a
 * 1-2px touch wobble is a 20-50% scale jump per frame — the
 * image trembles while the fingers hover nearly touching
 * (pinch-in starts and pinch-out ends, where the span is
 * small by nature). At or above the floor the ratio is a real
 * signal and the scale follows it exactly; below it the scale
 * is held and the gesture pans only (focalPan with an
 * unchanged scale is a pure centroid pan), so close-finger
 * dragging still tracks the fingers. Normal pinches run at
 * 50-400px spans and never notice the floor.
 */
internal const val MIN_PINCH_SPAN_PX = 20f

/**
 * Span-smoothing factor: each gesture frame moves the smoothed
 * span this fraction of the way toward the raw span (see
 * [smoothPinchSpan]). Half per frame: the 0.75 scale smoothing
 * it replaces made zoom feel very slow on device (2026-11-05
 * report) — a per-frame ratio target smoothed that way trails
 * the fingers by 16-29% on a 2x pinch, because the lag feeds
 * back into the next frame's target and compounds. Smoothing
 * the span instead bounds the lag to a few percent (it shrinks
 * as the span grows) while damping the same 1-3% touch noise
 * by the same factor the old scale smoothing did.
 */
private const val SPAN_SMOOTHING_ALPHA = 0.5f

/**
 * One smoothed span frame: halfway from [prevSmoothedSpan]
 * toward [span], never below [MIN_PINCH_SPAN_PX]. Why the span
 * is smoothed instead of the scale: the scale must track the
 * fingers 1:1 or the zoom feels slow, and any smoothing on a
 * per-frame ratio target compounds (see above). The span is a
 * plain value, not a ratio product, so its smoothing lag is
 * bounded — a few pixels for a fast pinch, shrinking in
 * relative terms as the span grows — and it damps the same
 * per-frame touch noise that used to shimmer the offset. A
 * non-finite or non-positive span holds the previous smoothed
 * span; a non-finite previous span restarts from the raw span.
 */
internal fun smoothPinchSpan(prevSmoothedSpan: Float, span: Float): Float {
    if (!span.isFinite() || span <= 0f) return prevSmoothedSpan
    if (!prevSmoothedSpan.isFinite() || prevSmoothedSpan <= 0f) {
        return span.coerceAtLeast(MIN_PINCH_SPAN_PX)
    }
    val smoothed = prevSmoothedSpan + SPAN_SMOOTHING_ALPHA * (span - prevSmoothedSpan)
    return smoothed.coerceAtLeast(MIN_PINCH_SPAN_PX)
}

/**
 * One pinch frame's scale, referenced to the gesture start:
 * [startScale] at [startSpan], now at [span]. The scale is the
 * absolute ratio from the start, not a per-frame ratio chained
 * onto the previous frame — so it tracks the fingers 1:1 and
 * cannot lag behind them the way a smoothed per-frame target
 * did. The result is always coerced into [MIN_PAGE_ZOOM,
 * MAX_PAGE_ZOOM]. The span floor lives in the caller, not
 * here: below the floor the caller holds the current scale
 * (returning [startScale] here would snap the zoom back to
 * the gesture-start scale on a pinch-out). Bad inputs hold
 * the start scale.
 */
internal fun pinchTargetScale(startScale: Float, startSpan: Float, span: Float): Float {
    val start = coerceZoomScale(startScale)
    if (!startSpan.isFinite() || !span.isFinite() ||
        startSpan <= 0f || span <= 0f
    ) return start
    return coerceZoomScale(start * (span / startSpan))
}

/**
 * Pan clamp for a box of [boxWidth] x [boxHeight] pixels at [scale].
 * The content is centred, so each direction can move at most half
 * the overflow: (box * scale - box) / 2. At 1x the clamp is zero,
 * so a stale offset can never shift an unzoomed page. Each axis
 * is clamped independently, so a page narrower than the viewport
 * in one direction simply has no pan in that direction.
 */
internal fun clampPan(
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    boxWidth: Float,
    boxHeight: Float
): Pair<Float, Float> {
    val s = coerceZoomScale(scale)
    val maxX = ((boxWidth * s - boxWidth) / 2f).coerceAtLeast(0f)
    val maxY = ((boxHeight * s - boxHeight) / 2f).coerceAtLeast(0f)
    return offsetX.coerceIn(-maxX, maxX) to offsetY.coerceIn(-maxY, maxY)
}

/**
 * Pinch focal math: the new pan after zooming from [oldScale] to
 * [newScale] around ([focalX], [focalY]) in box coordinates, with
 * the centroid moving by ([centroidDeltaX], [centroidDeltaY]).
 * The content point under the fingers stays under them: first
 * pan by the centroid move, then zoom around the new focal
 * point. The result is clamped to the box at the new scale.
 * This is the exact math the gesture loop applies per move.
 */
internal fun focalPan(
    oldScale: Float,
    oldOffsetX: Float,
    oldOffsetY: Float,
    centroidDeltaX: Float,
    centroidDeltaY: Float,
    newScale: Float,
    focalX: Float,
    focalY: Float,
    centerX: Float,
    centerY: Float,
    boxWidth: Float,
    boxHeight: Float
): Pair<Float, Float> {
    val old = coerceZoomScale(oldScale)
    val new = coerceZoomScale(newScale)
    var x = oldOffsetX + centroidDeltaX
    var y = oldOffsetY + centroidDeltaY
    x = (focalX - centerX) * (1f - new / old) + x * (new / old)
    y = (focalY - centerY) * (1f - new / old) + y * (new / old)
    return clampPan(x, y, new, boxWidth, boxHeight)
}

/**
 * The double-tap animation's offset at an intermediate [value]
 * between [fromScale] and the target, around ([tapX], [tapY]).
 * At [value] == [fromScale] this is exactly the starting offset;
 * at the target it is the focal-preserving end offset (see
 * [doubleTapEndOffset]), so the animation never snaps at either
 * end. The result is clamped to the box at [value].
 */
internal fun doubleTapAnimOffset(
    fromScale: Float,
    fromOffsetX: Float,
    fromOffsetY: Float,
    value: Float,
    tapX: Float,
    tapY: Float,
    centerX: Float,
    centerY: Float,
    boxWidth: Float,
    boxHeight: Float
): Pair<Float, Float> {
    val from = coerceZoomScale(fromScale)
    val v = coerceZoomScale(value)
    val x = (tapX - centerX) * (1f - v / from) + fromOffsetX * (v / from)
    val y = (tapY - centerY) * (1f - v / from) + fromOffsetY * (v / from)
    return clampPan(x, y, v, boxWidth, boxHeight)
}

/**
 * The settled offset of a double-tap zoom from [fromScale] to
 * [toScale] around ([tapX], [tapY]): the tapped detail lands
 * under the finger. Equivalent to [focalPan] with no centroid
 * move; kept separate so the animation's end state is testable
 * on its own.
 */
internal fun doubleTapEndOffset(
    fromScale: Float,
    fromOffsetX: Float,
    fromOffsetY: Float,
    toScale: Float,
    tapX: Float,
    tapY: Float,
    centerX: Float,
    centerY: Float,
    boxWidth: Float,
    boxHeight: Float
): Pair<Float, Float> =
    doubleTapAnimOffset(
        fromScale, fromOffsetX, fromOffsetY, toScale,
        tapX, tapY, centerX, centerY, boxWidth, boxHeight
    )

/** Double-tap target: clearly zoomed -> back to 1x, otherwise -> 2x. */
internal fun doubleTapTargetScale(scale: Float): Float =
    if (scale > PAGE_ZOOM_DOUBLE_TAP_THRESHOLD) MIN_PAGE_ZOOM else 2f

/**
 * Paged reset decision. A page box belongs to [slotKey] (its pager
 * item index); the viewer reports the currently displayed item as
 * [activeSlotKey]. The box must reset exactly when both are known
 * and differ — i.e. this box is no longer the displayed page.
 * Null on either side means "no paged reset applies" (a strip
 * item, or an unknown slot), so the answer is false and the box
 * keeps its own zoom. This is deliberately NOT a scroll-offset
 * test: a partial swipe that settles back must not reset anything.
 */
internal fun shouldResetZoom(slotKey: Int?, activeSlotKey: Int?): Boolean =
    slotKey != null && activeSlotKey != null && slotKey != activeSlotKey

/**
 * One-canvas strip zoom (2026-11-05): the strip is ONE box —
 * every page laid out at fit size x the SHARED scale, stuck
 * together with no gap and no overlap — so zoom changes the
 * LAYOUT, not a GPU transform inside each page box. The main
 * axis pan IS the list scroll; the cross axis pan is one
 * shared offset for all pages. The functions below are the
 * focal math for that model, pure so the strip detector and
 * the double-tap animation both run them, and the tests pin
 * them. The per-page box math above (focalPan, clampPan) is
 * untouched: paged mode still zooms one box at a time.
 */

/**
 * Main-axis scroll compensation for one scale step: the list
 * must scroll by this much (positive = content moves up, the
 * usual scrollBy sign) so the content point under the centroid
 * stays under it when the scale goes from [oldScale] to
 * [newScale]. [itemOffsetMain] is the leading edge of the item
 * under the centroid, in viewport coordinates (negative when
 * scrolled past); [centroidMain] is the centroid on the same
 * axis. The content point sits (centroidMain - itemOffsetMain)
 * below that edge; after scaling it sits that distance times
 * (new/old) below the edge, so the edge must move to
 * centroidMain - (centroidMain - itemOffsetMain) * (new/old),
 * and the scroll delta is the edge's move, negated (scrolling
 * forward by D moves content by -D). Zero when the scale does
 * not change; a shortfall is the caller's to accept (scrollBy
 * clamps at the list ends, so the focal point drifts a little
 * at the very top/bottom — the same edge behaviour PhotoView
 * has).
 */
internal fun stripScrollDelta(
    itemOffsetMain: Float,
    centroidMain: Float,
    oldScale: Float,
    newScale: Float
): Float {
    val old = coerceZoomScale(oldScale)
    val new = coerceZoomScale(newScale)
    if (old == new) return 0f
    if (!itemOffsetMain.isFinite() || !centroidMain.isFinite()) return 0f
    return itemOffsetMain - centroidMain + (centroidMain - itemOffsetMain) * (new / old)
}

/**
 * Cross-axis shared offset after one scale step: the content
 * point under the centroid stays under it. The item is
 * [fitFraction] of the viewport wide (tall in a horizontal
 * strip) at fit size, centred, plus the shared [oldOffsetCross]
 * translation; its size at [scale] is viewportCross x
 * fitFraction x scale. The result is clamped so no edge of the
 * strip can enter the viewport (see [stripMaxCrossOffset]).
 * Unchanged when the scale does not change.
 */
internal fun stripCrossOffset(
    oldScale: Float,
    oldOffsetCross: Float,
    centroidCross: Float,
    viewportCross: Float,
    fitFraction: Float,
    newScale: Float
): Float {
    val old = coerceZoomScale(oldScale)
    val new = coerceZoomScale(newScale)
    if (!viewportCross.isFinite() || viewportCross <= 0f) return 0f
    if (!centroidCross.isFinite() || !oldOffsetCross.isFinite()) return oldOffsetCross
    val frac = fitFraction.coerceIn(0f, 1f)
    val oldSize = viewportCross * frac * old
    val oldEdge = (viewportCross - oldSize) / 2f + oldOffsetCross
    val content = centroidCross - oldEdge
    val newSize = viewportCross * frac * new
    val newEdge = (viewportCross - newSize) / 2f
    val raw = centroidCross - content * (new / old) - newEdge
    val max = stripMaxCrossOffset(newSize, viewportCross)
    return raw.coerceIn(-max, max)
}

/**
 * Cross-axis pan bound for a strip item [boxCrossPx] wide
 * (tall) in a [viewportCrossPx] viewport: each direction can
 * move at most half the overflow. At fit size (or narrower)
 * the bound is zero, so an unzoomed strip never shifts.
 */
internal fun stripMaxCrossOffset(boxCrossPx: Float, viewportCrossPx: Float): Float {
    if (!boxCrossPx.isFinite() || !viewportCrossPx.isFinite()) return 0f
    return ((boxCrossPx - viewportCrossPx) / 2f).coerceAtLeast(0f)
}
/**
 * One-canvas strip item cross size in px: the fit size x the
 * shared strip scale — viewportCross x shrink x scale. The
 * item MUST be laid out at this size with a REQUIRED size
 * modifier (requiredWidth / requiredHeight), never a fill
 * modifier: FillNode.measure coerces round(max * fraction)
 * into [min, max] (javap-proven, Compose 1.7.4), so a strip
 * item sized with fillMaxWidth/Height can never grow past
 * the viewport — the pinch then moves the state, the scroll
 * compensation and the cross offset, but the pages stay at
 * fit size forever (vc9 video, 2026-11-05: the "سون جهو"
 * text stayed exactly 1x through three pinches). SizeNode
 * with enforceIncoming = false (the required* family) uses
 * the target as-is, so the item really grows past the
 * viewport and the strip stays one continuous box.
 */
internal fun stripItemCrossPx(viewportCrossPx: Float, shrink: Float, scale: Float): Float {
    if (!viewportCrossPx.isFinite() || viewportCrossPx <= 0f) return 0f
    if (!scale.isFinite() || scale <= 0f) return 0f
    return viewportCrossPx * shrink.coerceIn(0f, 1f) * coerceZoomScale(scale)
}

/**
 * Paged fit-mode guard for very tall pages (long-strip manhwa
 * pages, ratio ~0.05): fit-height would scale the whole long
 * page into the viewport height, leaving an unreadable narrow
 * column (~12% of the width, user screenshot 2026-12-15 in
 * horizontal mode). Such pages fall back to fit-width, which
 * scrolls vertically inside the page. Normal manga pages
 * (ratio ~0.7) keep fit-height exactly as chosen. The cut is
 * half the viewport ratio: below it fit-height would leave
 * more than half the width empty.
 */
internal fun pagedFitMode(fitMode: String, pageRatio: Float, viewportRatio: Float): String {
    if (fitMode != "height") return fitMode
    if (!pageRatio.isFinite() || pageRatio <= 0f) return fitMode
    if (!viewportRatio.isFinite() || viewportRatio <= 0f) return fitMode
    return if (pageRatio < viewportRatio * 0.5f) "width" else fitMode
}

