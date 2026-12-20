package com.novelfa.reader.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import kotlin.math.abs

/**
 * PDF text interaction (2026-12-17, both phases): the page-text
 * sheet and direct on-page selection, both on the existing
 * PDFium text bridge ([PdfiumText] via [PdfTextSearcher]) — the
 * same engine PDF search already uses, so no new native code
 * and no new library. The pure range/word/fraction math lives
 * here and is unit-tested (PdfTextSelectionTest); the viewer
 * owns the state and the copy/quote/quote-card actions.
 */

/** One page's extracted text plus its size in PDF points. */
internal data class PdfPageText(
    val page: Int,
    val text: String,
    val pageWidth: Float,
    val pageHeight: Float
)

/**
 * A direct on-page selection: [start]..[end] char indices into
 * the page text, end exclusive — the same offsets a saved
 * quote carries (chapter = page). Always normalized
 * (start < end) by construction through the helpers below.
 */
internal data class PdfSelection(val page: Int, val start: Int, val end: Int) {
    val isEmpty: Boolean get() = end <= start
}

/** Which selection edge a handle drag moves. */
internal enum class PdfSelectionEdge { START, END }

/**
 * The word around [index] as start to end-exclusive, or the
 * single char when [index] sits on whitespace/punctuation —
 * a long-press always selects something visible. Word chars
 * are letters/digits (Persian included via [Char.isLetterOrDigit]).
 */
internal fun pdfWordRange(text: String, index: Int): Pair<Int, Int> {
    if (text.isEmpty()) return 0 to 0
    val i = index.coerceIn(0, text.length - 1)
    if (!text[i].isLetterOrDigit()) return i to i + 1
    var start = i
    while (start > 0 && text[start - 1].isLetterOrDigit()) start--
    var end = i + 1
    while (end < text.length && text[end].isLetterOrDigit()) end++
    return start to end
}

/**
 * Selection grown from the long-pressed word ([anchorStart]..
 * [anchorEnd]) to the char under the dragging finger: the word
 * stays inside the range whichever way the finger moves.
 */
internal fun pdfSelectionFromAnchor(
    page: Int,
    anchorStart: Int,
    anchorEnd: Int,
    focusChar: Int,
    textLength: Int
): PdfSelection {
    val start = minOf(anchorStart, focusChar).coerceIn(0, textLength)
    val end = maxOf(anchorEnd, focusChar + 1).coerceIn(0, textLength)
    return PdfSelection(page, start, maxOf(end, start))
}

/** Selection with one edge moved to [charIndex] (handle drag). */
internal fun pdfSelectionWithEdge(
    selection: PdfSelection,
    edge: PdfSelectionEdge,
    charIndex: Int,
    textLength: Int
): PdfSelection {
    val c = charIndex.coerceIn(0, (textLength - 1).coerceAtLeast(0))
    return when (edge) {
        // Start edge sits ON its char; never crosses the end.
        PdfSelectionEdge.START ->
            selection.copy(start = minOf(c, (selection.end - 1).coerceAtLeast(0)))
        // End edge is exclusive: the char under the finger is in.
        PdfSelectionEdge.END ->
            selection.copy(end = maxOf(c + 1, selection.start + 1)
                .coerceAtMost(textLength))
    }
}

/** The selected substring, clamped to the text. */
internal fun pdfSelectionText(text: String, selection: PdfSelection): String {
    val start = selection.start.coerceIn(0, text.length)
    val end = selection.end.coerceIn(start, text.length)
    return text.substring(start, end)
}

/**
 * A PDFium rect (points, y-up) as page fractions (0..1, y-down)
 * — the space the selection overlay draws in, so it tracks the
 * page box at any zoom without knowing bitmap pixels.
 */
internal fun pdfRectToFractions(
    rect: PdfiumText.MappedRect,
    pageWidth: Float,
    pageHeight: Float
): PdfiumText.MappedRect {
    if (pageWidth <= 0f || pageHeight <= 0f) {
        return PdfiumText.MappedRect(0f, 0f, 0f, 0f)
    }
    val mapped = PdfiumText.mapRectToBitmap(
        rect.left, rect.top, rect.right, rect.bottom,
        pageWidth, pageHeight, 1000, 1000
    )
    return PdfiumText.MappedRect(
        mapped.left / 1000f, mapped.top / 1000f,
        mapped.right / 1000f, mapped.bottom / 1000f
    )
}

/**
 * Highlight + handles for the active selection, drawn inside
 * the page item's zoom transform (the caller places this over
 * the page image), so pinch/pan carry it with the text.
 * [rects] are page fractions; handles sit at the first rect's
 * start and the last rect's end. No pointer input here — the
 * gesture layer below owns touches.
 */
@Composable
internal fun PdfSelectionHighlight(
    rects: List<PdfiumText.MappedRect>,
    modifier: Modifier = Modifier
) {
    if (rects.isEmpty()) return
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        for (r in rects) {
            drawRect(
                color = color.copy(alpha = 0.35f),
                topLeft = Offset(r.left * size.width, r.top * size.height),
                size = Size(
                    (r.right - r.left) * size.width,
                    (r.bottom - r.top) * size.height
                )
            )
        }
        val handleR = 9f
        val first = rects.first()
        val last = rects.last()
        // Start handle: stem up from the first rect's start,
        // knob above it (the Android text-selection shape).
        val sx = first.left * size.width
        val sy = first.top * size.height
        drawLine(color, Offset(sx, sy), Offset(sx, sy - handleR * 1.6f), 3f)
        drawCircle(color, handleR, Offset(sx, sy - handleR * 1.6f))
        val ex = last.right * size.width
        val ey = last.bottom * size.height
        drawLine(color, Offset(ex, ey), Offset(ex, ey + handleR * 1.6f), 3f)
        drawCircle(color, handleR, Offset(ex, ey + handleR * 1.6f))
    }
}

/**
 * Gesture layer for direct selection, sized exactly like the
 * page image inside its zoom transform, so positions arrive
 * as page fractions at any zoom. Initial pass, like the page
 * item's own long-tap observer: it never starves the zoom
 * container unless a selection is actually starting/active,
 * and then it consumes every move so pinch/pan/page-turn/
 * tap-zones stay locked (the container's gesturesLocked flag
 * is the second lock).
 *
 * No selection yet: a still press past [LONG_PRESS_MS] asks
 * [onLongPress] (suspend — the native char lookup runs on IO);
 * only a true answer (text under the finger) starts tracking
 * the drag, throttled so the native bridge is never called
 * per frame — only when the finger moved enough or enough
 * time passed, and the viewer re-queries rects only when the
 * range actually changed. A press on empty page area falls
 * through untouched, so the long-tap action / tap zones keep
 * working there.
 *
 * Selection active on this page: every gesture is consumed.
 * A drag moves the nearer edge ([onEdgeDrag]); a short tap
 * clears ([onTapClear]).
 */
@Composable
internal fun PdfSelectionGestureLayer(
    enabled: Boolean,
    selectionActive: Boolean,
    startHandle: Offset?,
    endHandle: Offset?,
    onLongPress: suspend (Float, Float) -> Boolean,
    onDragExtend: suspend (Float, Float) -> Unit,
    onEdgeDrag: suspend (PdfSelectionEdge, Float, Float) -> Unit,
    onTapClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!enabled && !selectionActive) return
    // awaitPointerEventScope is a RESTRICTED scope: suspend
    // callbacks cannot be invoked inside it. They run on this
    // scope instead; the long-press result is polled back
    // through an atomic holder between pointer events.
    val scope = rememberCoroutineScope()
    Box(
        modifier = modifier.pointerInput(selectionActive, startHandle, endHandle) {
            val slop = viewConfiguration.touchSlop
            awaitPointerEventScope {
                while (true) {
                    // Wait for a fresh single-finger down.
                    var downPos: Offset? = null
                    var downMs = 0L
                    while (downPos == null) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size == 1) {
                            downPos = pressed[0].position
                            downMs = pressed[0].uptimeMillis
                        } else if (pressed.size >= 2) {
                            if (selectionActive) {
                                pressed.forEach { it.consume() }
                            }
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (selectionActive) {
                                    e.changes.forEach { it.consume() }
                                }
                                if (e.changes.none { it.pressed }) break
                            }
                        }
                    }
                    val down: Offset = downPos!!
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    fun frac(p: Offset) =
                        (p.x / w).coerceIn(0f, 1f) to (p.y / h).coerceIn(0f, 1f)

                    if (selectionActive) {
                        // Locked mode: consume everything; a
                        // drag moves the nearer edge, a tap
                        // clears. Edge choice is by handle
                        // distance at the down point, falling
                        // back to the page half.
                        val edge = when {
                            startHandle != null && endHandle != null -> {
                                val ds = (down - Offset(
                                    startHandle.x * w, startHandle.y * h
                                )).getDistance()
                                val de = (down - Offset(
                                    endHandle.x * w, endHandle.y * h
                                )).getDistance()
                                if (ds <= de) PdfSelectionEdge.START
                                else PdfSelectionEdge.END
                            }
                            down.y < h / 2f -> PdfSelectionEdge.START
                            else -> PdfSelectionEdge.END
                        }
                        var moved = false
                        var lastQueryMs = 0L
                        var lastQueryPos = down
                        var lastPos = down
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            val pos = pressed[0].position
                            lastPos = pos
                            if ((pos - down).getDistance() > slop) moved = true
                            if (moved && shouldQuery(pos, lastQueryPos,
                                    pressed[0].uptimeMillis, lastQueryMs)
                            ) {
                                lastQueryMs = pressed[0].uptimeMillis
                                lastQueryPos = pos
                                val (fx, fy) = frac(pos)
                                scope.launch { onEdgeDrag(edge, fx, fy) }
                            }
                        }
                        if (!moved) {
                            onTapClear()
                        } else if (lastPos != lastQueryPos) {
                            // Final flush: the throttle may have
                            // skipped the release position, and
                            // the selection must end exactly
                            // where the finger lifted.
                            val (fx, fy) = frac(lastPos)
                            scope.launch { onEdgeDrag(edge, fx, fy) }
                        }
                        continue
                    }

                    // No selection: watch for a still long press.
                    var cancelled = false
                    var released = false
                    val timedOut = withTimeoutOrNull(LONG_PRESS_MS) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                released = true
                                break
                            }
                            if (pressed.size >= 2 ||
                                (pressed[0].position - down).getDistance() > slop
                            ) {
                                cancelled = true
                                break
                            }
                        }
                    } == null
                    if (!timedOut || cancelled || released) {
                        if (!released) {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.none { it.pressed }) break
                            }
                        }
                        continue
                    }
                    val (dfx, dfy) = frac(down)
                    val startedRef = AtomicReference<Boolean?>(null)
                    scope.launch {
                        startedRef.set(
                            runCatching { onLongPress(dfx, dfy) }
                                .getOrDefault(false)
                        )
                    }
                    var started: Boolean? = null
                    while (started == null) {
                        started = startedRef.get()
                        if (started != null) break
                        // Poll between events; moves during the
                        // lookup are consumed so the page does
                        // not slide under the anchoring finger.
                        withTimeoutOrNull(16L) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                        }
                    }
                    if (started != true) {
                        // Empty page area: fall through — the
                        // long-tap action and tap zones keep
                        // this gesture, exactly as before.
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.none { it.pressed }) break
                        }
                        continue
                    }
                    // Selection started under the finger: track
                    // the drag, consuming every move so the
                    // pager/list/zoom never see it.
                    var lastQueryMs = 0L
                    var lastQueryPos = down
                    var lastPos = down
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        val pos = pressed[0].position
                        lastPos = pos
                        if (shouldQuery(pos, lastQueryPos,
                                pressed[0].uptimeMillis, lastQueryMs)
                        ) {
                            lastQueryMs = pressed[0].uptimeMillis
                            lastQueryPos = pos
                            val (fx, fy) = frac(pos)
                            scope.launch { onDragExtend(fx, fy) }
                        }
                    }
                    if (lastPos != lastQueryPos) {
                        val (fx, fy) = frac(lastPos)
                        scope.launch { onDragExtend(fx, fy) }
                    }
                }
            }
        }
    )
}

/**
 * Native-lookup throttle: at most one lookup per 32ms, and
 * only when the finger moved enough or waited enough. The
 * old rule (moved >6px OR 80ms) fired on nearly every move
 * event of a fast drag — each one a native char lookup plus
 * a highlight-rect query queued behind the last. The viewer
 * additionally drops stale queued positions (latest-only),
 * and the gesture layer flushes the exact release position,
 * so throttling here never loses the final selection.
 */
private fun shouldQuery(
    pos: Offset,
    lastPos: Offset,
    nowMs: Long,
    lastMs: Long
): Boolean =
    nowMs - lastMs >= 32L &&
        (abs(pos.x - lastPos.x) > 6f || abs(pos.y - lastPos.y) > 6f ||
            nowMs - lastMs >= 80L)

/**
 * Shorter than the system long-press timeout on purpose: on
 * text, selection must win over the viewer's long-tap action
 * (bookmark/overview/settings), whose observer fires at the
 * system timeout; on empty area this layer answers false and
 * that action still fires right after.
 */
private const val LONG_PRESS_MS = 350L

/** Floating Copy / Quote / Quote-card menu for a selection. */
@Composable
internal fun PdfSelectionMenu(
    onCopy: () -> Unit,
    onQuote: () -> Unit,
    onQuoteCard: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .shadow(8.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                shape
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onCopy) {
            Text(stringResource(R.string.copy_link))
        }
        TextButton(onClick = onQuote) {
            Text(stringResource(R.string.selection_quote))
        }
        TextButton(onClick = onQuoteCard) {
            Text(stringResource(R.string.selection_quote_card))
        }
        TextButton(onClick = onClose) {
            Text(stringResource(R.string.close))
        }
    }
}

/**
 * Phase 1: the page's text in a sheet, selectable with the
 * standard Android handles (a read-only text field, so the
 * selection range is readable for Quote). Copy/Quote/Card act
 * on the selected part, or the whole page when nothing is
 * selected. A scanned page (no text layer) shows the empty
 * state — never a crash, never a fake blank sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PdfPageTextSheet(
    page: Int,
    text: String?,
    loading: Boolean,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onQuote: (Int, Int, String) -> Unit,
    onQuoteCard: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.pdf_page_text_title, page + 1),
                style = MaterialTheme.typography.titleMedium
            )
            when {
                loading -> Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
                text.isNullOrBlank() -> Text(
                    text = stringResource(R.string.pdf_page_text_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
                else -> {
                    var field by remember(text) {
                        mutableStateOf(TextFieldValue(text))
                    }
                    val sel = field.selection
                    val hasSelection = !sel.collapsed &&
                        sel.start in 0..text.length &&
                        sel.end in sel.start..text.length
                    val actionText = if (hasSelection) {
                        text.substring(sel.start, sel.end)
                    } else {
                        text
                    }
                    val actionStart = if (hasSelection) sel.start else 0
                    val actionEnd = if (hasSelection) sel.end else text.length
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant
                                    .copy(alpha = 0.5f)
                            )
                            .padding(14.dp)
                    ) {
                        BasicTextField(
                            value = field,
                            onValueChange = { field = it },
                            readOnly = true,
                            textStyle = MaterialTheme.typography.bodyMedium
                                .copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(
                                MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onCopy(actionText) },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.copy_link)) }
                        OutlinedButton(
                            onClick = {
                                onQuote(actionStart, actionEnd, actionText)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.selection_quote)) }
                        OutlinedButton(
                            onClick = { onQuoteCard(actionText) },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.selection_quote_card)) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
