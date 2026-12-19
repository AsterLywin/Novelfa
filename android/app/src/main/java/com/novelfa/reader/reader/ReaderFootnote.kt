package com.novelfa.reader.reader

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.Html
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.view.ViewTreeObserver
import com.novelfa.reader.R
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.FontStore
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.ReaderExtrasStore
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.readerUiModeOf
import com.novelfa.reader.domain.perfProfileOf
import com.novelfa.reader.domain.particlesAllowed
import com.novelfa.reader.domain.ReaderUiMode
import com.novelfa.reader.domain.rememberPersianUi
import com.novelfa.reader.data.TextBookmark
import com.novelfa.reader.data.TextHighlight
import com.novelfa.reader.data.TextQuote
import com.novelfa.reader.data.sha256OfFile
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.PdfImageBook
import com.novelfa.reader.parser.engine.ArchiveCandidate
import com.novelfa.reader.parser.engine.ZipEngine
import com.novelfa.reader.parser.engine.ZipKind
import com.novelfa.reader.settings.SupportDialog
import com.novelfa.reader.settings.SupportTracker
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.theme.ContrastIcon
import com.novelfa.reader.theme.Themes
import com.novelfa.reader.theme.hexToColor
import com.novelfa.reader.theme.ThemePreviewCard
import kotlin.math.roundToInt
import com.novelfa.reader.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import androidx.compose.material3.rememberDrawerState
import coil.compose.AsyncImage
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.theme.ParticleLayer
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.ReadingStats
import com.novelfa.reader.domain.XpContentKeyResolver
import com.novelfa.reader.domain.XpStore
import com.novelfa.reader.theme.characterPages


@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FootnoteBubble(
    note: FootnotePopup,
    tap: Offset,
    areaSize: IntSize,
    bubbleSize: IntSize,
    onBubbleSize: (IntSize) -> Unit,
    scale: Float,
    linkColor: Color,
    fontSizeSp: Int,
    lineHeight: Float,
    onOpen: () -> Unit,
    onNoteLink: (String, String) -> Unit,
    onCopy: () -> Unit
) {
    val density = LocalDensity.current
    // Novelfa's UI, not Moon's yellow: the elevated surface tier
    // (dialogs/cards) + onSurface text, following the reader theme.
    val bubbleColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val bubbleTextColor = MaterialTheme.colorScheme.onSurface
    val hasLink = remember(note.html) {
        Regex("<a\\b", RegexOption.IGNORE_CASE).containsMatchIn(note.html)
    }
    // Geometry in px (Moon's PopupNoteLay.show / onPreDraw).
    val gapPx = with(density) { 14.dp.toPx() }
    val arrowWPx = with(density) { 12.dp.toPx() }
    val minArrowPx = with(density) { 36.dp.toPx() }
    val tapPx = with(density) { Offset(tap.x.dp.toPx(), tap.y.dp.toPx()) }
    val isLandscape = areaSize.width > areaSize.height
    val below = tapPx.y < areaSize.height * (if (isLandscape) 0.50f else 0.38f)
    val leftPx = if (bubbleSize.width >= areaSize.width || areaSize.width <= 0) 0
    else (tapPx.x - bubbleSize.width / 2f).toInt().coerceIn(0, areaSize.width - bubbleSize.width)
    val topPx = if (below) (tapPx.y + gapPx).toInt()
    else (tapPx.y - gapPx - bubbleSize.height).toInt()
    val topClamped = if (areaSize.height <= 0) topPx
    else topPx.coerceIn(0, (areaSize.height - bubbleSize.height).coerceAtLeast(0))
    val arrowLeftPx = if (bubbleSize.width <= 0) minArrowPx
    else (tapPx.x - leftPx - arrowWPx / 2f).coerceIn(
        minArrowPx, (bubbleSize.width - minArrowPx).coerceAtLeast(minArrowPx)
    )
    val pivotX = if (bubbleSize.width <= 0) 0.5f
    else ((arrowLeftPx + arrowWPx / 2f) / bubbleSize.width).coerceIn(0f, 1f)
    val pivotY = if (below) 0f else 1f
    val maxBubbleW = if (areaSize.width <= 0) 340.dp
    else with(density) { (areaSize.width.toDp() - 32.dp).coerceAtLeast(120.dp) }
    val maxBodyH = if (areaSize.height <= 0) 320.dp
    else with(density) { (areaSize.height * 0.55f).toDp() }

    val annotated = remember(note.html, note.text, linkColor, fontSizeSp) {
        if (note.html.isBlank()) AnnotatedString(note.text)
        else spannedNoteText(
            Html.fromHtml(note.html, Html.FROM_HTML_MODE_COMPACT),
            linkColor, fontSizeSp.toFloat()
        )
    }

    Column(
        modifier = Modifier
            .offset { IntOffset(leftPx, topClamped) }
            .widthIn(max = maxBubbleW)
            .onSizeChanged { onBubbleSize(it) }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(pivotX, pivotY)
            }
            .combinedClickable(onClick = {}, onLongClick = onCopy)
    ) {
        if (below) FootnoteTail(arrowLeftPx, bubbleColor)
        Box(
            modifier = Modifier
                .shadow(4.dp, RoundedCornerShape(8.dp))
                .background(bubbleColor, RoundedCornerShape(8.dp))
                .padding(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (note.number.isNotBlank()) note.number
                        else stringResource(R.string.footnote),
                        style = TextStyle(
                            fontSize = (fontSizeSp * 1.25f).sp,
                            fontWeight = FontWeight.Bold,
                            color = bubbleTextColor
                        )
                    )
                    Spacer(Modifier.weight(1f))
                    if (hasLink) {
                        TextButton(
                            onClick = onOpen,
                            contentPadding = PaddingValues(8.dp)
                        ) {
                            Text(
                                stringResource(R.string.footnote_open),
                                color = linkColor
                            )
                        }
                    }
                }
                ClickableText(
                    text = annotated,
                    style = TextStyle(
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * lineHeight).sp,
                        color = bubbleTextColor
                    ),
                    onClick = { offset ->
                        annotated.getStringAnnotations("url", offset, offset)
                            .firstOrNull()?.let { ann ->
                                val label = annotated.text.substring(ann.start, ann.end)
                                onNoteLink(ann.item, label)
                            }
                    },
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = maxBodyH)
                )
            }
        }
        if (!below) FootnoteTail(arrowLeftPx, bubbleColor, pointUp = false)
    }
}

/** The bubble's 12x8dp triangle tail, pointing up or down. */
@Composable
internal fun FootnoteTail(arrowLeftPx: Float, color: Color, pointUp: Boolean = true) {
    val density = LocalDensity.current
    val arrowLeftDp = with(density) { arrowLeftPx.toDp() }
    Canvas(
        modifier = Modifier
            .padding(start = arrowLeftDp)
            .size(12.dp, 8.dp)
    ) {
        val path = Path().apply {
            if (pointUp) {
                moveTo(size.width / 2f, 0f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
            } else {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
            }
            close()
        }
        drawPath(path, color)
    }
}

/**
 * Turns Android's Html.fromHtml output into a Compose
 * AnnotatedString, keeping the spans the note popup needs:
 * links (as "url" annotations), bold/italic/underline, super/
 * subscript (footnote markers), relative size (<big>), strike-
 * through, and foreground color. Anything else renders as plain
 * text — the note body is prose, not a layout.
 */
internal fun spannedNoteText(spanned: Spanned, linkColor: Color, baseSizeSp: Float): AnnotatedString {
    return buildAnnotatedString {
        append(spanned.toString())
        val len = spanned.length
        for (span in spanned.getSpans(0, len, Any::class.java)) {
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < 0 || end <= start) continue
            when (span) {
                is URLSpan -> {
                    addStringAnnotation("url", span.url, start, end)
                    addStyle(
                        SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                        start, end
                    )
                }
                is StyleSpan -> {
                    val bold = (span.style and Typeface.BOLD) != 0
                    val italic = (span.style and Typeface.ITALIC) != 0
                    addStyle(
                        SpanStyle(
                            fontWeight = if (bold) FontWeight.Bold else null,
                            fontStyle = if (italic) FontStyle.Italic else null
                        ),
                        start, end
                    )
                }
                is UnderlineSpan -> addStyle(
                    SpanStyle(textDecoration = TextDecoration.Underline), start, end
                )
                is StrikethroughSpan -> addStyle(
                    SpanStyle(textDecoration = TextDecoration.LineThrough), start, end
                )
                is SuperscriptSpan -> addStyle(
                    SpanStyle(baselineShift = BaselineShift.Superscript), start, end
                )
                is SubscriptSpan -> addStyle(
                    SpanStyle(baselineShift = BaselineShift.Subscript), start, end
                )
                is RelativeSizeSpan -> addStyle(
                    SpanStyle(fontSize = (span.sizeChange * baseSizeSp).sp), start, end
                )
                is ForegroundColorSpan -> addStyle(
                    SpanStyle(color = Color(span.foregroundColor)), start, end
                )
            }
        }
    }
}
