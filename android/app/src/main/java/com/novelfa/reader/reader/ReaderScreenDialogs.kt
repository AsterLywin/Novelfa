package com.novelfa.reader.reader

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.FontStore
import com.novelfa.reader.data.TextBookmark
import com.novelfa.reader.data.TextHighlight
import com.novelfa.reader.data.TextQuote
import com.novelfa.reader.parser.engine.ArchiveCandidate
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.theme.hexToColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Dialogs of the text reader, extracted from ReaderScreen. Each one is
// pure UI: the caller owns the open/closed state and every side effect
// (store writes, WebView calls, navigation) behind the callbacks, so
// the dialog bodies below are the exact UI ReaderScreen used to inline.

// Tapped highlight: change its color or remove it (DOM mark and
// stored list move together; a stale mark with no stored entry
// still unwraps from the page on Remove).
@Composable
internal fun ReaderHighlightDialog(
    existing: TextHighlight?,
    onDismiss: () -> Unit,
    onChangeColor: (TextHighlight, String) -> Unit,
    onRemove: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.highlight_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.highlight_change_color),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (color in HIGHLIGHT_COLORS) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(hexToColor(color))
                                .border(
                                    if (existing?.color == color) 3.dp else 1.dp,
                                    if (existing?.color == color) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    CircleShape
                                )
                                .clickable {
                                    val h = existing ?: return@clickable
                                    onChangeColor(h, color)
                                }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRemove) {
                Text(stringResource(R.string.highlight_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

// Bookmarks: the per-chapter marks from the top-bar toggle,
// same dialog shape as the native viewer's list. Tapping a
// row jumps to that position (jumpToBookmark closes the
// drawer too); the trash button deletes that one bookmark.
// The current chapter's row is accented, like the drawer.
// An empty list states it plainly instead of showing a
// blank dialog.
@Composable
internal fun ReaderBookmarksDialog(
    textBookmarks: List<TextBookmark>,
    currentChapter: Int?,
    chapterTitle: (Int) -> String?,
    onDismiss: () -> Unit,
    onJumpToBookmark: (TextBookmark) -> Unit,
    onRemoveBookmark: (TextBookmark) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reader_bookmarks)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (textBookmarks.isEmpty()) {
                    Text(stringResource(R.string.reader_no_bookmarks))
                } else {
                    textBookmarks.forEach { bm ->
                        val isCurrent = bm.chapter == currentChapter
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToBookmark(bm) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = chapterTitle(bm.chapter)
                                    ?: stringResource(
                                        R.string.chapter_fallback, bm.chapter + 1
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    LocalContentColor.current
                                },
                                modifier = Modifier.weight(1f)
                            )
                            val removeBookmarkDesc = stringResource(
                                R.string.reader_bookmark_remove
                            )
                            IconButton(
                                onClick = { onRemoveBookmark(bm) },
                                modifier = Modifier.semantics {
                                    contentDescription = removeBookmarkDesc
                                }
                            ) {
                                AppIcon(
                                    AppIconKind.Trash,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 18.dp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

// Quotes list (selection menu → Quote): the saved passages
// for this book. A row tap jumps to the passage (same
// chapter-turn + landing the bookmarks dialog uses); the
// trash deletes that one quote. Same dialog shape as
// Bookmarks, opened from the same drawer row.
@Composable
internal fun ReaderQuotesDialog(
    quotes: List<TextQuote>,
    currentChapter: Int?,
    chapterTitle: (Int) -> String?,
    onDismiss: () -> Unit,
    onJumpToQuote: (TextQuote) -> Unit,
    onOpenQuoteCard: (String) -> Unit,
    onRemoveQuote: (TextQuote) -> Unit,
    onShareQuotesExport: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quotes_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (quotes.isEmpty()) {
                    Text(stringResource(R.string.quotes_empty))
                } else {
                    quotes.forEach { q ->
                        val isCurrent = q.chapter == currentChapter
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpToQuote(q) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = q.text,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        LocalContentColor.current
                                    }
                                )
                                Text(
                                    text = chapterTitle(q.chapter)
                                        ?: stringResource(
                                            R.string.chapter_fallback, q.chapter + 1
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val quoteCardDesc = stringResource(
                                R.string.quote_card_title
                            )
                            IconButton(
                                onClick = { onOpenQuoteCard(q.text) },
                                modifier = Modifier.semantics {
                                    contentDescription = quoteCardDesc
                                }
                            ) {
                                AppIcon(
                                    AppIconKind.Quote,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 18.dp
                                )
                            }
                            val removeQuoteDesc = stringResource(
                                R.string.quote_remove
                            )
                            IconButton(
                                onClick = { onRemoveQuote(q) },
                                modifier = Modifier.semantics {
                                    contentDescription = removeQuoteDesc
                                }
                            ) {
                                AppIcon(
                                    AppIconKind.Trash,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 18.dp
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        },
        dismissButton = {
            if (quotes.isNotEmpty()) {
                Row {
                    TextButton(onClick = {
                        onShareQuotesExport(true)
                    }) { Text(stringResource(R.string.quotes_export_md)) }
                    TextButton(onClick = {
                        onShareQuotesExport(false)
                    }) { Text(stringResource(R.string.quotes_export_txt)) }
                }
            }
        }
    )
}

// Archive choice for a ZIP holding several books (ReadEra's
// ARCHIVE_COLLISION, as a choice instead of an error): the
// candidate names are book data from inside the archive, never
// translated text, so only the dialog title needs a string.
// Dismissing without a choice closes the reader — there is no
// book to show until one is chosen.
@Composable
internal fun ReaderArchiveChoiceDialog(
    candidates: List<ArchiveCandidate>,
    onSelectCandidate: (ArchiveCandidate) -> Unit,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.archive_choose_book)) },
        text = {
            Column {
                candidates.forEach { candidate ->
                    TextButton(onClick = { onSelectCandidate(candidate) }) {
                        Text(candidate.displayName)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

// Font picker: the family list loads off the composition (disk I/O on
// IO) each time the dialog opens; picking a family hands it to the
// caller, which applies it to the book and closes the dialog.
@Composable
internal fun ReaderFontDialog(
    context: Context,
    fontOpen: Boolean,
    onDismiss: () -> Unit,
    onSelectFamily: (String) -> Unit
) {
    // Disk I/O off the composition: load the family list once on IO.
    // No Tahoma entry: it does not exist on Android and only ever
    // fell through to the phone's system font.
    var families by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(fontOpen) {
        families = withContext(Dispatchers.IO) {
            val store = FontStore(context)
            store.list()
                .map { it.nameWithoutExtension }
                .filter { it.isNotBlank() }
                .distinct()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_font)) },
        text = {
            LazyColumn {
                items(families.size) { i ->
                    val family = families[i]
                    TextButton(onClick = { onSelectFamily(family) }) {
                        Text(family)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
