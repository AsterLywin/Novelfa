package com.novelfa.reader.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.novelfa.reader.R
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.BundleChildState
import com.novelfa.reader.data.BundleStore
import com.novelfa.reader.data.CacheStorage
import com.novelfa.reader.data.bundleAggregatePercent
import com.novelfa.reader.data.bundleChildId
import com.novelfa.reader.domain.Book
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.rememberPersianUi
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.DocumentBundle
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The bundle list (Ali ArchiveWindow parity): tapping a
 * document-bundle ZIP in the library lands here instead of a
 * reader. Each inner file shows its name, format, size and
 * its OWN reading progress; tapping one opens it in its
 * proper reader (text reader, or the native PDF viewer for a
 * PDF) as a virtual child book, and back from that reader
 * returns to this list.
 *
 * Opening the list re-lists the archive (central directory
 * only, nothing extracted) and merges the manifest, so a
 * relinked archive, a legacy multi-book ZIP imported before
 * bundles existed, and an in-place bundle whose documents hid
 * inside a nested ZIP all converge here: the row's
 * bundleCount/aggregate are repaired from the listing.
 */
@Composable
fun BundleScreen(
    book: Book,
    resolvedFile: File,
    repo: BookRepository,
    onOpenChild: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val faUi = rememberPersianUi()
    val store = remember(context) { BundleStore(context.applicationContext) }
    val children by store.children(book.id)
        .collectAsState(initial = emptyList())
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var truncated by remember { mutableStateOf(false) }
    var rejected by remember { mutableStateOf(0) }

    LaunchedEffect(book.id, resolvedFile) {
        loading = true
        failed = false
        val listing = withContext(Dispatchers.IO) {
            runCatching {
                DocumentBundle.list(
                    resolvedFile, File(context.cacheDir, "nested-archives")
                )
            }.getOrNull()
        }
        if (listing == null || listing.entries.size < 2) {
            // Corrupted archive, or the file changed under the
            // row and no longer holds a bundle: an honest error
            // state with a way back, never a crash or a guess.
            failed = true
            loading = false
            return@LaunchedEffect
        }
        truncated = listing.truncated
        rejected = listing.rejectedCount
        val merged = withContext(Dispatchers.IO) {
            store.saveListing(book.id, listing)
        }
        // Repair/upgrade the row from the listing (legacy
        // multi-book ZIPs and nested-only in-place bundles
        // arrive with bundleCount 0).
        withContext(Dispatchers.IO) {
            runCatching {
                val current = repo.book(book.id) ?: book
                repo.update(
                    current.copy(
                        bundleCount = merged.size,
                        bundleProgress = bundleAggregatePercent(merged),
                        totalChapters = merged.size,
                        lastChapterIndex = merged.count { it.isCompleted }
                    )
                )
            }
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) {
                AppIcon(
                    if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                        AppIconKind.ArrowForward
                    } else {
                        AppIconKind.ArrowBack
                    },
                    tint = LocalContentColor.current,
                    size = 16.dp
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    book.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(
                        R.string.bundle_files_count,
                        children.size
                    ).localizedDigits(faUi),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            AppIcon(
                AppIconKind.Stack,
                tint = MaterialTheme.colorScheme.primary,
                size = 20.dp
            )
            Spacer(Modifier.width(12.dp))
        }
        when {
            loading && children.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            failed -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.bundle_open_error))
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onClose) {
                            Text(stringResource(R.string.close))
                        }
                    }
                }
            }
            else -> {
                if (truncated || rejected > 0) {
                    Text(
                        stringResource(R.string.bundle_list_partial),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(children, key = { it.innerKey }) { child ->
                        BundleChildRow(
                            child = child,
                            faUi = faUi,
                            onClick = {
                                if (child.entry.readable) {
                                    onOpenChild(bundleChildId(book.id, child.entry))
                                }
                            }
                        )
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }
    }
}

@Composable
private fun BundleChildRow(
    child: BundleChildState,
    faUi: Boolean,
    onClick: () -> Unit
) {
    val entry = child.entry
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = entry.readable, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                AppIconKind.File,
                tint = if (entry.readable) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
                size = 22.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.displayName,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall
                )
                val formatLabel = stringResource(bundleFormatLabel(entry.format))
                val sizeLabel = if (entry.sizeBytes >= 0) {
                    CacheStorage.formatBytes(entry.sizeBytes).localizedDigits(faUi)
                } else {
                    stringResource(R.string.bundle_size_unknown)
                }
                Text(
                    stringResource(R.string.bundle_file_meta, formatLabel, sizeLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!entry.readable) {
                    Text(
                        stringResource(R.string.bundle_file_unreadable),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { child.percent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    )
                    Text(
                        text = when {
                            child.isCompleted ->
                                stringResource(R.string.status_completed)
                            child.lastOpenedDate.isNullOrEmpty() ->
                                stringResource(R.string.status_unread)
                            else -> stringResource(
                                R.string.percent_value, child.percent
                            ).localizedDigits(faUi)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            if (entry.readable) {
                AppIcon(
                    if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
                        AppIconKind.ChevronBack
                    } else {
                        AppIconKind.ChevronForward
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 16.dp
                )
            }
        }
    }
}

/** Localized format label for one inner file. */
private fun bundleFormatLabel(format: BookFormat): Int = when (format) {
    BookFormat.EPUB -> R.string.format_epub
    BookFormat.PDF -> R.string.format_pdf
    BookFormat.TXT -> R.string.format_txt
    BookFormat.MARKDOWN -> R.string.format_markdown
    BookFormat.DOCX -> R.string.format_docx
    BookFormat.FB2, BookFormat.FBZ -> R.string.bundle_format_fb2
    BookFormat.RTF -> R.string.bundle_format_rtf
    BookFormat.MOBI -> R.string.import_format_mobi
    BookFormat.AZW3 -> R.string.import_format_azw3
    else -> R.string.bundle_badge
}
