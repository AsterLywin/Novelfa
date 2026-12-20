package com.novelfa.reader.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Chapter drawer list and whole-book search results list of the text
// reader, extracted from ReaderScreen. Pure UI: the caller owns the
// drawer/search state and every side effect behind the callbacks, so
// the list bodies below are the exact UI ReaderScreen used to inline.
// `rev` is read (and discarded) exactly as before: it is the reader's
// recomposition tick for ViewModel fields that are not Compose state.

@Composable
internal fun ReaderChapterList(
    vm: ReaderViewModel,
    rev: Int,
    drawerOpen: Boolean,
    onChapterClick: (Int) -> Unit
) {
    val v = vm
    @Suppress("UNUSED_EXPRESSION")
    rev
    val chapterListState = rememberLazyListState()
    // Land on the chapter being read when the drawer
    // opens — with long books the current row can be far
    // off-screen otherwise.
    LaunchedEffect(drawerOpen) {
        if (drawerOpen && v.chapters.isNotEmpty()) {
            val target = v.index.coerceIn(0, v.chapters.size - 1)
            // Only pull the list when the current
            // chapter is actually off-screen — yanking
            // it on every open feels like a jump when
            // the list was being browsed by hand.
            val visible = chapterListState.layoutInfo.visibleItemsInfo
            if (visible.none { it.index == target }) {
                chapterListState.scrollToItem(target)
            }
        }
    }
    LazyColumn(state = chapterListState) {
        itemsIndexed(v.chapters, key = { _, c -> c.file.absolutePath }) { i, c ->
            val selected = i == v.index
            // Selection is a thin accent bar + accent
            // title + filled number chip — deliberately
            // NOT a full-width background pill: the old
            // NavigationDrawerItem selected pill was a
            // big rounded rectangle that dominated the
            // row (2026-11-05: "not appropriate").
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { onChapterClick(i) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else Color.Transparent
                        )
                )
                Spacer(modifier = Modifier.width(12.dp))
                // Number chip (same avatar-chip language
                // as the character rows): bare numeric
                // titles no longer leave the row looking
                // empty, and titled chapters gain their
                // number.
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = String.format("%d", i + 1),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = c.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun ReaderSearchResultsList(
    results: List<SearchResult>,
    annotatedSnippet: (SearchResult) -> AnnotatedString,
    chapterTitle: (Int) -> String,
    onResultClick: (SearchResult) -> Unit
) {
    // Lazy: up to 500 result rows, only
    // the visible ones compose (the old
    // Column composed all 500 + their
    // annotated snippets up front).
    LazyColumn(
        modifier = Modifier.heightIn(max = 320.dp)
    ) {
        items(
            results,
            key = { it.chapter to it.matchIndex }
        ) { result ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onResultClick(result) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = annotatedSnippet(result),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    // Paged mode: the page inside
                    // the chapter (1-based). No
                    // page yet — or vertical mode,
                    // which has no pages — shows
                    // the chapter title instead.
                    text = result.page?.toString()
                        ?: chapterTitle(result.chapter),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}
