package com.novelfa.reader.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.novelfa.reader.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quote-card preview: the exact bitmap that will be shared/saved,
 * a style selector (cover style only when the book has a cover),
 * Share and Save actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuoteCardDialog(
    data: QuoteCardData,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onFailed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var style by remember { mutableStateOf(QuoteCardStyle.MIDNIGHT) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var speaker by remember { mutableStateOf(data.speaker) }
    // In-dialog save feedback: a snackbar would render behind
    // this Dialog window and never be seen (phone report
    // 2026-12-13: tapping Save showed nothing at all).
    var feedback by remember { mutableStateOf<String?>(null) }
    val savedMsg = stringResource(R.string.quote_card_saved)
    val failedMsg = stringResource(R.string.quote_card_failed)
    // Book title is shown prefilled and fully editable: change it
    // or clear it to leave it off the card (Aster 2026-12-13).
    var bookTitle by remember { mutableStateOf(data.bookTitle) }
    // Marker decorating the second line (dash by default).
    var marker by remember { mutableStateOf(data.speakerMarker) }

    LaunchedEffect(style, data, speaker, bookTitle, marker) {
        bitmap = withContext(Dispatchers.Default) {
            runCatching {
                QuoteCard.render(
                    context,
                    data.copy(
                        speaker = speaker, bookTitle = bookTitle,
                        speakerMarker = marker
                    ),
                    style
                )
            }.getOrNull()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(20.dp)) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1080f / 1350f)
                        .clip(RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = bitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.quote_card_title),
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
                OutlinedTextField(
                    value = bookTitle,
                    onValueChange = { bookTitle = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.quote_card_book)) },
                    placeholder = {
                        Text(stringResource(R.string.quote_card_book_hint))
                    }
                )
                OutlinedTextField(
                    value = speaker,
                    onValueChange = { speaker = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.quote_card_speaker)) },
                    placeholder = {
                        Text(stringResource(R.string.quote_card_speaker_hint))
                    }
                )
                // Marker for the second line: dash, sparkle, quote
                // mark, guillemets, bullet, or none.
                Text(
                    text = stringResource(R.string.quote_card_marker),
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge
                )
                // FlowRow, not Row: six chips overflow the dialog
                // width, and in a plain Row the last chip ("None")
                // got squeezed into the leftover width, wrapped its
                // label into a tall column and inflated the row —
                // the huge empty gap under the chips (phone report
                // 2026-12-13). Wrapping to a second line is right.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (m in QUOTE_SPEAKER_MARKERS) {
                        FilterChip(
                            selected = marker == m,
                            onClick = { marker = m },
                            label = {
                                Text(
                                    if (m.isEmpty()) {
                                        stringResource(R.string.quote_card_marker_none)
                                    } else {
                                        m
                                    }
                                )
                            }
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StyleChip(R.string.quote_card_style_midnight, style == QuoteCardStyle.MIDNIGHT) {
                        style = QuoteCardStyle.MIDNIGHT
                    }
                    StyleChip(R.string.quote_card_style_paper, style == QuoteCardStyle.PAPER) {
                        style = QuoteCardStyle.PAPER
                    }
                    StyleChip(R.string.quote_card_style_crimson, style == QuoteCardStyle.CRIMSON) {
                        style = QuoteCardStyle.CRIMSON
                    }
                    if (!data.coverPath.isNullOrBlank()) {
                        StyleChip(R.string.quote_card_style_cover, style == QuoteCardStyle.COVER) {
                            style = QuoteCardStyle.COVER
                        }
                    }
                }
                feedback?.let { msg ->
                    Text(
                        text = msg,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.close))
                    }
                    Box(modifier = Modifier.weight(1f))
                    OutlinedButton(
                        enabled = bitmap != null,
                        onClick = {
                            val bmp = bitmap ?: return@OutlinedButton
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) {
                                    QuoteCard.saveToGallery(context, bmp)
                                }
                                feedback = if (uri != null) savedMsg else failedMsg
                                if (uri != null) onSaved() else onFailed()
                            }
                        }
                    ) {
                        Text(stringResource(R.string.quote_card_save))
                    }
                    Button(
                        enabled = bitmap != null,
                        onClick = {
                            val bmp = bitmap ?: return@Button
                            scope.launch {
                                val intent = withContext(Dispatchers.IO) {
                                    QuoteCard.shareIntent(context, bmp)
                                }
                                if (intent != null) {
                                    runCatching {
                                        context.startActivity(
                                            android.content.Intent.createChooser(intent, null)
                                        )
                                    }
                                } else {
                                    feedback = failedMsg
                                    onFailed()
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.quote_card_share))
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleChip(labelRes: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(labelRes)) }
    )
}
