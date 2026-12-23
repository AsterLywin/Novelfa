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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.novelfa.reader.R
import com.novelfa.reader.data.FontStore
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.theme.ThemePreviewCard
import com.novelfa.reader.theme.Themes
import com.novelfa.reader.theme.characterPages
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Gear settings panel of the text reader, extracted from ReaderScreen.
// The caller owns the open/closed guard (this is only composed while
// the panel is open and a book is loaded, exactly as the inline block
// was), the pending-settings holder and every ReaderScreen state write
// behind the callbacks; the panel body below is the exact UI
// ReaderScreen used to inline, including its local expanded-row /
// font-family / margin state. `rev` is read (and discarded) exactly as
// before: it is the reader's recomposition tick for ViewModel fields
// that are not Compose state, and onRevIncrement is its bump.

@Composable
internal fun ReaderSettingsPanel(
    v: ReaderViewModel,
    rev: Int,
    settingsPanelOpen: Boolean,
    context: Context,
    modeNow: ReadingMode,
    faUi: Boolean,
    scope: CoroutineScope,
    prefs: PrefsStore,
    bookId: String,
    snackbar: SnackbarHostState,
    themeErr: String,
    fontMinMsg: String,
    fontMaxMsg: String,
    pendingSettings: PendingReaderSettings,
    smartAutoScrollMode: String,
    etaMinutes: Int?,
    onDismiss: () -> Unit,
    onSetMode: (ReadingMode) -> Unit,
    onPageHtmlChange: (String) -> Unit,
    onPageBaseChange: (String?) -> Unit,
    onRevIncrement: () -> Unit,
    onApplySettingsChange: (ReaderViewModel) -> Unit,
    onApplyFootnoteDisplay: suspend (ReaderViewModel, Boolean) -> Unit,
    onAutoScrollRunningChange: (Boolean) -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    rev
    var expandedRow by remember { mutableStateOf<String?>(null) }
    var panelFamilies by remember { mutableStateOf(emptyList<String>()) }
    var lastMargin by remember {
        mutableIntStateOf(v.sideMargin.takeIf { it > 0 } ?: 24)
    }
    LaunchedEffect(settingsPanelOpen) {
        panelFamilies = withContext(Dispatchers.IO) {
            FontStore(context).list()
                .map { it.nameWithoutExtension }
                .filter { it.isNotBlank() }
                .distinct()
        }
    }
    val allThemes = remember { Themes.ALL + characterPages() }
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp)
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    stringResource(R.string.reader_settings_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 2.dp)
                )

                @Composable
                fun panelRow(
                    key: String,
                    label: String,
                    value: String,
                    icon: AppIconKind? = when (key) { "mode" -> if (modeNow == ReadingMode.PAGED_HORIZONTAL) AppIconKind.DualPage else AppIconKind.FitPage; "font" -> AppIconKind.Font; "spacing" -> AppIconKind.Spacing; "autoscroll" -> AppIconKind.Scroll; "theme" -> AppIconKind.Sparkle; else -> null },
                    content: @Composable () -> Unit
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable {
                                    expandedRow = if (expandedRow == key) null else key
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (icon != null) {
                                AppIcon(
                                    icon,
                                    tint = MaterialTheme.colorScheme.primary,
                                    size = 20.dp
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    value,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                Modifier.graphicsLayer {
                                    rotationZ = if (expandedRow == key) 180f else 0f
                                }
                            ) {
                                AppIcon(
                                    AppIconKind.ChevronDown,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 18.dp
                                )
                            }
                        }
                        if (expandedRow == key) content()
                    }
                }

                @Composable
                fun optionRow(label: String, selected: Boolean, onClick: () -> Unit) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                        .copy(alpha = 0.4f)
                                } else Color.Transparent
                            )
                            .clickable { onClick() }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            AppIcon(
                                AppIconKind.Check,
                                tint = MaterialTheme.colorScheme.primary, size = 16.dp
                            )
                        }
                    }
                }

                @Composable
                fun stepperRow(
                    label: String,
                    value: String,
                    onMinus: () -> Unit,
                    onPlus: () -> Unit
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant
                                    .copy(alpha = 0.45f)
                            )
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant
                                        .copy(alpha = 0.6f),
                                    RoundedCornerShape(50)
                                )
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onMinus,
                                modifier = Modifier.size(36.dp)
                            ) {
                                AppIcon(
                                    AppIconKind.Minus,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    size = 16.dp
                                )
                            }
                            Text(
                                value,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 44.dp)
                            )
                            IconButton(
                                onClick = onPlus,
                                modifier = Modifier.size(36.dp)
                            ) {
                                AppIcon(
                                    AppIconKind.Plus,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    size = 16.dp
                                )
                            }
                        }
                    }
                }

                panelRow(
                    "mode",
                    stringResource(R.string.reader_page_turn),
                    stringResource(
                        if (modeNow == ReadingMode.PAGED_HORIZONTAL) R.string.mode_horizontal
                        else R.string.mode_vertical_continuous
                    )
                ) {
                    optionRow(
                        stringResource(R.string.mode_horizontal),
                        modeNow == ReadingMode.PAGED_HORIZONTAL
                    ) { onSetMode(ReadingMode.PAGED_HORIZONTAL); expandedRow = null }
                    optionRow(
                        stringResource(R.string.mode_vertical_continuous),
                        modeNow == ReadingMode.CONTINUOUS_VERTICAL
                    ) { onSetMode(ReadingMode.CONTINUOUS_VERTICAL); expandedRow = null }
                }

                panelRow(
                    "theme",
                    stringResource(R.string.reader_color_mode),
                    ReaderViewModel.themeDisplayName(v.theme.key, !faUi)
                ) {
                    // Palette swatches (bg + text + accent
                    // preview, selected ring) — same cards
                    // as the theme dialog, not a text list.
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(330.dp)
                            .padding(top = 10.dp)
                    ) {
                        items(allThemes, key = { it.key }) { t ->
                            ThemePreviewCard(
                                theme = t,
                                selected = t.key == v.theme.key,
                                onClick = {
                                    scope.launch {
                                        if (v.applyTheme(t)) {
                                            onPageHtmlChange(v.html)
                                            onPageBaseChange(v.baseUrl)
                                            onRevIncrement()
                                            withContext(Dispatchers.IO) {
                                                prefs.setReaderTheme(bookId, t.key)
                                            }
                                        } else {
                                            snackbar.showSnackbar(themeErr)
                                        }
                                    }
                                    expandedRow = null
                                }
                            )
                        }
                    }
                }

                panelRow(
                    "font",
                    stringResource(R.string.reader_font_type),
                    v.fontFamily.ifBlank { stringResource(R.string.reader_font_default) }
                ) {
                    if (panelFamilies.isEmpty()) {
                        Text(
                            stringResource(R.string.reader_no_fonts),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        Column(
                            modifier = Modifier.heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            panelFamilies.forEach { family ->
                                optionRow(family, family == v.fontFamily) {
                                    scope.launch {
                                        val files = withContext(Dispatchers.IO) {
                                            FontStore(context).list().filter {
                                                it.nameWithoutExtension.contains(
                                                    family, ignoreCase = true
                                                )
                                            }
                                        }
                                        if (v.changeFontFamily(family, files)) {
                                            onPageHtmlChange(v.html)
                                            onPageBaseChange(v.baseUrl)
                                            onRevIncrement()
                                        }
                                    }
                                    expandedRow = null
                                }
                            }
                        }
                    }
                }

                // Settings steppers: live JS apply per tap,
                // debounced persistence, NO document reload
                // (see PendingReaderSettings). Displayed
                // values are pending ?: ViewModel.
                stepperRow(
                    stringResource(R.string.reader_font_size),
                    (pendingSettings.fontSize ?: v.fontSize)
                        .toString().localizedDigits(faUi),
                    onMinus = {
                        val cur = pendingSettings.fontSize ?: v.fontSize
                        if (cur <= 10) {
                            scope.launch { snackbar.showSnackbar(fontMinMsg) }
                        } else {
                            pendingSettings.fontSize = cur - 2
                            onApplySettingsChange(v)
                        }
                    },
                    onPlus = {
                        val cur = pendingSettings.fontSize ?: v.fontSize
                        if (cur >= 72) {
                            scope.launch { snackbar.showSnackbar(fontMaxMsg) }
                        } else {
                            pendingSettings.fontSize = cur + 2
                            onApplySettingsChange(v)
                        }
                    }
                )

                stepperRow(
                    stringResource(R.string.line_spacing),
                    String.format(
                        Locale.US, "%.1f",
                        pendingSettings.lineHeight ?: v.lineHeight
                    ).localizedDigits(faUi),
                    onMinus = {
                        pendingSettings.lineHeight =
                            ((pendingSettings.lineHeight ?: v.lineHeight) - 0.1)
                                .coerceIn(1.2, 3.0)
                        onApplySettingsChange(v)
                    },
                    onPlus = {
                        pendingSettings.lineHeight =
                            ((pendingSettings.lineHeight ?: v.lineHeight) + 0.1)
                                .coerceIn(1.2, 3.0)
                        onApplySettingsChange(v)
                    }
                )

                stepperRow(
                    stringResource(R.string.paragraph_spacing),
                    String.format(
                        Locale.US, "%.1f",
                        pendingSettings.paragraphSpacing ?: v.paragraphSpacing
                    ).localizedDigits(faUi),
                    onMinus = {
                        pendingSettings.paragraphSpacing =
                            ((pendingSettings.paragraphSpacing
                                ?: v.paragraphSpacing) - 0.1)
                                .coerceIn(0.0, 2.5)
                        onApplySettingsChange(v)
                    },
                    onPlus = {
                        pendingSettings.paragraphSpacing =
                            ((pendingSettings.paragraphSpacing
                                ?: v.paragraphSpacing) + 0.1)
                                .coerceIn(0.0, 2.5)
                        onApplySettingsChange(v)
                    }
                )

                panelRow(
                    "footnote",
                    stringResource(R.string.footnote_display),
                    stringResource(
                        if (v.footnotePopup) R.string.footnote_display_popup
                        else R.string.footnote_display_navigate
                    )
                ) {
                    optionRow(
                        stringResource(R.string.footnote_display_popup),
                        v.footnotePopup
                    ) {
                        scope.launch { onApplyFootnoteDisplay(v, true) }
                        expandedRow = null
                    }
                    optionRow(
                        stringResource(R.string.footnote_display_navigate),
                        !v.footnotePopup
                    ) {
                        scope.launch { onApplyFootnoteDisplay(v, false) }
                        expandedRow = null
                    }
                }

                panelRow(
                    "autoscroll",
                    stringResource(R.string.smart_autoscroll),
                    stringResource(
                        when (smartAutoScrollMode) {
                            "step" -> R.string.smart_autoscroll_step
                            "smooth" -> R.string.smart_autoscroll_smooth
                            else -> R.string.smart_autoscroll_off
                        }
                    )
                ) {
                    optionRow(
                        stringResource(R.string.smart_autoscroll_off),
                        smartAutoScrollMode == "off"
                    ) {
                        scope.launch { prefs.setSmartAutoScrollMode("off") }
                        onAutoScrollRunningChange(false)
                        expandedRow = null
                    }
                    optionRow(
                        stringResource(R.string.smart_autoscroll_step),
                        smartAutoScrollMode == "step"
                    ) {
                        scope.launch { prefs.setSmartAutoScrollMode("step") }
                        onAutoScrollRunningChange(true)
                        expandedRow = null
                    }
                    optionRow(
                        stringResource(R.string.smart_autoscroll_smooth),
                        smartAutoScrollMode == "smooth"
                    ) {
                        scope.launch { prefs.setSmartAutoScrollMode("smooth") }
                        onAutoScrollRunningChange(true)
                        expandedRow = null
                    }
                    etaMinutes?.let { mins ->
                        if (mins > 0) {
                            Text(
                                stringResource(R.string.smart_eta_section, mins)
                                    .localizedDigits(faUi),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.reader_page_margin),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = (pendingSettings.sideMargin
                            ?: v.sideMargin) > 0,
                        onCheckedChange = { on ->
                            if (on) {
                                pendingSettings.sideMargin = lastMargin
                            } else {
                                val cur = pendingSettings.sideMargin
                                    ?: v.sideMargin
                                if (cur > 0) lastMargin = cur
                                pendingSettings.sideMargin = 0
                            }
                            onApplySettingsChange(v)
                        }
                    )
                }

                // Top safe area extra padding (dp): the
                // automatic camera/status-bar clearance always
                // applies; this slider adds the user's own gap.
                val topExtra by prefs.readerTopExtraPadding
                    .collectAsState(initial = 0)
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.reader_top_padding),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            topExtra.toString().localizedDigits(faUi),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        stringResource(R.string.reader_top_padding_desc),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = topExtra.toFloat(),
                        onValueChange = { v ->
                            scope.launch {
                                prefs.setReaderTopExtraPadding(v.toInt())
                            }
                        },
                        valueRange = 0f..64f,
                        steps = 15
                    )
                }

                TextButton(
                    onClick = {
                        pendingSettings.lineHeight = 1.8
                        pendingSettings.sideMargin = 24
                        pendingSettings.paragraphSpacing = 0.0
                        onApplySettingsChange(v)
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.reset_to_default))
                }
            }
        }
    }
}
