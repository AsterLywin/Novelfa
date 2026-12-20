package com.novelfa.reader.reader

import android.webkit.WebView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.theme.Themes
import com.novelfa.reader.theme.hexToColor

// Strip/paged content area of the text reader, extracted from
// ReaderScreen's Scaffold content Box: the WebView call with its
// gesture mapping (swipes, tap edges, middle tap, fast-path turn
// result), the page pills, the footnote overlay, the whole-book
// search bar and the selection highlight bar. Pure UI: ReaderScreen
// owns every piece of state and every side effect behind the
// callbacks (page lifecycle, pending landings, search/highlight
// actions), so the bodies below are the exact UI it used to inline.
// The guards that decide whether a section composes at all
// (searchOpen, selectionActive, loadError, ...) stay at the call site.

@Composable
internal fun ReaderLoadErrorContent(
    openErr: String,
    loadErrorDetail: String?,
    onClose: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(openErr)
        loadErrorDetail?.let { detail ->
            Spacer(Modifier.height(8.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
    }
}

@Composable
internal fun ReaderLoadingContent(
    preparingFile: Boolean,
    convertProgress: Pair<Int, Int>?
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        if (preparingFile) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.reader_preparing_file))
        }
        // A bare spinner cannot tell "slow" from
        // "stuck": show the live conversion progress
        // whenever the open path reports it.
        convertProgress?.let { (done, total) ->
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.reader_convert_progress, done, total))
        }
    }
}

@Composable
internal fun ReaderWebContent(
    html: String,
    baseUrl: String?,
    bridge: ScrollBridge,
    vm: ReaderViewModel?,
    fullscreenUi: Boolean,
    selectionActive: Boolean,
    paged: Boolean,
    tapLeftForward: Boolean?,
    onImageTap: (String) -> Unit,
    onFootnoteTap: (String, Int, String, Float, Float) -> Unit,
    onHighlightTap: (String) -> Unit,
    onSelectionAction: (SelectionMenuAction) -> Unit,
    onError: (String) -> Unit,
    onWebView: (WebView) -> Unit,
    onPageStarted: () -> Unit,
    onPageFinished: () -> Unit,
    onChromeTick: () -> Unit,
    onFullscreenUiChange: (Boolean) -> Unit,
    onChromeFadingChange: (Boolean) -> Unit,
    onTurnPage: (ReaderViewModel, Boolean) -> Unit,
    onPagedTurnActivity: () -> Unit,
    onHandleTurnResult: (ReaderViewModel, Boolean, String) -> Unit
) {
    ReaderWebView(
        html = html,
        baseUrl = baseUrl,
        bridge = bridge,
        onImageTap = onImageTap,
        selectionActive = selectionActive,
        onFootnoteTap = onFootnoteTap,
        onHighlightTap = onHighlightTap,
        onSelectionAction = onSelectionAction,
        onError = onError,
        onWebView = onWebView,
        paged = paged,
        onPageStarted = onPageStarted,
        onPageFinished = onPageFinished,
        onSwipeLeft = {
            val v = vm
            if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                // Paged mode, strip math (show() uses
                // tx = -physLeft): LTR next pages sit to
                // the right, so a leftward swipe (content
                // dragged left) advances; RTL next pages
                // sit to the left, so a leftward swipe
                // goes back. The old mapping had this
                // backwards for both directions (never
                // noticed because onDown killed swipes).
                onTurnPage(v, v.isEnglish)
            }
        },
        onSwipeRight = {
            val v = vm
            if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                // Mirror of the above: RTL next pages sit
                // to the left, so a rightward swipe
                // (content dragged right) advances.
                onTurnPage(v, !v.isEnglish)
            }
        },
        // Native tap edges (see ReaderWebView): the
        // position-to-direction map is the JS tap-zone
        // map, NOT the swipe map — tapping the side a
        // page sits on turns to it. RTL: left = forward,
        // right = back. LTR: the mirror.
        onTapLeftEdge = {
            onChromeTick()
            val v = vm
            if (fullscreenUi) {
                // Hidden chrome: any tap only
                // brings the bars back.
                onFullscreenUiChange(false)
            } else if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                onTurnPage(v, !v.isEnglish)
            }
        },
        onTapRightEdge = {
            onChromeTick()
            val v = vm
            if (fullscreenUi) {
                onFullscreenUiChange(false)
            } else if (v != null && v.readingMode == ReadingMode.PAGED_HORIZONTAL) {
                onTurnPage(v, v.isEnglish)
            }
        },
        tapLeftForward = tapLeftForward,
        onPagedTurnResult = { forward, payload ->
            onChromeTick()
            onPagedTurnActivity()
            val v = vm
            if (v != null &&
                v.readingMode == ReadingMode.PAGED_HORIZONTAL
            ) {
                onHandleTurnResult(v, forward, payload)
            }
        },
        // Middle tap (both modes, native-viewer parity):
        // toggles fullscreen — the top/bottom bars and
        // the system bars hide or come back, exactly as
        // the top-bar fullscreen button does. The
        // floating exit button stays as the other way
        // out while fullscreen is on.
        onTapMiddle = {
            onChromeTick()
            if (fullscreenUi) onFullscreenUiChange(false)
            else onChromeFadingChange(true)
        }
    )
}

@Composable
internal fun BoxScope.ReaderPagePills(
    modeNow: ReadingMode,
    fullscreenUi: Boolean,
    pagedPage: Int,
    pagedPageCount: Int,
    pagerBuilding: Boolean,
    chromePageNumbers: BookPageNumbers?,
    faUi: Boolean,
    isAppending: Boolean
) {
    // Paged mode: ComicScreen-style page-move preview,
    // text edition — a small "page X of Y" pill, so a turn
    // is never a blind jump and a stuck pager (frozen
    // number) is visible at a glance. Hidden while the
    // pager is still building (0/0) and in fullscreen.
    if (modeNow == ReadingMode.PAGED_HORIZONTAL && !fullscreenUi &&
        pagedPageCount > 0 && pagedPage in 1..pagedPageCount
    ) {
        // Book-wide numbers (ReadEra-style) when the
        // cache can calibrate them: the current page
        // across the whole book, not just this chapter.
        // "~" marks an estimated total (some chapters
        // not yet counted); without any calibration the
        // pill falls back to the chapter-local numbers.
        val bookNumbers = chromePageNumbers
        Text(
            text = when (val n = bookNumbers) {
                null -> stringResource(R.string.page_indicator, pagedPage, pagedPageCount).localizedDigits(faUi)
                else -> if (n.exact) stringResource(R.string.page_indicator, n.page, n.total).localizedDigits(faUi)
                else stringResource(R.string.page_indicator_approx, n.page, n.total).localizedDigits(faUi)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 132.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
    // Paged mode, pager still building: the page pill
    // above is hidden (0/0), so show a "preparing" pill
    // in the same spot instead of a blank reader.
    if (modeNow == ReadingMode.PAGED_HORIZONTAL && !fullscreenUi &&
        pagerBuilding && pagedPageCount == 0
    ) {
        Text(
            text = stringResource(R.string.pager_building),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 132.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
    // Vertical mode: book-wide numbers from summed
    // chapter heights (see verticalBookPageNumbers).
    // NO document-geometry fallback: the old fallback
    // showed ceil(stitchedDocHeight / viewport), which
    // grew with every chapter stitched in while
    // scrolling — exactly the reported bug
    // (2026-12-13). Until heights can calibrate (a
    // second or so after open), no pill is better than
    // a wrong, growing one.
    val verticalBookNumbers = chromePageNumbers
    if (modeNow == ReadingMode.CONTINUOUS_VERTICAL && !fullscreenUi &&
        verticalBookNumbers != null
    ) {
        Text(
            text = when (val n = verticalBookNumbers) {
                null -> ""
                else -> if (n.exact) stringResource(R.string.page_indicator, n.page, n.total).localizedDigits(faUi)
                else stringResource(R.string.page_indicator_approx, n.page, n.total).localizedDigits(faUi)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 132.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
    // Vertical mode: the next chapter is stitched in on
    // scroll, so show a thin bar while an append/prepend is
    // in flight — the user sees "loading" instead of a dead
    // end at the bottom of the page.
    if (modeNow == ReadingMode.CONTINUOUS_VERTICAL && isAppending) {
        LinearProgressIndicator(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 132.dp)
                .fillMaxWidth()
        )
    }
}

@Composable
internal fun ReaderFootnoteOverlay(
    footnoteNote: FootnotePopup?,
    lastFootnoteNote: FootnotePopup?,
    footnoteTap: Offset,
    footnoteAreaSize: IntSize,
    footnoteBubbleSize: IntSize,
    onBubbleSizeChange: (IntSize) -> Unit,
    footnoteScale: Float,
    readerThemeKey: String,
    fontSizeSp: Int,
    lineHeight: Float,
    onDismiss: () -> Unit,
    onOpen: (FootnotePopup) -> Unit,
    onOpenFootnoteLink: (String, FootnotePopup, String) -> Unit,
    onCopy: (FootnotePopup) -> Unit
) {
    // Footnote bubble, Moon+ Reader style (see
    // handleFootnoteTap and FootnoteBubble): a bubble in
    // Novelfa's UI surfaces, anchored to the tap point,
    // with a triangle tail pointing at it, popping in
    // with a spring scale pivoting at the tail. The
    // transparent layer over
    // the page dismisses it on any tap outside; a scroll,
    // back key, chapter/page change or fullscreen toggle
    // closes it too (see the onScroll clear, BackHandler
    // and the LaunchedEffect above). The layer vanishes
    // instantly on dismiss while the bubble scales out.
    if (footnoteNote != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { onDismiss() }
        )
    }
    if (footnoteNote != null || footnoteScale > 0.001f) {
        val note = footnoteNote ?: lastFootnoteNote
        if (note != null) {
            FootnoteBubble(
                note = note,
                tap = footnoteTap,
                areaSize = footnoteAreaSize,
                bubbleSize = footnoteBubbleSize,
                onBubbleSize = onBubbleSizeChange,
                scale = footnoteScale,
                linkColor = hexToColor(
                    (Themes.findStatic(readerThemeKey) ?: Themes.DARK).link
                ),
                fontSizeSp = fontSizeSp,
                lineHeight = lineHeight,
                onOpen = { onOpen(note) },
                onNoteLink = { href, label -> onOpenFootnoteLink(href, note, label) },
                onCopy = { onCopy(note) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.ReaderSearchBar(
    searchOpen: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchCount: Int,
    searchIndex: Int,
    searchChap: Int,
    searchBookShown: Boolean,
    searchBookBusy: Boolean,
    searchBookResults: List<SearchResult>,
    searchHistory: List<String>,
    searchFocusRequester: FocusRequester,
    annotatedSnippet: (SearchResult) -> AnnotatedString,
    chapterTitle: (Int) -> String,
    onOpened: () -> Unit,
    onSubmitSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onResultClick: (SearchResult) -> Unit,
    onHistoryClick: (String) -> Unit,
    onHistoryLongClick: (String) -> Unit
) {
    // Focus the field (and raise the keyboard) when the
    // bar opens, so the user types straight away.
    LaunchedEffect(searchOpen) {
        onOpened()
    }
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            // Opaque, not 0.97 alpha: on a dark reader
            // theme the book text bled through the
            // near-white bar as unreadable ghost
            // lines (phone video 2026-12-13).
            .shadow(8.dp)
            .background(MaterialTheme.colorScheme.surface)
            // Constant status inset (overlay layout:
            // this bar sits at the very top, over
            // the chrome bar, in both states).
            .windowInsetsPadding(
                WindowInsets.statusBarsIgnoringVisibility
            )
            .padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { onSearchQueryChange(it) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                modifier = Modifier.weight(1f).focusRequester(searchFocusRequester),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { onSubmitSearch() }
                )
            )
            IconButton(onClick = { onSubmitSearch() }) {
                AppIcon(AppIconKind.Search, tint = LocalContentColor.current, size = 18.dp)
            }
            IconButton(onClick = { onCloseSearch() }) {
                AppIcon(AppIconKind.Close, tint = LocalContentColor.current, size = 16.dp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (searchCount > 0) {
                    stringResource(R.string.search_count, searchIndex + 1, searchCount)
                } else if (searchQuery.isNotBlank() && searchChap >= 0) {
                    stringResource(R.string.search_no_match)
                } else {
                    ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = { onPrevMatch() },
                enabled = searchCount > 0
            ) {
                Text(stringResource(R.string.search_prev))
            }
            TextButton(
                onClick = { onNextMatch() },
                enabled = searchCount > 0
            ) {
                Text(stringResource(R.string.search_next))
            }
        }
        if (searchBookShown) {
            if (searchBookBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (searchBookResults.isEmpty()) {
                Text(
                    stringResource(R.string.search_no_match),
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                ReaderSearchResultsList(
                    results = searchBookResults,
                    annotatedSnippet = annotatedSnippet,
                    chapterTitle = chapterTitle,
                    onResultClick = onResultClick
                )
            }
        } else {
            // Recent searches for this book (newest
            // first, live-filtered by the field):
            // tap re-runs, long-press deletes one.
            val historyFiltered = if (searchQuery.isBlank()) {
                searchHistory
            } else {
                searchHistory.filter { it.contains(searchQuery, ignoreCase = true) }
            }
            if (historyFiltered.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    historyFiltered.forEach { past ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onHistoryClick(past) },
                                    onLongClick = { onHistoryLongClick(past) }
                                )
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(
                                AppIconKind.Clock,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                size = 16.dp
                            )
                            Text(
                                text = past,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.ReaderHighlightBar(
    highlightRemoveMsg: String,
    onQuoteCard: () -> Unit,
    onCreateHighlight: (String) -> Unit,
    onRemoveHighlight: () -> Unit
) {
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            // Opaque like the search bar: 0.97 alpha
            // let dark-theme text ghost through.
            .shadow(8.dp)
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(
                WindowInsets.navigationBarsIgnoringVisibility
            )
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
    // Quote-card action above the highlight colors
    // (2026-12-13: burying it in the floating
    // ActionMode overflow made it hard to find; the
    // selection bar is where the hand already is).
    // The ActionMode item stays for those who use it.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = {
                onQuoteCard()
            }
        ) {
            AppIcon(
                AppIconKind.Quote,
                tint = MaterialTheme.colorScheme.primary,
                size = 18.dp
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.selection_quote_card))
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.highlight_label),
            style = MaterialTheme.typography.bodySmall
        )
        for (color in HIGHLIGHT_COLORS) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(hexToColor(color))
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onCreateHighlight(color) }
            )
        }
        // Delete is ALWAYS in the bar (phone report
        // 2026-12-13: re-selecting highlighted text
        // offered no way to remove it — the button
        // only appeared when the selectionchange
        // report had identified the mark, which
        // evidently does not always happen). The
        // target is queried from the live selection
        // at tap time; no overlap = a notice.
        IconButton(
            onClick = { onRemoveHighlight() },
            modifier = Modifier.semantics {
                contentDescription = highlightRemoveMsg
            }
        ) {
            AppIcon(
                AppIconKind.Trash,
                tint = MaterialTheme.colorScheme.error,
                size = 20.dp
            )
        }
    }
    }
}
