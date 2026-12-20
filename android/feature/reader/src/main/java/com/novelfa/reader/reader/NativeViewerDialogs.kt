package com.novelfa.reader.reader

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.CropRect
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.parser.CbzBook.CbzChapter

/**
 * Dialog sections extracted from [NativeImageBookViewer]
 * (Phase 2 refactor, part A): chapters, page jump, bookmarks,
 * page overview, book password, crop-save and crop-editor.
 * Each composable receives plain state values plus callbacks;
 * the viewer keeps owning all state, so behaviour is unchanged.
 */

// Chapter list: a plain dialog, not a drawer — the native
// viewer has no drawer, and a dialog needs no new strings
// (the existing section-list title and close labels are
// reused). Tapping a chapter jumps to its first page through
// the same jump the slider uses, so zoom, the slider and the
// reading mode are untouched: the reader lands on the
// chapter's first page in exactly the state it was in.
@Composable
internal fun NativeViewerChaptersDialog(
    chapters: List<CbzChapter>,
    currentPage: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    val currentChapter = chapters.indexOfLast { it.firstPageIndex <= currentPage }
    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(stringResource(R.string.chapters)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                chapters.forEachIndexed { i, chapter ->
                    TextButton(
                        onClick = {
                            onDismiss()
                            onJump(chapter.firstPageIndex)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = chapter.title,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Start,
                            color = if (i == currentChapter) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                LocalContentColor.current
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss() }) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

// Direct page jump (Windows parity: cur/tot input + Enter):
// tap the "page N of M" indicator, type the number, jump.
// jumpTo clamps, so an out-of-range number lands on the
// nearest page instead of erroring.
@Composable
internal fun NativeViewerPageJumpDialog(
    currentPage: Int,
    pageCount: Int,
    faUi: Boolean,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    var pageText by remember { mutableStateOf((currentPage + 1).toString()) }
    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(stringResource(R.string.page_jump_title)) },
        text = {
            TextField(
                value = pageText,
                onValueChange = { pageText = it.filter { ch -> ch.isDigit() } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                placeholder = {
                    Text(
                        stringResource(
                            R.string.page_indicator, currentPage + 1, pageCount
                        ).localizedDigits(faUi)
                    )
                }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val n = pageText.toIntOrNull()
                onDismiss()
                if (n != null) onJump(n - 1)
            }) {
                Text(stringResource(R.string.page_jump_go))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss() }) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

// Bookmarks: the per-page marks from the top-bar toggle.
// Tapping one jumps to that page (same jump as the
// slider); removing one is the toggle on that page. An
// empty list states it plainly instead of showing a
// blank dialog.
@Composable
internal fun NativeViewerBookmarksDialog(
    bookmarks: Set<Int>,
    currentPage: Int,
    pageCount: Int,
    faUi: Boolean,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(stringResource(R.string.comic_bookmarks)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                if (bookmarks.isEmpty()) {
                    Text(stringResource(R.string.comic_no_bookmarks))
                } else {
                    bookmarks.sorted().forEach { page ->
                        TextButton(
                            onClick = {
                                onDismiss()
                                onJump(page)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.page_indicator, page + 1, pageCount
                                ).localizedDigits(faUi),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Start,
                                color = if (page == currentPage) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    LocalContentColor.current
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss() }) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

// Page overview: a thumbnail grid of the whole book, tap
// to jump. Cells decode their own cheap thumbnails on
// composition (like the scrub preview) and recycle them on
// dispose, so a 500-page book never holds 500 bitmaps —
// only the visible cells do. The current page gets a
// primary border.
@Composable
internal fun NativeViewerOverviewDialog(
    showOverview: Boolean,
    source: NativePageSource,
    pageCount: Int,
    progressPage: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    val overviewSource = source
    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(stringResource(R.string.comic_overview)) },
        text = {
            val overviewState = rememberLazyGridState()
            LaunchedEffect(showOverview) {
                if (showOverview && pageCount > 0) {
                    overviewState.scrollToItem(
                        progressPage.coerceIn(0, pageCount - 1)
                    )
                }
            }
            LazyVerticalGrid(
                state = overviewState,
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth()
                    .heightIn(max = 420.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(pageCount, key = { it }) { page ->
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .aspectRatio(0.7f)
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                width = if (page == progressPage) 2.dp else 0.dp,
                                color = if (page == progressPage) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Transparent
                                },
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                onDismiss()
                                onJump(page)
                            }
                    ) {
                        PageThumbnail(
                            source = overviewSource,
                            page = page,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss() }) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

// Book password dialog: shown when the open probe fails
// (ZIP) or a PDF open fails with needsPassword (no
// password yet, or a wrong one). Submitting restarts the
// open with the password; cancelling lands on the error
// screen instead of a spinner that never ends. The PDF
// strings are the import dialog's own strings (title +
// book title + Unlock), reused here so no new strings
// and no hardcoded text are needed; the ZIP strings
// stay exactly as before for archives.
@Composable
internal fun NativeViewerPasswordDialog(
    isPdf: Boolean,
    bookTitle: String,
    passwordWrong: Boolean,
    onCancel: () -> Unit,
    onSubmit: (CharArray) -> Unit
) {
    var passwordText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                stringResource(
                    if (isPdf) R.string.pdf_password_title
                    else R.string.comic_zip_password
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isPdf) {
                    Text(
                        text = stringResource(
                            R.string.pdf_password_message, bookTitle
                        )
                    )
                }
                if (passwordWrong) {
                    Text(
                        text = stringResource(
                            if (isPdf) R.string.pdf_password_wrong
                            else R.string.comic_password_wrong
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                TextField(
                    value = passwordText,
                    onValueChange = { passwordText = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = passwordText.isNotEmpty(),
                onClick = {
                    onSubmit(passwordText.toCharArray())
                }
            ) {
                Text(
                    stringResource(
                        if (isPdf) R.string.pdf_password_unlock
                        else R.string.ok
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

// Crop-save: professional frame over the page(s); the old
// one-tap full-page save lives inside it as a button.
@Composable
internal fun NativeViewerCropSaveDialog(
    source: NativePageSource,
    isPaged: Boolean,
    dualPage: Boolean,
    dualPairs: List<DualPair>?,
    effectiveRtl: Boolean,
    currentPage: Int,
    pageCount: Int,
    pageGapDp: Int,
    pageBg: Color,
    bookTitle: String,
    onCancel: () -> Unit,
    onSaveFullPage: () -> Unit,
    onSaved: (String) -> Unit,
    onFailed: () -> Unit
) {
    val spread = if (isPaged && dualPage && dualPairs != null) {
        val pair = dualPairs!!.getOrNull(
            pairIndexForPage(dualPairs!!, currentPage)
        )
        when (pair) {
            is DualPair.Pair -> if (effectiveRtl) {
                listOf(pair.secondPage, pair.firstPage)
            } else {
                listOf(pair.firstPage, pair.secondPage)
            }
            else -> listOf(currentPage)
        }
    } else {
        listOf(currentPage)
    }
    CropSaveDialog(
        source = source,
        pageCount = pageCount,
        startPage = currentPage,
        isPaged = isPaged,
        spreadPages = spread,
        gapDp = pageGapDp,
        background = pageBg,
        bookTitle = bookTitle,
        onCancel = onCancel,
        onSaveFullPage = onSaveFullPage,
        onSaved = onSaved,
        onFailed = onFailed
    )
}

// Manual crop editor (ComicScreen's CropActivity, as a
// full-screen dialog instead of an activity): the current
// page, its saved rect (or the full frame), corner drags
// to resize, inside drags to move. Apply saves the rect
// (persisted per page, unlike ComicScreen's session-only
// view tag); Reset clears the saved rect.
@Composable
internal fun NativeViewerCropEditorDialog(
    source: NativePageSource,
    currentPage: Int,
    screenWidthPx: Int,
    initialRect: CropRect?,
    onApply: (CropRect) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    CropEditorDialog(
        source = source,
        page = currentPage,
        screenWidthPx = screenWidthPx,
        initialRect = initialRect,
        onApply = onApply,
        onReset = onReset,
        onDismiss = onDismiss
    )
}
