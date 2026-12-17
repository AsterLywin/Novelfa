package com.novelfa.reader.reader

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Rect as AndroidRect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.novelfa.reader.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Crop-save ("ذخیره‌ی صفحه", professional form): a dedicated crop
 * canvas over the comic/PDF pages — initial 1:1 square (the avatar
 * trick), movable, independently resizable width/height via corner
 * and edge handles, dim outside, thirds grid — saving exactly the
 * framed region as ONE image, stitching page segments when the
 * frame spans 2–3 stacked webtoon/manhwa pages.
 *
 * Why its own canvas instead of an overlay on the live viewer: the
 * viewer layers zoom/pan/padding/crop/filters, so screen→page
 * mapping there drifts; here placements are known exactly, the
 * frame clamps strictly inside the image bounds, and the stitch
 * offsets are exact. Strip mode: the frame lives in screen
 * coordinates and the strip scrolls beneath it (drag outside the
 * frame), so a scene taller than the screen is reached by
 * scrolling, and small stacked pages can be spanned by growing
 * the frame. Paged mode: the current page (or dual spread) is
 * fit to the canvas and the frame stays inside it. While cropping
 * the viewer underneath receives no gestures at all (full-screen
 * dialog), so page-turn/zoom/tap-zones cannot conflict.
 */

// ---- Pure geometry (unit-tested) ----

/** Frame in canvas pixels. */
internal data class SaveCropRect(
    val left: Float, val top: Float, val right: Float, val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** One page's placement on the crop canvas, canvas pixels. */
internal data class PagePlacement(
    val page: Int,
    val left: Float, val top: Float, val width: Float, val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

internal enum class CropHandle { NW, N, NE, E, SE, S, SW, W, MOVE, NONE }

/** Clamp [r] strictly inside [bounds], keeping at least [minSize]. */
internal fun clampCropRect(
    r: SaveCropRect, bounds: SaveCropRect, minSize: Float
): SaveCropRect {
    val w = r.width.coerceIn(minSize, max(minSize, bounds.width))
    val h = r.height.coerceIn(minSize, max(minSize, bounds.height))
    val l = r.left.coerceIn(bounds.left, max(bounds.left, bounds.right - w))
    val t = r.top.coerceIn(bounds.top, max(bounds.top, bounds.bottom - h))
    return SaveCropRect(l, t, l + w, t + h)
}

internal fun moveCropRect(
    r: SaveCropRect, dx: Float, dy: Float, bounds: SaveCropRect, minSize: Float
): SaveCropRect = clampCropRect(
    SaveCropRect(r.left + dx, r.top + dy, r.right + dx, r.bottom + dy),
    bounds, minSize
)

/** Resize by dragging [handle]; the opposite edge stays anchored. */
internal fun resizeCropRect(
    r: SaveCropRect, handle: CropHandle, dx: Float, dy: Float,
    bounds: SaveCropRect, minSize: Float
): SaveCropRect {
    var l = r.left; var t = r.top; var ri = r.right; var b = r.bottom
    when (handle) {
        CropHandle.NW -> { l += dx; t += dy }
        CropHandle.N -> t += dy
        CropHandle.NE -> { ri += dx; t += dy }
        CropHandle.E -> ri += dx
        CropHandle.SE -> { ri += dx; b += dy }
        CropHandle.S -> b += dy
        CropHandle.SW -> { l += dx; b += dy }
        CropHandle.W -> l += dx
        else -> return r
    }
    // Anchor rule: never cross the opposite edge minus minSize.
    if (handle == CropHandle.NW || handle == CropHandle.W ||
        handle == CropHandle.SW
    ) l = min(l, r.right - minSize)
    if (handle == CropHandle.NE || handle == CropHandle.E ||
        handle == CropHandle.SE
    ) ri = max(ri, r.left + minSize)
    if (handle == CropHandle.NW || handle == CropHandle.N ||
        handle == CropHandle.NE
    ) t = min(t, r.bottom - minSize)
    if (handle == CropHandle.SW || handle == CropHandle.S ||
        handle == CropHandle.SE
    ) b = max(b, r.top + minSize)
    return clampCropRect(SaveCropRect(l, t, ri, b), bounds, minSize)
}

/** Initial 1:1 square centred in [bounds] (avatar-crop trick). */
internal fun initialSquareCrop(bounds: SaveCropRect): SaveCropRect {
    val side = min(bounds.width, bounds.height) * 0.72f
    val cx = (bounds.left + bounds.right) / 2f
    val cy = (bounds.top + bounds.bottom) / 2f
    return SaveCropRect(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2)
}

/** Hit-test handles first (large touch zones), then interior. */
internal fun cropHandleAt(
    r: SaveCropRect, x: Float, y: Float, touch: Float
): CropHandle {
    val cx = (r.left + r.right) / 2f
    val cy = (r.top + r.bottom) / 2f
    val pts = listOf(
        CropHandle.NW to (r.left to r.top),
        CropHandle.NE to (r.right to r.top),
        CropHandle.SE to (r.right to r.bottom),
        CropHandle.SW to (r.left to r.bottom),
        CropHandle.N to (cx to r.top),
        CropHandle.S to (cx to r.bottom),
        CropHandle.W to (r.left to cy),
        CropHandle.E to (r.right to cy)
    )
    for ((h, p) in pts) {
        if (kotlin.math.abs(x - p.first) <= touch &&
            kotlin.math.abs(y - p.second) <= touch
        ) return h
    }
    return if (x in r.left..r.right && y in r.top..r.bottom) {
        CropHandle.MOVE
    } else CropHandle.NONE
}

/**
 * One stitched segment: [page], source fractions of that page, and
 * destination offset/size as fractions of the output image. Gaps
 * between pages are simply uncovered output (background-filled).
 */
internal data class CropSegment(
    val page: Int,
    val srcLeft: Float, val srcTop: Float,
    val srcRight: Float, val srcBottom: Float,
    val dstLeft: Float, val dstTop: Float,
    val dstRight: Float, val dstBottom: Float
)

internal fun cropSegments(
    frame: SaveCropRect, placements: List<PagePlacement>
): List<CropSegment> {
    if (frame.width <= 0f || frame.height <= 0f) return emptyList()
    return placements.mapNotNull { p ->
        val l = max(frame.left, p.left)
        val t = max(frame.top, p.top)
        val r = min(frame.right, p.right)
        val b = min(frame.bottom, p.bottom)
        if (r <= l || b <= t || p.width <= 0f || p.height <= 0f) {
            null
        } else CropSegment(
            page = p.page,
            srcLeft = (l - p.left) / p.width,
            srcTop = (t - p.top) / p.height,
            srcRight = (r - p.left) / p.width,
            srcBottom = (b - p.top) / p.height,
            dstLeft = (l - frame.left) / frame.width,
            dstTop = (t - frame.top) / frame.height,
            dstRight = (r - frame.left) / frame.width,
            dstBottom = (b - frame.top) / frame.height
        )
    }
}

/**
 * Output pixel size for a frame displayed at [displayWidthPx] whose
 * pages' native width is [nativeWidthPx] (0 = unknown, PDF):
 * source resolution, capped (width 2400, height 16000, ~28MP) so a
 * multi-page stitch cannot OOM.
 */
internal fun cropOutputSize(
    frame: SaveCropRect, displayWidthPx: Float, nativeWidthPx: Int
): IntSize {
    var scale = if (nativeWidthPx > 0 && displayWidthPx > 0f) {
        nativeWidthPx / displayWidthPx
    } else 2f
    scale = min(scale, 2400f / max(1f, frame.width))
    scale = min(scale, 16000f / max(1f, frame.height))
    val px = frame.width * scale * frame.height * scale
    if (px > 28_000_000f) scale *= kotlin.math.sqrt(28_000_000f / px)
    return IntSize(
        max(1, (frame.width * scale).roundToInt()),
        max(1, (frame.height * scale).roundToInt())
    )
}

// ---- UI ----

@Composable
internal fun CropSaveDialog(
    source: NativePageSource,
    pageCount: Int,
    startPage: Int,
    isPaged: Boolean,
    spreadPages: List<Int>,
    gapDp: Int,
    background: Color,
    bookTitle: String,
    onCancel: () -> Unit,
    onSaveFullPage: () -> Unit,
    onSaved: (String) -> Unit,
    onFailed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember { mutableStateOf<SaveCropRect?>(null) }
    var placements by remember { mutableStateOf<List<PagePlacement>>(emptyList()) }
    var saving by remember { mutableStateOf(false) }
    val bitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    // Pages with a load already in flight: the strip layout
    // callback asks for its visible pages on every layout
    // change, and without this guard each ask decoded the
    // same page again and overwrote (leaked) the last bitmap.
    val loadingPages = remember { mutableSetOf<Int>() }
    // Pages currently placed on the canvas. Bitmaps outside
    // this set are evicted and recycled: the map used to keep
    // every page ever scrolled past at full decode size for
    // the dialog's whole life. The save path re-renders its
    // segments from the source, so eviction costs nothing.
    var retainedPages by remember { mutableStateOf<Set<Int>>(emptySet()) }
    fun retainPages(pages: Set<Int>) {
        // Keep a two-page margin around the canvas so a short
        // scroll back does not reload (and height-jump) a page
        // that was just on screen.
        val keep = pages.flatMap { it - 2..it + 2 }.toSet()
        retainedPages = keep
        val evict = bitmaps.keys.filter { it !in keep }
        for (page in evict) {
            bitmaps.remove(page)?.let {
                if (!it.isRecycled) it.recycle()
            }
        }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = startPage.coerceIn(0, max(0, pageCount - 1))
    )

    fun loadPage(page: Int, widthPx: Int) {
        if (page !in 0 until pageCount || bitmaps.containsKey(page) ||
            page in loadingPages
        ) {
            return
        }
        loadingPages.add(page)
        scope.launch {
            var decoded: Bitmap? = null
            var handedOff = false
            try {
                decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        source.renderPage(page, max(1, widthPx))
                    }.getOrNull().also { decoded = it }
                }
                val bmp = decoded
                if (bmp != null) {
                    if (retainedPages.isEmpty() || page in retainedPages) {
                        bitmaps[page] = bmp
                    } else {
                        // Scrolled away while decoding: do not
                        // retain a page nobody is looking at.
                        bmp.recycle()
                    }
                }
                handedOff = true
            } catch (e: CancellationException) {
                if (!handedOff) decoded?.recycle()
                throw e
            } finally {
                loadingPages.remove(page)
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            bitmaps.values.forEach { runCatching { it.recycle() } }
            bitmaps.clear()
        }
    }
    BackHandler { if (!saving) onCancel() }

    val bounds: SaveCropRect? = placements.takeIf { it.isNotEmpty() }?.let { ps ->
        SaveCropRect(
            ps.minOf { it.left }, ps.minOf { it.top },
            ps.maxOf { it.right }, ps.maxOf { it.bottom }
        )
    }
    // Frame appears once placements are known: 1:1 centred square,
    // clamped inside the image bounds.
    LaunchedEffect(bounds, canvasSize) {
        val b = bounds ?: return@LaunchedEffect
        if (frame == null && canvasSize.width > 0) {
            val visible = SaveCropRect(
                b.left, max(b.top, 0f), b.right,
                min(b.bottom, canvasSize.height.toFloat())
            )
            frame = initialSquareCrop(visible)
        }
    }

    fun save() {
        val f = frame ?: return
        val segs = cropSegments(f, placements)
        if (segs.isEmpty() || saving) return
        saving = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayW = placements.firstOrNull()?.width ?: f.width
                    val nativeW = segs.maxOfOrNull { s ->
                        source.nativePageSize(s.page)?.first ?: 0
                    } ?: 0
                    val out = cropOutputSize(f, displayW, nativeW)
                    val output = Bitmap.createBitmap(
                        out.width, out.height, Bitmap.Config.ARGB_8888
                    )
                    try {
                        val canvas = AndroidCanvas(output)
                        canvas.drawColor(background.toArgb())
                        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                        for (s in segs) {
                            val targetW = max(
                                1,
                                (displayW * out.width / max(1f, f.width))
                                    .roundToInt()
                            )
                            val bmp = source.renderPage(s.page, targetW)
                            try {
                                val src = AndroidRect(
                                    (s.srcLeft * bmp.width).roundToInt()
                                        .coerceIn(0, bmp.width - 1),
                                    (s.srcTop * bmp.height).roundToInt()
                                        .coerceIn(0, bmp.height - 1),
                                    (s.srcRight * bmp.width).roundToInt()
                                        .coerceIn(1, bmp.width),
                                    (s.srcBottom * bmp.height).roundToInt()
                                        .coerceIn(1, bmp.height)
                                )
                                val dst = AndroidRect(
                                    (s.dstLeft * out.width).roundToInt(),
                                    (s.dstTop * out.height).roundToInt(),
                                    (s.dstRight * out.width).roundToInt(),
                                    (s.dstBottom * out.height).roundToInt()
                                )
                                canvas.drawBitmap(bmp, src, dst, paint)
                            } finally {
                                bmp.recycle()
                            }
                        }
                        val first = segs.minOf { it.page } + 1
                        val last = segs.maxOf { it.page } + 1
                        val name = if (first == last) {
                            "$bookTitle p$first crop.png"
                        } else {
                            "$bookTitle p$first-$last crop.png"
                        }.replace('/', '-').replace('\\', '-')
                        // Streamed PNG straight to the gallery:
                        // the output bitmap (up to ~28MP) no
                        // longer sits beside two full PNG byte
                        // copies (stream buffer + toByteArray).
                        ImageSaver.saveBitmapToGallery(
                            context, name, output
                        ).getOrThrow()
                    } finally {
                        output.recycle()
                    }
                }
            }
            saving = false
            result.onSuccess(onSaved).onFailure { onFailed() }
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize()) {
                Text(
                    stringResource(R.string.comic_crop_save_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .background(background)
                        .onSizeChanged { canvasSize = it }
                ) {
                    if (isPaged) {
                        PagedCropCanvas(
                            pages = spreadPages,
                            bitmaps = bitmaps,
                            canvasSize = canvasSize,
                            onNeedPage = { loadPage(it, canvasSize.width) },
                            onPlacements = {
                                placements = it
                                retainPages(it.map { p -> p.page }.toSet())
                            }
                        )
                    } else {
                        StripCropCanvas(
                            pageCount = pageCount,
                            listState = listState,
                            bitmaps = bitmaps,
                            gapDp = gapDp,
                            canvasWidth = canvasSize.width,
                            onNeedPage = { loadPage(it, canvasSize.width) },
                            onPlacements = {
                                placements = it
                                retainPages(it.map { p -> p.page }.toSet())
                            }
                        )
                    }
                    val f = frame
                    val b = bounds
                    if (f != null && b != null) {
                        CropFrameOverlay(
                            frame = f,
                            onFrame = { frame = it },
                            bounds = b,
                            onScrollStrip = if (isPaged) null else { dy ->
                                scope.launch { listState.scrollBy(dy) }
                            }
                        )
                    }
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onCancel, enabled = !saving) {
                        Text(stringResource(R.string.cancel))
                    }
                    TextButton(onClick = onSaveFullPage, enabled = !saving) {
                        Text(stringResource(R.string.comic_crop_save_full))
                    }
                    Button(onClick = { save() }, enabled = !saving && frame != null) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
        }
    }
}

@Composable
private fun StripCropCanvas(
    pageCount: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    bitmaps: Map<Int, Bitmap>,
    gapDp: Int,
    canvasWidth: Int,
    onNeedPage: (Int) -> Unit,
    onPlacements: (List<PagePlacement>) -> Unit
) {
    // Placements from the live layout: exact item offsets/sizes.
    LaunchedEffect(listState, canvasWidth) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo }
            .collect { items ->
                onPlacements(items.map { item ->
                    PagePlacement(
                        page = item.index,
                        left = 0f,
                        top = item.offset.toFloat(),
                        width = canvasWidth.toFloat(),
                        height = item.size.toFloat()
                    )
                })
                items.forEach { onNeedPage(it.index) }
            }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(gapDp.dp),
        userScrollEnabled = false
    ) {
        items(pageCount, key = { it }) { page ->
            val bmp = bitmaps[page]
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                        .aspectRatio(bmp.width.toFloat() / bmp.height)
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .aspectRatio(0.7f)
                        .background(Color.DarkGray),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            }
        }
    }
}

@Composable
private fun PagedCropCanvas(
    pages: List<Int>,
    bitmaps: Map<Int, Bitmap>,
    canvasSize: IntSize,
    onNeedPage: (Int) -> Unit,
    onPlacements: (List<PagePlacement>) -> Unit
) {
    LaunchedEffect(pages, canvasSize) {
        pages.forEach(onNeedPage)
    }
    val ready = pages.mapNotNull { p -> bitmaps[p]?.let { p to it } }
    if (ready.size < pages.size || canvasSize.width == 0) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    // Fit the page/spread into the canvas, centred; placements are
    // computed from the same fit so the frame maps exactly.
    val aspects = ready.map { it.second.width.toFloat() / it.second.height }
    val totalAspect = aspects.sum()
    var w = canvasSize.width.toFloat()
    var h = w / totalAspect
    if (h > canvasSize.height) {
        h = canvasSize.height.toFloat()
        w = h * totalAspect
    }
    val startX = (canvasSize.width - w) / 2f
    val startY = (canvasSize.height - h) / 2f
    val ps = mutableListOf<PagePlacement>()
    var x = startX
    ready.forEachIndexed { i, (page, _) ->
        val pw = h * aspects[i]
        ps += PagePlacement(page, x, startY, pw, h)
        x += pw
    }
    LaunchedEffect(ps) { onPlacements(ps) }
    val density = LocalDensity.current
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ready.forEachIndexed { i, (_, bmp) ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .width(with(density) { ps[i].width.toDp() })
                    .height(with(density) { ps[i].height.toDp() })
            )
        }
    }
}

@Composable
private fun CropFrameOverlay(
    frame: SaveCropRect,
    onFrame: (SaveCropRect) -> Unit,
    bounds: SaveCropRect,
    onScrollStrip: ((Float) -> Unit)?
) {
    val density = LocalDensity.current
    val primary = MaterialTheme.colorScheme.primary
    var liveFrame by remember { mutableStateOf(frame) }
    LaunchedEffect(frame) { liveFrame = frame }
    Box(
        modifier = Modifier.fillMaxSize().pointerInput(bounds) {
            val touch = with(density) { 28.dp.toPx() }
            val minSize = with(density) { 56.dp.toPx() }
            awaitPointerEventScope {
                while (true) {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var handle = cropHandleAt(
                        liveFrame, down.position.x, down.position.y, touch
                    )
                    var active = true
                    while (active) {
                        val ev = awaitPointerEvent()
                        val change = ev.changes.firstOrNull() ?: break
                        if (!change.pressed) {
                            active = false
                            break
                        }
                        val delta = change.positionChange()
                        if (delta != Offset.Zero) {
                            when (handle) {
                                CropHandle.MOVE -> {
                                    liveFrame = moveCropRect(
                                        liveFrame, delta.x, delta.y,
                                        bounds, minSize
                                    )
                                    onFrame(liveFrame)
                                    change.consume()
                                }
                                CropHandle.NONE -> {
                                    // Outside the frame: strip scrolls
                                    // beneath it; paged does nothing.
                                    onScrollStrip?.invoke(-delta.y)
                                    if (onScrollStrip != null) change.consume()
                                }
                                else -> {
                                    liveFrame = resizeCropRect(
                                        liveFrame, handle, delta.x, delta.y,
                                        bounds, minSize
                                    )
                                    onFrame(liveFrame)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val f = liveFrame
            val dim = Color.Black.copy(alpha = 0.55f)
            // Dim outside: four strips.
            drawRect(dim, Offset(0f, 0f), Size(size.width, max(0f, f.top)))
            drawRect(
                dim, Offset(0f, f.bottom),
                Size(size.width, max(0f, size.height - f.bottom))
            )
            drawRect(dim, Offset(0f, f.top), Size(max(0f, f.left), f.height))
            drawRect(
                dim, Offset(f.right, f.top),
                Size(max(0f, size.width - f.right), f.height)
            )
            // Thirds grid.
            val grid = Color.White.copy(alpha = 0.45f)
            for (i in 1..2) {
                val gx = f.left + f.width * i / 3f
                val gy = f.top + f.height * i / 3f
                drawLine(grid, Offset(gx, f.top), Offset(gx, f.bottom), 1.5f)
                drawLine(grid, Offset(f.left, gy), Offset(f.right, gy), 1.5f)
            }
            // Border.
            drawRect(
                primary, Offset(f.left, f.top), Size(f.width, f.height),
                style = androidx.compose.ui.graphics.drawscope.Stroke(3f)
            )
            // Corner L-handles + edge pills.
            val arm = 34f
            val stroke = 7f
            val corners = listOf(
                Triple(f.left, f.top, 1f to 1f),
                Triple(f.right, f.top, -1f to 1f),
                Triple(f.right, f.bottom, -1f to -1f),
                Triple(f.left, f.bottom, 1f to -1f)
            )
            for ((cx, cy, dir) in corners) {
                drawLine(
                    primary, Offset(cx, cy),
                    Offset(cx + arm * dir.first, cy), stroke
                )
                drawLine(
                    primary, Offset(cx, cy),
                    Offset(cx, cy + arm * dir.second), stroke
                )
            }
            val midX = (f.left + f.right) / 2f
            val midY = (f.top + f.bottom) / 2f
            for ((cx, cy) in listOf(
                midX to f.top, midX to f.bottom,
                f.left to midY, f.right to midY
            )) {
                drawCircle(primary, 9f, Offset(cx, cy))
                drawCircle(Color.White, 4f, Offset(cx, cy))
            }
        }
        // Live size chip.
        val wDp = with(density) { liveFrame.width.toDp().value.roundToInt() }
        val hDp = with(density) { liveFrame.height.toDp().value.roundToInt() }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = 0.65f),
            modifier = Modifier.align(Alignment.TopCenter)
                .padding(top = 8.dp)
        ) {
            Text(
                "$wDp × $hDp",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(0.dp))
    }
}
