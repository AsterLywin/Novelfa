package com.novelfa.reader.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.novelfa.reader.R
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind

/**
 * The ONE import progress dialog, shared by the library and the
 * collections screens (they used to have two different ones: the
 * library's had a stage line and a Cancel button, the collections'
 * was a bare spinner with no way out at all, so the same import
 * looked and behaved differently depending on which tab started it).
 *
 * Styled like Novelfa's own Card dialogs (first-run guide, character
 * sheet) instead of a bare Material AlertDialog: accent icon, title,
 * the file actually being imported, "file N of M" for batches, and
 * the importer's live stage in plain words. The stage is a key, not
 * a pre-built sentence, so the dialog and the importer can never
 * drift apart again: a stage the importer never reports cannot be
 * shown, and a stage it does report is mapped here in one place.
 *
 * Cancel only cancels the import job (see the callers): the dialog
 * itself is not dismissible by back press or outside tap, so a stray
 * tap can never silently orphan a running import.
 */
@Composable
internal fun ImportProgressDialog(
    /** Original file name of the file currently importing, if known. */
    fileName: String?,
    /** 1-based index of the file currently importing. */
    fileIndex: Int,
    /** Total files in this import batch. */
    fileTotal: Int,
    /** Importer stage key: "copy", "decrypt", "validate", "parse", "save". */
    stage: String?,
    onCancel: () -> Unit
) {
    Dialog(onDismissRequest = {}) {
        Card {
            Column(modifier = Modifier.padding(20.dp)) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(
                        AppIconKind.Download,
                        tint = MaterialTheme.colorScheme.primary,
                        size = 28.dp
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.import_in_progress),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (fileName != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    // Mixed-type batches used to show only the name,
                    // so "book.zip" next to "book.epub" read as the
                    // same import twice. The format label (from the
                    // name only — the importer still validates the
                    // content) names what each file actually is.
                    val formatRes = when (importFormatOfFileName(fileName)) {
                        ImportFileFormat.EPUB -> R.string.import_format_epub
                        ImportFileFormat.PDF -> R.string.import_format_pdf
                        ImportFileFormat.TXT -> R.string.import_format_txt
                        ImportFileFormat.MARKDOWN -> R.string.import_format_markdown
                        ImportFileFormat.WORD -> R.string.import_format_word
                        ImportFileFormat.CBZ -> R.string.import_format_cbz
                        ImportFileFormat.ZIP -> R.string.import_format_zip
                        ImportFileFormat.CBR -> R.string.import_format_cbr
                        ImportFileFormat.RAR -> R.string.import_format_rar
                        ImportFileFormat.FB2 -> R.string.import_format_fb2
                        ImportFileFormat.RTF -> R.string.import_format_rtf
                        ImportFileFormat.CB7 -> R.string.import_format_cb7
                        ImportFileFormat.SEVEN_Z -> R.string.import_format_7z
                        ImportFileFormat.CBT -> R.string.import_format_cbt
                        ImportFileFormat.TAR -> R.string.import_format_tar
                        ImportFileFormat.MOBI -> R.string.import_format_mobi
                        ImportFileFormat.AZW3 -> R.string.import_format_azw3
                        ImportFileFormat.UNKNOWN -> null
                    }
                    if (formatRes != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(formatRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (fileTotal > 1) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.import_progress_file, fileIndex, fileTotal),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                val stageText = when (stage) {
                    "copy" -> stringResource(R.string.import_stage_copy)
                    "decrypt" -> stringResource(R.string.import_stage_decrypt)
                    "validate" -> stringResource(R.string.import_stage_validate)
                    "parse" -> stringResource(R.string.import_stage_parse)
                    "save" -> stringResource(R.string.import_stage_save)
                    else -> null
                }
                if (stageText != null) {
                    Text(
                        text = stageText,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = stringResource(R.string.import_large_files_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        }
    }
}

/**
 * The ONE duplicate-overwrite confirmation dialog, shared by the
 * library and the collections screens: the library screen used to
 * carry its own copy and the collections screen had none at all, so
 * the same duplicate asked in one tab and silently skipped in the
 * other. The dialog only asks; each caller runs its own overwrite
 * flow (the library's snackbar summary, the collections' toast plus
 * assigning the overwritten books to the target collection).
 */
@Composable
internal fun DuplicateOverwriteDialog(
    /** Display names of the skipped duplicates (first 5 shown). */
    names: List<String>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.duplicate_file_title)) },
        text = {
            Column {
                Text(stringResource(R.string.duplicate_file_message))
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    names.take(5).joinToString("\n"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (names.size > 5) {
                    Text(
                        "… +${names.size - 5}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.yes_overwrite)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.no)) }
        }
    )
}
