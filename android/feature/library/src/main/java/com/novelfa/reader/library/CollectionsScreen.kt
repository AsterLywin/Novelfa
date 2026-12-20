package com.novelfa.reader.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.widget.Toast
import com.novelfa.reader.R
import com.novelfa.reader.data.ImportException
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.rememberPersianUi
import com.novelfa.reader.data.SUPPORTED_BOOK_MIME_TYPES
import com.novelfa.reader.domain.Book
import com.novelfa.reader.settings.CollectionException
import com.novelfa.reader.settings.CollectionManager
import com.novelfa.reader.domain.isCompleted
import com.novelfa.reader.domain.isInProgress
import com.novelfa.reader.domain.progressPercent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Collections basics ported from WPF CollectionWindow: distinct collection
 * names with counts, tap to open the filtered grid, long-press a card to
 * assign it to a collection, star toggle for favorites.
 *
 * Task 8 extension: rename/delete collection dialogs + per-book
 * reset-progress + remove-book confirmations (via LibraryViewModel, which
 * delegates to CollectionManager).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollectionsScreen(
    viewModel: LibraryViewModel,
    onOpenBook: (String) -> Unit,
    onBack: (() -> Unit)? = null
) {
    // Retained UI state (last list synchronously on re-entry, one
    // Room query for the whole library area); the one-shot
    // .first() reads below keep using viewModel.books so they
    // always see the current table.
    val booksState by viewModel.booksUiState.collectAsState()
    val books = booksState.orEmpty()
    val fileNameTitle by viewModel.fileNameTitle.collectAsState(initial = true)
    // Includes empty manually-created collections (upstream CollectionRegistry).
    val collectionsState by viewModel.collectionNamesUiState.collectAsState()
    val collections = collectionsState.orEmpty()
    // Display titles once per book-list emission. Each card used
    // to call displayTitle(book, books, ...), which rebuilt the
    // whole O(n) title map (regex-cleaning every file name) per
    // card — O(n^2) per grid composition.
    val titleMap = remember(books, fileNameTitle) {
        displayTitleMap(books, fileNameTitle)
    }
    // Per-collection counts in one pass; each card used to scan
    // the whole library (books.count { ... }) on every composition.
    val collectionCounts = remember(books) {
        books.mapNotNull { it.collectionName }
            .groupingBy { it }.eachCount()
    }
    var selected by remember { mutableStateOf<String?>(null) }
    var createOpen by remember { mutableStateOf(false) }
    var assignTarget by remember { mutableStateOf<Book?>(null) }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var resetTarget by remember { mutableStateOf<Book?>(null) }
    var removeTarget by remember { mutableStateOf<Book?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val prefs = remember(context) { PrefsStore(context.applicationContext) }
    val faUi = rememberPersianUi()
    val addedFmt = stringResource(R.string.import_summary_added)
    val dupFmt = stringResource(R.string.import_summary_duplicates)
    val failedFmt = stringResource(R.string.import_summary_failed)
    val restoredFmt = stringResource(R.string.import_summary_restored)
    val countFmt = stringResource(R.string.collection_count)

    // WPF parity: import books straight into a collection (CollectionAdd).
    var importTarget by remember { mutableStateOf<String?>(null) }
    // Import progress, feeding the SAME shared dialog as the library
    // screen: this screen used to show a bare spinner with no stage
    // and no Cancel at all, so an import started here could not be
    // stopped except by killing the app.
    var isImporting by remember { mutableStateOf(false) }
    var importJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var importStage by remember { mutableStateOf<String?>(null) }
    var importFileName by remember { mutableStateOf<String?>(null) }
    var importFileIndex by remember { mutableStateOf(0) }
    var importFileTotal by remember { mutableStateOf(1) }
    // Duplicate-overwrite confirmation (shared dialog with the library
    // screen): this screen used to toast "N duplicates skipped" and
    // never ask, so a duplicate picked here could never be overwritten.
    var pendingDuplicates by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pendingDuplicateNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingDuplicateBookIds by remember { mutableStateOf<List<String?>>(emptyList()) }
    // Collection the pending duplicates were picked for: the overwrite
    // must land them in the same collection.
    var pendingDuplicateTarget by remember { mutableStateOf<String?>(null) }
    val pdfPasswordPrompt = rememberPdfPasswordPrompt()
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val target = importTarget
        importTarget = null
        if (uris.isNotEmpty() && target != null) {
            isImporting = true
            importStage = null
            importFileName = null
            importFileIndex = 0
            importFileTotal = uris.size
            scope.launch {
                importJob = currentCoroutineContext()[kotlinx.coroutines.Job]
                try {
                    val summary = viewModel.importMultiple(
                        uris,
                        passwordProvider = pdfPasswordPrompt.provider,
                        onStage = { importStage = it },
                        onFile = { index, name ->
                            importFileIndex = index
                            importFileName = name
                        }
                    )
                    if (summary.addedNames.isNotEmpty()) {
                        val all = viewModel.books.first()
                        for (key in summary.addedNames) {
                            all.firstOrNull { it.originalFileName?.lowercase() == key }
                                ?.let { viewModel.setCollection(it, target) }
                        }
                    }
                    // Duplicates ask first (shared dialog below) instead
                    // of silently skipping: the toast then covers only
                    // the added/restored/failed part, like the library tab.
                    val showDuplicateDialog =
                        summary.duplicates > 0 && summary.duplicateUris.isNotEmpty()
                    if (showDuplicateDialog) {
                        pendingDuplicates = summary.duplicateUris
                        pendingDuplicateNames = summary.duplicateNames
                        pendingDuplicateBookIds = summary.duplicateBookIds
                        pendingDuplicateTarget = target
                    }
                    val parts = mutableListOf<String>()
                    if (summary.added > 0) parts.add(addedFmt.format(summary.added).localizedDigits(faUi))
                    if (summary.duplicates > 0 && !showDuplicateDialog) {
                        parts.add(dupFmt.format(summary.duplicates).localizedDigits(faUi))
                    }
                    if (summary.progressRestored > 0) parts.add(restoredFmt.format(summary.progressRestored).localizedDigits(faUi))
                    if (summary.failed > 0) {
                        val base = failedFmt.format(summary.failed).localizedDigits(faUi)
                        val sepC = if (java.util.Locale.getDefault().language.startsWith("en")) ", " else "، "
                        val shown = summary.failedDetails.take(3)
                            .joinToString(sepC) { "${it.name}: ${it.reason}" }
                        parts.add(if (summary.failedDetails.isEmpty()) base else "$base ($shown)")
                    }
                    if (parts.isNotEmpty()) {
                        Toast.makeText(
                            context,
                            parts.joinToString(
                                if (java.util.Locale.getDefault().language.startsWith("en")) ", " else "، "
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ImportException) {
                    // Single-file imports rethrow: without this catch
                    // the failure escaped the launch and crashed the
                    // app (the library tab already caught it).
                    // Localized message only (raw English cause
                    // detail removed, same as the library tab).
                    Toast.makeText(
                        context, e.messageFa, Toast.LENGTH_LONG
                    ).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.import_error_generic),
                        Toast.LENGTH_LONG
                    ).show()
                } finally {
                    importJob = null
                    importStage = null
                    importFileName = null
                    importFileIndex = 0
                    isImporting = false
                    pdfPasswordPrompt.dismissPending()
                }
            }
        }
    }

    if (isImporting) {
        ImportProgressDialog(
            fileName = importFileName,
            fileIndex = importFileIndex,
            fileTotal = importFileTotal,
            stage = importStage,
            onCancel = { importJob?.cancel() }
        )
    }

    PdfPasswordDialog(pdfPasswordPrompt)

    // Duplicate import: the overwrite confirmation (shared dialog with
    // the library screen). Overwritten books join the same collection
    // the duplicates were picked for, like a fresh import would.
    if (pendingDuplicates.isNotEmpty()) {
        DuplicateOverwriteDialog(
            names = pendingDuplicateNames,
            onDismiss = {
                pendingDuplicates = emptyList()
                pendingDuplicateNames = emptyList()
                pendingDuplicateBookIds = emptyList()
                pendingDuplicateTarget = null
            },
            onConfirm = {
                val uris = pendingDuplicates
                val existingIds = pendingDuplicateBookIds
                val target = pendingDuplicateTarget
                pendingDuplicates = emptyList()
                pendingDuplicateNames = emptyList()
                pendingDuplicateBookIds = emptyList()
                pendingDuplicateTarget = null
                scope.launch {
                    isImporting = true
                    importStage = null
                    importFileName = null
                    importFileIndex = 0
                    importFileTotal = uris.size
                    importJob = currentCoroutineContext()[kotlinx.coroutines.Job]
                    try {
                        val summary = viewModel.overwriteDuplicates(
                            uris,
                            existingIds = existingIds,
                            passwordProvider = pdfPasswordPrompt.provider,
                            onStage = { importStage = it },
                            onFile = { index, name ->
                                importFileIndex = index
                                importFileName = name
                            }
                        )
                        if (target != null && summary.addedNames.isNotEmpty()) {
                            val all = viewModel.books.first()
                            for (key in summary.addedNames) {
                                all.firstOrNull { it.originalFileName?.lowercase() == key }
                                    ?.let { viewModel.setCollection(it, target) }
                            }
                        }
                        val parts = mutableListOf<String>()
                        if (summary.added > 0) parts.add(addedFmt.format(summary.added).localizedDigits(faUi))
                        if (summary.progressRestored > 0) parts.add(restoredFmt.format(summary.progressRestored).localizedDigits(faUi))
                        if (summary.failed > 0) {
                            val base = failedFmt.format(summary.failed).localizedDigits(faUi)
                            val sepC = if (java.util.Locale.getDefault().language.startsWith("en")) ", " else "، "
                            val shown = summary.failedDetails.take(3)
                                .joinToString(sepC) { "${it.name}: ${it.reason}" }
                            parts.add(if (summary.failedDetails.isEmpty()) base else "$base ($shown)")
                        }
                        if (parts.isNotEmpty()) {
                            Toast.makeText(
                                context,
                                parts.joinToString(
                                    if (java.util.Locale.getDefault().language.startsWith("en")) ", " else "، "
                                ),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } finally {
                        importJob = null
                        importStage = null
                        importFileName = null
                        importFileIndex = 0
                        isImporting = false
                        pdfPasswordPrompt.dismissPending()
                    }
                }
            }
        )
    }

    // Top safe area: the header must not collide with the status bar.
    Column(modifier = Modifier.statusBarsPadding()) {
        if (onBack != null) {
            Row(modifier = Modifier.padding(horizontal = 4.dp)) {
                TextButton(onClick = onBack) {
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
                Text(
                    if (selected == null) stringResource(R.string.library_collections) else selected!!,
                    modifier = Modifier.align(Alignment.CenterVertically).weight(1f),
                    // Explicit color: outside any Surface/button there is
                    // no LocalContentColor provider here, so an uncolored
                    // Text falls back to black on the dark background.
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
                // Upstream parity: manually create a collection (may stay empty).
                TextButton(onClick = { createOpen = true }) {
                    AppIcon(AppIconKind.Plus, tint = LocalContentColor.current, size = 14.dp, strokeWidth = 2f)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.new_collection))
                }
            }
        }
        if (selected == null) {
            if (collections.isEmpty()) {
                Text(
                    stringResource(R.string.collections_empty_hint),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Upstream status tab parity: the 5 ready-made status
            // collections group under a «وضعیت کتاب» header, in the
            // upstream order; the user's own collections follow.
            // Partitioned once per collections emission, not on
            // every recomposition (the preset sort scanned the
            // preset table per name each time).
            val (statusCollections, otherCollections) = remember(collections) {
                val status = collections
                    .filter { it in CollectionManager.STATUS_PRESET_NAMES }
                    .sortedBy { name ->
                        CollectionManager.STATUS_PRESETS.indexOfFirst {
                            it.first == name || it.second == name
                        }
                    }
                status to collections.filter {
                    it !in CollectionManager.STATUS_PRESET_NAMES
                }
            }
            @Composable
            fun CollectionCard(name: String) {
                val count = collectionCounts[name] ?: 0
                Card(
                    onClick = { selected = name },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(name, modifier = Modifier.weight(1f))
                            // WPF CollectionRow.CountText parity: «N کتاب» / «خالی».
                            Text(
                                if (count == 0) stringResource(R.string.collection_empty)
                                else countFmt.format(count).localizedDigits(faUi)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = {
                                importTarget = name
                                importPicker.launch(
                                    SUPPORTED_BOOK_MIME_TYPES
                                )
                            }) {
                                Text(stringResource(R.string.add_book))
                            }
                            TextButton(onClick = { renameTarget = name }) {
                                Text(stringResource(R.string.rename))
                            }
                            TextButton(onClick = { deleteTarget = name }) {
                                Text(stringResource(R.string.delete))
                            }
                        }
                    }
                }
            }
            LazyColumn {
                if (statusCollections.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.book_status),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(statusCollections, key = { it }) { name -> CollectionCard(name) }
                }
                items(otherCollections, key = { it }) { name -> CollectionCard(name) }
            }
        } else {
            val name = selected!!
            // Remembered flow: a fresh byCollection() instance on
            // every recomposition restarted collection (and reset
            // to the empty initial) each time.
            val inCollection by remember(name) { viewModel.byCollection(name) }
                .collectAsState(initial = emptyList())
            // WPF CollectionWindow header parity: «N جلد · M بخش · K جلد تموم‌شده»
            // + average progress + «continue» opening the in-progress book.
            // One remembered pass instead of three scans per recomposition.
            val (doneCount, chapterCount, avgProgress) = remember(inCollection) {
                Triple(
                    inCollection.count { isCompleted(it) },
                    inCollection.sumOf { it.totalChapters },
                    if (inCollection.isNotEmpty()) {
                        inCollection.sumOf { progressPercent(it) } /
                            inCollection.size / 100.0
                    } else 0.0
                )
            }
            val toContinue = remember(inCollection) {
                inCollection.filter { isInProgress(it) }
                    .maxByOrNull { it.lastOpenedDate ?: "" }
                    ?: inCollection.firstOrNull { !isCompleted(it) }
                    ?: inCollection.firstOrNull()
            }
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    stringResource(
                        R.string.collection_stats,
                        inCollection.size, chapterCount, doneCount
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { avgProgress.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { toContinue?.let { onOpenBook(it.id) } },
                        enabled = toContinue != null
                    ) {
                        Text(stringResource(R.string.continue_reading))
                    }
                    TextButton(onClick = {
                        importTarget = name
                        importPicker.launch(SUPPORTED_BOOK_MIME_TYPES)
                    }) {
                        Text(stringResource(R.string.add_book))
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                items(inCollection, key = { it.id }) { book ->
                    Column(
                        modifier = Modifier.combinedClickable(
                            onClick = { onOpenBook(book.id) },
                            onLongClick = { assignTarget = book }
                        )
                    ) {
                        BookCard(
                            book = book,
                            title = titleMap[book.id] ?: book.title,
                            onClick = { onOpenBook(book.id) }
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { scope.launch { viewModel.toggleFavorite(book) } }
                            ) {
                                AppIcon(
                                    AppIconKind.Heart,
                                    tint = MaterialTheme.colorScheme.primary,
                                    size = 17.dp,
                                    filled = book.isFavorite
                                )
                            }
                            TextButton(
                                onClick = { scope.launch { viewModel.togglePin(book) } }
                            ) {
                                AppIcon(
                                    AppIconKind.Pin,
                                    tint = MaterialTheme.colorScheme.primary,
                                    size = 17.dp,
                                    filled = book.pinnedAt != null
                                )
                            }
                            TextButton(onClick = { resetTarget = book }) {
                                // Like the WPF restart prompt.
                                Text(stringResource(R.string.start_over_button))
                            }
                            TextButton(onClick = { removeTarget = book }) {
                                Text(stringResource(R.string.remove_book))
                            }
                        }
                    }
                }
            }
        }
    }

    assignTarget?.let { target ->
        AssignCollectionDialog(
            current = target.collectionName,
            collections = collections,
            onDismiss = { assignTarget = null },
            onSave = { newName ->
                scope.launch {
                    viewModel.setCollection(target, newName)
                    assignTarget = null
                }
            }
        )
    }

    if (createOpen) {
        CreateCollectionDialog(
            onDismiss = { createOpen = false },
            onSave = { name ->
                scope.launch {
                    val result = runCatching { viewModel.createCollection(name) }
                    createOpen = false
                    if (!result.isSuccess) {
                        val msgRes = (result.exceptionOrNull() as? CollectionException)?.resId
                            ?: R.string.collection_create_failed
                        Toast.makeText(
                            context,
                            context.getString(msgRes),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    renameTarget?.let { old ->
        RenameCollectionDialog(
            current = old,
            onDismiss = { renameTarget = null },
            onSave = { newName ->
                scope.launch {
                    val result = runCatching { viewModel.renameCollection(old, newName) }
                    renameTarget = null
                    if (result.isSuccess) {
                        if (selected == old) selected = newName.trim().ifBlank { old }
                    } else {
                        // Don't pretend the rename worked: tell the user.
                        val msgRes = (result.exceptionOrNull() as? CollectionException)?.resId
                            ?: R.string.collection_rename_failed
                        Toast.makeText(
                            context,
                            context.getString(msgRes),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }

    deleteTarget?.let { name ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.remove_from_collection)) },
            text = { Text(name) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        viewModel.deleteCollection(name)
                        deleteTarget = null
                        if (selected == name) selected = null
                    }
                }) {
                    Text(stringResource(R.string.yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.no))
                }
            }
        )
    }

    resetTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { resetTarget = null },
            title = { Text(stringResource(R.string.start_over)) },
            // Mirrors the WPF restart prompt: progress resets to zero.
            text = { Text(stringResource(R.string.reset_progress_message)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        viewModel.resetProgress(target)
                        resetTarget = null
                    }
                }) {
                    Text(stringResource(R.string.yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { resetTarget = null }) {
                    Text(stringResource(R.string.no))
                }
            }
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text(stringResource(R.string.remove_book)) },
            // Unlike WPF (which keeps the file), mobile removes the EPUB
            // file and the cover when unreferenced — the text says so.
            text = {
                Text(
                    stringResource(
                        R.string.remove_book_confirm_message,
                        titleMap[target.id] ?: target.title
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        // Persist pending first (like library
                        // delete-Undo): process death mid-remove is
                        // finished by the leftover-delete pass on
                        // next launch, not left half-deleted.
                        prefs.setPendingDeleteIds(prefs.getPendingDeleteIds() + target.id)
                        viewModel.removeBook(target)
                        prefs.setPendingDeleteIds(prefs.getPendingDeleteIds() - target.id)
                        removeTarget = null
                    }
                }) {
                    Text(stringResource(R.string.yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) {
                    Text(stringResource(R.string.no))
                }
            }
        )
    }
}

@Composable
private fun RenameCollectionDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(current) }
    var error by remember { mutableStateOf<String?>(null) }
    val blankErr = stringResource(R.string.collection_name_blank)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_collection)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.new_collection_name)) },
                    singleLine = true
                )
                error?.let {
                    Text(text = it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isBlank()) {
                    error = blankErr
                } else {
                    onSave(text.trim())
                }
            }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/**
 * Upstream NameInputWindow parity: dialog for creating a collection,
 * with inline validation (won't close until the name is valid).
 */
@Composable
private fun CreateCollectionDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val blankErr = stringResource(R.string.collection_name_blank)
    val tooLongErr = stringResource(R.string.collection_name_too_long)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_collection)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.new_collection_name)) },
                    singleLine = true
                )
                error?.let {
                    Text(text = it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isBlank()) {
                    error = blankErr
                } else if (text.trim().length > 60) {
                    error = tooLongErr
                } else {
                    onSave(text.trim())
                }
            }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
internal fun AssignCollectionDialog(
    current: String?,
    collections: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit
) {
    // Pick first: tap an existing collection to assign at once,
    // or "New collection" for a typed name (the old dialog).
    // With no collections yet there is nothing to pick, so the
    // dialog opens straight on the name field, exactly as before.
    // The save path is unchanged: a typed name (even blank, which
    // unassigns, as before) goes to onSave untouched.
    var creating by remember { mutableStateOf(collections.isEmpty()) }
    var text by remember { mutableStateOf(current ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.collection)) },
        text = {
            if (creating) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.new_collection_name)) },
                    singleLine = true
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(collections) { name ->
                        TextButton(
                            onClick = { onSave(name) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                name,
                                modifier = Modifier.weight(1f)
                            )
                            if (name == current) {
                                AppIcon(
                                    AppIconKind.Check,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    size = 14.dp
                                )
                            }
                        }
                    }
                    item {
                        TextButton(
                            onClick = { creating = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AppIcon(
                                AppIconKind.Plus,
                                tint = LocalContentColor.current,
                                size = 14.dp,
                                strokeWidth = 2f
                            )
                            Text(
                                stringResource(R.string.new_collection),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = { onSave(text) }) {
                    Text(stringResource(R.string.save))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
