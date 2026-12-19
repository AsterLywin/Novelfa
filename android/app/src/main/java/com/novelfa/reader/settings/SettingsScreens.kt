package com.novelfa.reader.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.novelfa.reader.findActivity
import com.novelfa.reader.R
import com.novelfa.reader.data.BackupApplyResult
import com.novelfa.reader.data.CacheStorage
import com.novelfa.reader.data.BackupError
import com.novelfa.reader.data.BackupPreview
import com.novelfa.reader.data.BackupService
import com.novelfa.reader.data.DiagLog
import com.novelfa.reader.data.FontStore
import com.novelfa.reader.data.InspectResult
import com.novelfa.reader.theme.AccentSheet
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.theme.hexToColor
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.theme.CharacterSheet
import com.novelfa.reader.theme.FontPickerDialog
import com.novelfa.reader.theme.FontSelectDialog
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.data.ReaderExtrasStore
import com.novelfa.reader.NovelfaApplication
import com.novelfa.reader.domain.ProgressionSnapshot
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.domain.prestigeFor
import com.novelfa.reader.theme.RanksDialog
import com.novelfa.reader.theme.EternityMarkIcon
import com.novelfa.reader.theme.RankIcon
import com.novelfa.reader.theme.rankIconBaselineModifier
import com.novelfa.reader.theme.StarRow
import com.novelfa.reader.domain.XpRank
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.rememberPersianUi
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Route Routes.SETTINGS: app theme, accent ([AccentSheet]), character theme
 * ([CharacterSheet], locked gated), reader defaults, language fa/en switch,
 * support-reminder toggle, PIN setup/change/remove, rank display.
 * (YAGNI per brief: NO ProfileService avatar on mobile.)
 */
@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    fontStore: FontStore,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var supportOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (viewModel.support.shouldPrompt()) {
            viewModel.support.onPromptShown()
            supportOpen = true
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { ThemeSection(viewModel) }
            item { AccentSection(viewModel) }
            item { CharacterSection(viewModel) }
            item {
                ReaderDefaultsSection(
                    viewModel = viewModel,
                    fontStore = fontStore,
                    notify = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                )
            }
            item { SmartSection(viewModel) }
            item { LanguageSection(viewModel) }
            item { ImportSection(viewModel) }
            item { LibrarySection(viewModel) }
            item {
                StorageSection(
                    notify = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                )
            }
            item { SupportSection(viewModel) }
            item {
                PinSection(
                    viewModel = viewModel,
                    notify = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                )
            }
            item { RankSection(viewModel) }
            item {
                BackupSection(
                    viewModel = viewModel,
                    notify = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                )
            }
            item { DiagLogSection(viewModel) }
            item {
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.close))
                }
            }
        }
    }

    if (supportOpen) {
        SupportDialog(onDismiss = { supportOpen = false })
    }
}

/** Support prompt dialog (fa text from the Task 4 map). WPF parity:
 * the Windows SupportToast is a clickable pill opening
 * Daramet.com/NovelFa, so this dialog's affirmative action opens the
 * same link. The old wiring had it backwards: «باشه» only dismissed
 * and the link hid behind «دونیت», so tapping «باشه» — the button
 * anyone taps first — did nothing at all, while About's link row
 * (same Intent) worked fine. */
@Composable
fun SupportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.support_novelfa)) },
        text = { Text(stringResource(R.string.thank_you_from_the_bottom_of_our_hearts_for_helping_our)) },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("http://Daramet.com/NovelFa"))
                    )
                }
                onDismiss()
            }) {
                Text(stringResource(R.string.ok_2))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

/** Split WPF-style "singular|plural" verbatim forms at runtime, like Loc.FN. */
@Composable
private fun fnPlural(id: Int, count: Int, vararg args: Any): String {
    val raw = stringResource(id)
    val parts = raw.split("|")
    val form = if (count == 1) parts.first() else parts.last()
    return form.format(*args).localizedDigits(rememberPersianUi())
}

@Composable
private fun SectionCard(title: String, icon: AppIconKind, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(
                        icon,
                        tint = MaterialTheme.colorScheme.primary,
                        size = 18.dp
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

/** Hairline divider between rows inside a section card. */
@Composable
private fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .height(1.dp)
            .background(
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
    )
}

private data class SegmentOption(val label: String, val icon: AppIconKind? = null)

/**
 * Two-option segmented control (theme mode, language): a soft track
 * with one filled pill for the current choice, replacing the pair of
 * bare outlined buttons the sections used before.
 */
@Composable
private fun SegmentedChoice(
    options: List<SegmentOption>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, option ->
            val isSel = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        if (isSel) MaterialTheme.colorScheme.primary
                        else Color.Transparent
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSel) {
                        AppIcon(
                            AppIconKind.Check,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            size = 13.dp
                        )
                        Spacer(Modifier.width(5.dp))
                    } else if (option.icon != null) {
                        AppIcon(
                            option.icon,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 15.dp
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSel) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * A tappable settings row: label on the start side, an optional color
 * swatch / palette dots / value, and a direction-aware chevron — the
 * "opens a picker" affordance the old full-width outlined buttons
 * lacked.
 */
@Composable
private fun NavRow(
    label: String,
    value: String? = null,
    swatch: Color? = null,
    dots: List<Color> = emptyList(),
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (danger) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (swatch != null) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        CircleShape
                    )
            )
            Spacer(Modifier.width(8.dp))
        }
        if (dots.isNotEmpty()) {
            Row {
                dots.forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(c)
                    )
                    Spacer(Modifier.width(4.dp))
                }
            }
            Spacer(Modifier.width(4.dp))
        }
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
        }
        AppIcon(
            if (isRtl) AppIconKind.ArrowBack else AppIconKind.ArrowForward,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            size = 15.dp
        )
    }
}

/** Filled tonal action (create/restore, font actions). */
@Composable
private fun ActionButton(
    label: String,
    icon: AppIconKind?,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val bg = if (primary) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (primary) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurface
    // The icon+label GROUP is centered in the button (the standard
    // button look). An earlier version added a balance spacer to center
    // the label itself instead; measured on device, that left the
    // group ~20 units right of center (the invisible spacer sat on
    // the left), which read as "the content is not centered at all".
    // fillMaxHeight keeps sibling buttons in a row the same height
    // if a label ever wraps.
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp)
            .fillMaxHeight(),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                AppIcon(icon, tint = fg, size = 15.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = fg,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ThemeSection(viewModel: SettingsViewModel) {
    val theme by viewModel.theme.collectAsState(initial = "dark")
    val scope = rememberCoroutineScope()
    SectionCard(title = stringResource(R.string.personalization), icon = AppIconKind.Moon) {
        SegmentedChoice(
            options = listOf(
                SegmentOption(stringResource(R.string.dark_mode), AppIconKind.Moon),
                SegmentOption(stringResource(R.string.light_mode), AppIconKind.Sun)
            ),
            selected = if (theme == "light") 1 else 0,
            onSelect = { index ->
                scope.launch {
                    viewModel.setTheme(if (index == 1) "light" else "dark")
                }
            }
        )
    }
}

@Composable
private fun AccentSection(viewModel: SettingsViewModel) {
    val accent by viewModel.accent.collectAsState(initial = "#7C3AED")
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    SectionCard(title = stringResource(R.string.app_color), icon = AppIconKind.Drop) {
        NavRow(
            label = accent,
            swatch = runCatching { hexToColor(accent) }
                .getOrElse { MaterialTheme.colorScheme.primary },
            onClick = { open = true }
        )
    }
    if (open) {
        AccentSheet(
            selectedHex = accent,
            onPick = { hex ->
                scope.launch { viewModel.setAccent(hex) }
                open = false
            },
            onDismiss = { open = false }
        )
    }
}

@Composable
private fun CharacterSection(viewModel: SettingsViewModel) {
    val charTheme by viewModel.charTheme.collectAsState(initial = "")
    val particles by viewModel.themeParticles.collectAsState(initial = false)
    val lowEndParticles by viewModel.themeParticlesLowEnd.collectAsState(initial = false)
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val rank = remember { viewModel.rankService() }
    val isEnglishUi =
        LocalConfiguration.current.locales[0].language.startsWith("en")
    val themeObj = remember(charTheme) { CharacterThemes.find(charTheme) }
    val appTheme by viewModel.theme.collectAsState(initial = "dark")
    SectionCard(title = stringResource(R.string.special_themes), icon = AppIconKind.Sparkle) {
        NavRow(
            label = themeObj?.displayName(isEnglishUi)
                ?: stringResource(R.string.no_character_theme),
            dots = themeObj?.let {
                val pal = it.palette(light = appTheme == "light")
                listOf(
                    runCatching { hexToColor(pal.accent) }.getOrElse { Color.Unspecified },
                    runCatching { hexToColor(pal.grad1) }.getOrElse { Color.Unspecified },
                    runCatching { hexToColor(pal.grad2) }.getOrElse { Color.Unspecified }
                )
            } ?: emptyList(),
            onClick = { open = true }
        )
    }
    if (open) {
        CharacterSheet(
            activeId = charTheme.takeIf { it.isNotBlank() },
            isUnlocked = { rank.isUnlocked(it) },
            onPick = { id ->
                scope.launch { viewModel.setCharTheme(id) }
                open = false
            },
            onDismiss = { open = false },
            particlesEnabled = particles,
            onToggleParticles = { enabled ->
                scope.launch { viewModel.setThemeParticles(enabled) }
            },
            lowEndParticles = lowEndParticles,
            onToggleLowEndParticles = { enabled ->
                scope.launch { viewModel.setThemeParticlesLowEnd(enabled) }
            },
            unlockInfoLoader = { theme -> viewModel.themeUnlockInfo(theme, isEnglishUi) },
            // Windows parity («باز شد · با یک راز ✦»): the line shows
            // only when a secret code is what opened the theme — not
            // when a rank gate already did. (Windows shows the same
            // line for XP-only unlocks too, which mislabels them as
            // secret; Android does not.)
            showSecretMark = { t ->
                rank.isSecretUnlocked(t.id) &&
                    !rank.isStarUnlocked(t) &&
                    !rank.isGrandfathered(t.id)
            }
        )
    }
}

@Composable
private fun ReaderDefaultsSection(
    viewModel: SettingsViewModel,
    fontStore: FontStore,
    notify: (String) -> Unit = {}
) {
    val fontSize by viewModel.fontSize.collectAsState(initial = 18)
    val fontFamily by viewModel.fontFamily.collectAsState(initial = "")
    val lineHeight by viewModel.readerLineHeight.collectAsState(initial = "1.8")
    val margin by viewModel.readerMargin.collectAsState(initial = "16")
    val spacing by viewModel.readerSpacing.collectAsState(initial = "0.6")
    val scope = rememberCoroutineScope()
    var fontDialog by remember { mutableStateOf(false) }
    var fontSelectOpen by remember { mutableStateOf(false) }
    var selectError by remember { mutableStateOf<String?>(null) }
    val invalidFontMsg = stringResource(R.string.invalid_font_name)
    val fontMinMsg = stringResource(R.string.font_size_min, 10).localizedDigits(rememberPersianUi())
    val fontMaxMsg = stringResource(R.string.font_size_max, 72).localizedDigits(rememberPersianUi())

    SectionCard(title = stringResource(R.string.reading_page), icon = AppIconKind.Reading) {
        IntStepper(
            label = stringResource(R.string.font_size),
            value = fontSize,
            step = 1,
            range = 10..72,
            onSet = { scope.launch { viewModel.setFontSize(it) } },
            onMinLimit = { notify(fontMinMsg) },
            onMaxLimit = { notify(fontMaxMsg) }
        )
        RowDivider()
        Text(
            text = fontFamily.ifBlank { stringResource(R.string.str_default) },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row {
            ActionButton(
                label = stringResource(R.string.custom_fonts),
                icon = null,
                primary = false,
                modifier = Modifier.weight(1f)
            ) { fontSelectOpen = true }
            Spacer(modifier = Modifier.width(8.dp))
            ActionButton(
                label = stringResource(R.string.add_custom_font),
                icon = AppIconKind.Plus,
                primary = true,
                modifier = Modifier.weight(1f)
            ) { fontDialog = true }
        }
        RowDivider()
        DoubleStepper(
            label = stringResource(R.string.line_spacing),
            value = lineHeight.toDoubleOrNull() ?: 1.8,
            step = 0.1,
            range = 1.0..3.0,
            onSet = { scope.launch { viewModel.setReaderLineHeight(it.toString()) } }
        )
        RowDivider()
        IntStepper(
            label = stringResource(R.string.side_margins),
            value = margin.toIntOrNull() ?: 16,
            step = 2,
            range = 0..64,
            onSet = { scope.launch { viewModel.setReaderMargin(it.toString()) } }
        )
        RowDivider()
        DoubleStepper(
            label = stringResource(R.string.paragraph_spacing),
            value = spacing.toDoubleOrNull() ?: 0.6,
            step = 0.1,
            range = 0.0..3.0,
            onSet = { scope.launch { viewModel.setReaderSpacing(it.toString()) } }
        )
    }

    if (fontSelectOpen) {
        FontSelectDialog(
            fontStore = fontStore,
            currentFamily = fontFamily,
            error = selectError,
            onSelect = { value ->
                scope.launch {
                    val ok = if (value.isEmpty()) {
                        viewModel.clearFontFamily()
                        true
                    } else {
                        viewModel.setFontFamily(value)
                    }
                    if (ok) {
                        selectError = null
                        fontSelectOpen = false
                    } else {
                        selectError = invalidFontMsg
                    }
                }
            },
            onDismiss = {
                selectError = null
                fontSelectOpen = false
            }
        )
    }
    if (fontDialog) {
        FontPickerDialog(fontStore = fontStore, onDismiss = { fontDialog = false })
    }
}

/**
 * Smart reading (upstream SmartSettings, Ali 2026-11-23): auto-scroll,
 * eye care, reading speed and the daily goal. The mode segmented
 * choice is the master switch — "off" stops the engine entirely.
 */
@Composable
private fun SmartSection(viewModel: SettingsViewModel) {
    val mode by viewModel.smartAutoScrollMode.collectAsState(initial = "off")
    val interval by viewModel.smartAutoScrollInterval.collectAsState(initial = 2.0)
    val stepPct by viewModel.smartAutoScrollStep.collectAsState(initial = 45)
    val speed by viewModel.smartAutoScrollSpeed.collectAsState(initial = 45)
    val autoNext by viewModel.smartAutoScrollAutoNext.collectAsState(initial = true)
    val pause by viewModel.smartAutoScrollPause.collectAsState(initial = true)
    val warmth by viewModel.smartEyeWarmth.collectAsState(initial = 0)
    val brightness by viewModel.smartBrightness.collectAsState(initial = 100)
    val wpm by viewModel.smartWpm.collectAsState(initial = 210)
    val dailyGoal by viewModel.smartDailyGoalMin.collectAsState(initial = 30)
    val perfProfile by viewModel.perfProfile.collectAsState(initial = "auto")
    val libraryUiMode by viewModel.libraryUiMode.collectAsState(initial = "standard")
    val readerUiMode by viewModel.readerUiMode.collectAsState(initial = "standard")
    val scope = rememberCoroutineScope()

    SectionCard(title = stringResource(R.string.smart_reading), icon = AppIconKind.Sparkle) {
        Text(stringResource(R.string.smart_perf_profile))
        SegmentedChoice(
            options = listOf(
                SegmentOption(stringResource(R.string.smart_perf_auto)),
                SegmentOption(stringResource(R.string.smart_perf_turbo)),
                SegmentOption(stringResource(R.string.smart_perf_rich))
            ),
            selected = when (perfProfile) {
                "turbo" -> 1
                "rich" -> 2
                else -> 0
            },
            onSelect = { index ->
                scope.launch {
                    viewModel.setPerfProfile(
                        when (index) {
                            1 -> "turbo"
                            2 -> "rich"
                            else -> "auto"
                        }
                    )
                }
            }
        )
        RowDivider()
        Text(stringResource(R.string.smart_library_ui))
        SegmentedChoice(
            options = listOf(
                SegmentOption(stringResource(R.string.smart_ui_standard)),
                SegmentOption(stringResource(R.string.smart_ui_compact)),
                SegmentOption(stringResource(R.string.smart_ui_smart))
            ),
            selected = when (libraryUiMode) {
                "compact" -> 1
                "smart" -> 2
                else -> 0
            },
            onSelect = { index ->
                scope.launch {
                    viewModel.setLibraryUiMode(
                        when (index) {
                            1 -> "compact"
                            2 -> "smart"
                            else -> "standard"
                        }
                    )
                }
            }
        )
        RowDivider()
        Text(stringResource(R.string.smart_reader_ui))
        SegmentedChoice(
            options = listOf(
                SegmentOption(stringResource(R.string.smart_ui_standard)),
                SegmentOption(stringResource(R.string.smart_ui_focus)),
                SegmentOption(stringResource(R.string.smart_ui_smart))
            ),
            selected = when (readerUiMode) {
                "focus" -> 1
                "smart" -> 2
                else -> 0
            },
            onSelect = { index ->
                scope.launch {
                    viewModel.setReaderUiMode(
                        when (index) {
                            1 -> "focus"
                            2 -> "smart"
                            else -> "standard"
                        }
                    )
                }
            }
        )
        RowDivider()
        Text(stringResource(R.string.smart_autoscroll))
        SegmentedChoice(
            options = listOf(
                SegmentOption(stringResource(R.string.smart_autoscroll_off)),
                SegmentOption(stringResource(R.string.smart_autoscroll_step)),
                SegmentOption(stringResource(R.string.smart_autoscroll_smooth))
            ),
            selected = when (mode) {
                "step" -> 1
                "smooth" -> 2
                else -> 0
            },
            onSelect = { index ->
                scope.launch {
                    viewModel.setSmartAutoScrollMode(
                        when (index) {
                            1 -> "step"
                            2 -> "smooth"
                            else -> "off"
                        }
                    )
                }
            }
        )
        if (mode == "step") {
            RowDivider()
            DoubleStepper(
                label = stringResource(R.string.smart_autoscroll_interval),
                value = interval,
                step = 0.5,
                range = 0.5..30.0,
                onSet = { scope.launch { viewModel.setSmartAutoScrollInterval(it) } }
            )
            RowDivider()
            IntStepper(
                label = stringResource(R.string.smart_autoscroll_step_pct),
                value = stepPct,
                step = 5,
                range = 10..100,
                onSet = { scope.launch { viewModel.setSmartAutoScrollStep(it) } }
            )
        }
        if (mode == "smooth") {
            RowDivider()
            IntStepper(
                label = stringResource(R.string.smart_autoscroll_speed),
                value = speed,
                step = 5,
                range = 10..240,
                onSet = { scope.launch { viewModel.setSmartAutoScrollSpeed(it) } }
            )
        }
        if (mode != "off") {
            RowDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.smart_autoscroll_autonext),
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = autoNext,
                    onCheckedChange = { scope.launch { viewModel.setSmartAutoScrollAutoNext(it) } }
                )
            }
            RowDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.smart_autoscroll_pause),
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = pause,
                    onCheckedChange = { scope.launch { viewModel.setSmartAutoScrollPause(it) } }
                )
            }
        }
        RowDivider()
        IntStepper(
            label = stringResource(R.string.smart_eye_warmth),
            value = warmth,
            step = 5,
            range = 0..60,
            onSet = { scope.launch { viewModel.setSmartEyeWarmth(it) } }
        )
        RowDivider()
        IntStepper(
            label = stringResource(R.string.smart_brightness),
            value = brightness,
            step = 5,
            range = 45..100,
            onSet = { scope.launch { viewModel.setSmartBrightness(it) } }
        )
        RowDivider()
        IntStepper(
            label = stringResource(R.string.smart_wpm),
            value = wpm,
            step = 10,
            range = 80..600,
            onSet = { scope.launch { viewModel.setSmartWpm(it) } }
        )
        RowDivider()
        IntStepper(
            label = stringResource(R.string.smart_daily_goal),
            value = dailyGoal,
            step = 5,
            range = 5..300,
            onSet = { scope.launch { viewModel.setSmartDailyGoalMin(it) } }
        )
    }
}

@Composable
private fun LanguageSection(viewModel: SettingsViewModel) {
    val lang by viewModel.lang.collectAsState(initial = "fa")
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    SectionCard(title = stringResource(R.string.language), icon = AppIconKind.Globe) {
        SegmentedChoice(
            options = listOf(
                SegmentOption("فارسی"),
                SegmentOption("English")
            ),
            selected = if (lang == "en") 1 else 0,
            onSelect = { index ->
                scope.launch {
                    viewModel.setLocale(context, if (index == 1) "en" else "fa")
                    context.findActivity()?.recreate()
                }
            }
        )
    }
}

@Composable
private fun SupportSection(viewModel: SettingsViewModel) {
    val enabled by viewModel.supportEnabled.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    SectionCard(title = stringResource(R.string.support), icon = AppIconKind.Heart) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.support_novelfa),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = enabled,
                onCheckedChange = { scope.launch { viewModel.setSupportEnabled(it) } }
            )
        }
    }
}

/**
 * Safe-import toggle (see PrefsStore.FAST_IMPORT): ON = each book is
 * read once during import (hash computed while copying, reused for
 * duplicate/record/restore checks) and missing covers are built in the
 * background after the book appears in the library. OFF = the previous
 * behaviour exactly: the file is re-read for each check and covers are
 * built synchronously before the book is saved. The toggle only affects
 * imports started after it changes; books already in the library, the
 * reader, backup and delete are untouched either way.
 */
@Composable
private fun ImportSection(viewModel: SettingsViewModel) {
    val enabled by viewModel.fastImport.collectAsState(initial = true)
    val inPlace by viewModel.inPlaceImport.collectAsState(initial = false)
    val scope = rememberCoroutineScope()
    SectionCard(title = stringResource(R.string.import_section_title), icon = AppIconKind.File) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.fast_import),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = enabled,
                onCheckedChange = { scope.launch { viewModel.setFastImport(it) } }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.fast_import_desc),
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.import_in_place),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = inPlace,
                onCheckedChange = { scope.launch { viewModel.setInPlaceImport(it) } }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.import_in_place_desc),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * Library display toggle (see PrefsStore.LIBRARY_FILE_NAME_TITLE):
 * ON = the library shows the cleaned file name for every book,
 * OFF = the title stored inside the file (with the old
 * duplicate/generic/UUID fallback to the file name). Display-only:
 * it never renames a file or a stored title.
 */
@Composable
private fun LibrarySection(viewModel: SettingsViewModel) {
    val fileNameTitle by viewModel.fileNameTitle.collectAsState(initial = true)
    val scope = rememberCoroutineScope()
    SectionCard(title = stringResource(R.string.library_section), icon = AppIconKind.File) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.library_file_name_title),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = fileNameTitle,
                onCheckedChange = { scope.launch { viewModel.setFileNameTitle(it) } }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.library_file_name_title_desc),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * Storage (2026-12-13, Koma's cache inspector in Novelfa's
 * form): the app cache by kind — covers, materialized nested
 * archives, in-place working copies, temp — with a one-tap
 * clear behind a confirmation. Everything listed is
 * regenerable (see CacheStorage), so the clear can never
 * lose a book or progress; the description says so, because
 * a bare "clear cache" next to a big number reads like data
 * loss. Sizes are measured on IO when the section appears
 * and re-measured after a clear.
 */
@Composable
private fun StorageSection(notify: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<CacheStorage.Report?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val clearedFmt = stringResource(R.string.storage_cleared)
    val faUi = rememberPersianUi()

    LaunchedEffect(Unit) {
        report = withContext(Dispatchers.IO) {
            CacheStorage.report(context.cacheDir)
        }
    }

    fun categoryLabel(key: String): Int = when (key) {
        CacheStorage.KEY_COVERS -> R.string.storage_cache_covers
        CacheStorage.KEY_NESTED -> R.string.storage_cache_nested
        CacheStorage.KEY_IN_PLACE -> R.string.storage_cache_in_place
        CacheStorage.KEY_TEMP -> R.string.storage_cache_temp
        else -> R.string.storage_cache_other
    }

    SectionCard(title = stringResource(R.string.storage_section), icon = AppIconKind.Stack) {
        val current = report
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.storage_cache_total),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = current?.let { CacheStorage.formatBytes(it.totalBytes) } ?: "…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (current != null && current.categories.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            for (category in current.categories) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(categoryLabel(category.key)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = CacheStorage.formatBytes(category.bytes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.storage_clear_desc),
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(12.dp))
        ActionButton(
            label = stringResource(R.string.storage_clear_cache),
            icon = AppIconKind.Trash,
            primary = false,
            enabled = !busy && (current?.totalBytes ?: 0L) > 0L,
            modifier = Modifier.fillMaxWidth()
        ) { confirmClear = true }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.storage_clear_confirm_title)) },
            text = { Text(stringResource(R.string.storage_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        busy = true
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) {
                                CacheStorage.clear(context.cacheDir)
                            }
                            report = withContext(Dispatchers.IO) {
                                CacheStorage.report(context.cacheDir)
                            }
                            busy = false
                            notify(clearedFmt.format(CacheStorage.formatBytes(freed)).localizedDigits(faUi))
                        }
                    }
                ) { Text(stringResource(R.string.storage_clear_cache)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun PinSection(viewModel: SettingsViewModel, notify: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var hasPin by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        hasPin = viewModel.pinManager.hasPin()
    }
    var setupOpen by remember { mutableStateOf(false) }
    var changeOpen by remember { mutableStateOf(false) }
    var removeConfirm by remember { mutableStateOf(false) }
    val createdMsg = stringResource(R.string.your_private_pin_was_created)
    val changedMsg = stringResource(R.string.your_private_pin_was_changed_successfully)

    SectionCard(title = stringResource(R.string.privacy), icon = AppIconKind.Lock) {
        if (!hasPin) {
            NavRow(
                label = stringResource(R.string.create_a_pin),
                onClick = { setupOpen = true }
            )
        } else {
            NavRow(
                label = stringResource(R.string.change_pin),
                onClick = { changeOpen = true }
            )
            RowDivider()
            NavRow(
                label = stringResource(R.string.remove_pin),
                danger = true,
                onClick = { removeConfirm = true }
            )
        }
    }

    if (setupOpen) {
        PinDialog(
            mode = PinMode.SETUP,
            manager = viewModel.pinManager,
            onSuccess = {
                setupOpen = false
                hasPin = true
                notify(createdMsg)
            },
            onDismiss = { setupOpen = false }
        )
    }
    if (changeOpen) {
        PinDialog(
            mode = PinMode.CHANGE,
            manager = viewModel.pinManager,
            onSuccess = {
                changeOpen = false
                notify(changedMsg)
            },
            onDismiss = { changeOpen = false }
        )
    }
    if (removeConfirm) {
        AlertDialog(
            onDismissRequest = { removeConfirm = false },
            title = { Text(stringResource(R.string.remove_pin)) },
            text = { Text(stringResource(R.string.remove_pin_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        viewModel.pinManager.clearPin()
                        PinSession.unlocked = false
                        hasPin = false
                        removeConfirm = false
                    }
                }) {
                    Text(stringResource(R.string.yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { removeConfirm = false }) {
                    Text(stringResource(R.string.no))
                }
            }
        )
    }
}

@Composable
private fun RankSection(viewModel: SettingsViewModel) {
    var summary by remember { mutableStateOf<XpProgressSummary?>(null) }
    var showRanks by remember { mutableStateOf(false) }
    // Read-only progression snapshot for the ranks dialog's
    // quest/achievement sections: looking at settings never
    // claims or pays anything (that is the home refresh's job).
    var progression by remember { mutableStateOf<ProgressionSnapshot?>(null) }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        summary = viewModel.xpProgress()
        progression = runCatching {
            RankHook.progressionSnapshot(
                viewModel.repo, viewModel.rankPrefs, viewModel.prefs,
                ReaderExtrasStore(context.applicationContext),
                viewModel.prefs.getFinishedBooksRestored()
            )
        }.getOrNull()
    }
    val lang by viewModel.lang.collectAsState(initial = "fa")
    val isEnglishUi = lang.startsWith("en")
    SectionCard(title = stringResource(R.string.progress), icon = AppIconKind.CheckCircle) {
        val s = summary
        if (s == null) {
            Text(stringResource(R.string.str_0))
        } else {
            val level = s.level
            // Same XP level display as the home header (title + stars or
            // eternity marks): this is the fix for settings showing
            // "تازه‌وارد" while home showed "کتاب‌باز ★☆☆☆☆" for the same
            // user, because settings used the old finished-books rank.
            // Like the eternity mark below, the current title shows its
            // own drawn icon next to its name.
            // Baseline-aligned, not centre-aligned: the icon's
            // centre sits on the title glyphs' centre (see
            // rankIconBaselineModifier) — centring on the tall
            // Vazirmatn text node left the icon below the name.
            Row {
                // Evolved emblem: glow/aura by the title's stars,
                // prestige frame by frame tier (same as the ranks
                // dialog header).
                RankIcon(
                    rankIndex = level.titleIndex,
                    size = 28.dp,
                    earned = true,
                    modifier = rankIconBaselineModifier(22.sp),
                    evolutionStars = level.stars,
                    prestigeTier = prestigeFor(s.totalXp).frameTier
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = level.title.displayName(isEnglishUi),
                    // Trim the font's built-in padding/leading so the
                    // rank icon centers on the visible glyphs: Vazirmatn
                    // carries very tall ascent metrics, which left the
                    // icon sitting below the title name (same fix as the
                    // theme picker's lock badge in CharacterSheet).
                    style = MaterialTheme.typography.titleLarge.copy(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = LineHeightStyle(
                            alignment = LineHeightStyle.Alignment.Center,
                            trim = LineHeightStyle.Trim.Both
                        )
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.alignByBaseline()
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            StarRow(fill = level.starFill, starSize = 18.dp)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.xp_total_label, s.totalXp).localizedDigits(rememberPersianUi()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.xp_title_of, level.titleIndex + 1).localizedDigits(rememberPersianUi()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Prestige badge under the title count: frame-tier
            // name + mark level, XP to the next mark.
            val prestige = prestigeFor(s.totalXp)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(
                    R.string.prestige_label,
                    prestige.displayName(isEnglishUi), prestige.level
                ).localizedDigits(rememberPersianUi()),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(
                    R.string.prestige_next, prestige.xpToNextPrestige
                ).localizedDigits(rememberPersianUi()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (level.mark != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Row {
                    EternityMarkIcon(
                        markIndex = level.mark!!.index,
                        size = 16.dp,
                        earned = true,
                        modifier = rankIconBaselineModifier(12.sp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = level.mark!!.displayName(isEnglishUi),
                        // Same trim as the title above: without it the
                        // mark icon sat below the mark name.
                        style = MaterialTheme.typography.bodySmall.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both
                            )
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.alignByBaseline()
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { level.progress.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Spacer(modifier = Modifier.height(8.dp))
            val nextStepName = if (level.titleIndex < XpRank.Titles.size - 1) {
                XpRank.Titles[level.titleIndex + 1].displayName(isEnglishUi)
            } else {
                XpRank.eternityMarkFor(level.eternityMarks + 1).displayName(isEnglishUi)
            }
            Text(
                text = stringResource(
                    R.string.xp_more_to,
                    level.xpIntoStep,
                    level.xpStepTotal,
                    nextStepName
                ).localizedDigits(rememberPersianUi()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                fnPlural(
                    R.string.book_completed_books_completed,
                    s.finishedBooks,
                    s.finishedBooks.toString()
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.xp_legacy_rank, s.legacyRankName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val nextTheme = s.nextLockedTheme
            if (nextTheme != null) {
                val xpTitle = XpRank.Titles[nextTheme.stepTitle]
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.xp_next_theme, nextTheme.displayName(isEnglishUi)),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.theme_unlock_star,
                        s.totalXp,
                        XpRank.xpForStep(nextTheme.stepTitle, nextTheme.stepStar),
                        xpTitle.displayName(isEnglishUi),
                        nextTheme.stepStar
                    ).localizedDigits(rememberPersianUi()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = { showRanks = true }) {
                Text(stringResource(R.string.ranks_view_all))
            }
            if (showRanks) {
                RanksDialog(
                    totalXp = s.totalXp,
                    isEnglishUi = isEnglishUi,
                    onDismiss = { showRanks = false },
                    progression = progression
                )
            }
        }
    }
}

@Composable
private fun BackupSection(viewModel: SettingsViewModel, notify: (String) -> Unit) {
    val context = LocalContext.current
    // Backup export/apply must outlive this composition: in the
    // composition scope, pressing Back mid-export cancelled the
    // write and left a partial .novelfabak at the user's chosen
    // destination, and Back mid-apply stopped the merge halfway.
    // A detached scope keeps the work running to completion even
    // if the user leaves Settings; BackHandler below also holds
    // Back while busy so the result dialog is not lost.
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val lang by viewModel.lang.collectAsState(initial = "fa")
    val isEnglishUi = lang.startsWith("en")
    val rankPrefs = remember(viewModel.prefs) { PrefsStoreRankPrefs(viewModel.prefs) }
    val service = remember {
        BackupService(context.applicationContext, viewModel.prefs, (context.applicationContext as NovelfaApplication).db.bookDao(), rankPrefs)
    }
    var busy by remember { mutableStateOf(false) }
    BackHandler(enabled = busy) { /* backup in flight: hold Back */ }
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    var result by remember { mutableStateOf<BackupApplyResult?>(null) }

    // Hoisted strings: launcher/coroutine callbacks are not composable.
    val createdMsg = stringResource(R.string.backup_created)
    val exportFailedMsg = stringResource(R.string.backup_export_failed)
    val errNotBackup = stringResource(R.string.backup_err_not_backup)
    val errTooNew = stringResource(R.string.backup_err_too_new)
    val errCorrupt = stringResource(R.string.backup_err_corrupt)
    val errFont = stringResource(R.string.backup_err_font)
    val errImage = stringResource(R.string.backup_err_image)
    val errTooLarge = stringResource(R.string.backup_err_too_large)
    val errUnreadable = stringResource(R.string.backup_err_unreadable)
    fun errorText(e: BackupError): String = when (e) {
        BackupError.NOT_A_BACKUP -> errNotBackup
        BackupError.TOO_NEW -> errTooNew
        BackupError.CORRUPT -> errCorrupt
        BackupError.FONT_INVALID -> errFont
        BackupError.IMAGE_INVALID -> errImage
        BackupError.TOO_LARGE -> errTooLarge
        BackupError.UNREADABLE -> errUnreadable
    }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            // Build into a temp file first, then copy to the
            // chosen destination: a failed export never truncates
            // or half-writes the user's file (SAF has no rename).
            val tmp = File(context.cacheDir, "backup-export.tmp")
            try {
                FileOutputStream(tmp).use { service.exportBackup(it) }
                val ok = context.contentResolver.openOutputStream(uri)?.use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                    true
                } ?: false
                notify(if (ok) createdMsg else exportFailedMsg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(exportFailedMsg)
            } finally {
                tmp.delete()
                busy = false
            }
        }
    }
    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                when (val result = context.contentResolver.openInputStream(uri)
                    ?.use { service.inspectBackup(it) }) {
                    is InspectResult.Ok -> preview = result.preview
                    is InspectResult.Failed -> notify(errorText(result.error))
                    null -> notify(errUnreadable)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(errUnreadable)
            } finally {
                busy = false
            }
        }
    }

    SectionCard(title = stringResource(R.string.backup_section_title), icon = AppIconKind.File) {
        Row {
            ActionButton(
                label = stringResource(R.string.backup_create),
                icon = AppIconKind.Plus,
                primary = true,
                enabled = !busy,
                modifier = Modifier.weight(1f)
            ) {
                val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                createLauncher.launch("novelfa-backup-$stamp.novelfabak")
            }
            Spacer(modifier = Modifier.width(8.dp))
            ActionButton(
                label = stringResource(R.string.backup_restore),
                icon = AppIconKind.File,
                primary = false,
                enabled = !busy,
                modifier = Modifier.weight(1f)
            ) { openLauncher.launch(arrayOf("*/*")) }
        }
        if (busy) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                stringResource(R.string.backup_working),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    preview?.let { p ->
        val rankName = RankService.Ranks
            .getOrNull(p.maxRank.coerceAtLeast(0))
            ?.displayName(isEnglishUi)
            ?: ""
        val platformLabel = when (p.platform) {
            "android" -> stringResource(R.string.platform_android)
            "windows" -> stringResource(R.string.platform_windows)
            else -> p.platform
        }
        AlertDialog(
            onDismissRequest = {
                service.discard(p)
                preview = null
            },
            title = { Text(stringResource(R.string.backup_summary_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.backup_summary_created, p.createdAt.take(19).replace('T', ' ')))
                    Text(stringResource(R.string.backup_summary_platform, platformLabel))
                    if (p.profileName.isNotBlank()) {
                        Text(p.profileName)
                    }
                    Text(stringResource(R.string.backup_summary_rank, rankName))
                    Text(stringResource(R.string.backup_summary_books, p.finishedBooks).localizedDigits(rememberPersianUi()))
                    Text(stringResource(R.string.backup_summary_fonts, p.fonts.size).localizedDigits(rememberPersianUi()))
                    if (p.records.isNotEmpty()) {
                        Text(stringResource(R.string.backup_summary_records, p.records.size).localizedDigits(rememberPersianUi()))
                    }
                    Text(
                        stringResource(
                            if (p.avatar != null) R.string.backup_summary_avatar_yes
                            else R.string.backup_summary_avatar_no
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    preview = null
                    busy = true
                    scope.launch {
                        try {
                            result = service.applyBackup(p)
                        } catch (e: CancellationException) {
                            service.discard(p)
                            throw e
                        } catch (e: Exception) {
                            // The preview payload must not linger in the
                            // cache after a failed apply (success already
                            // discards it inside applyBackup).
                            service.discard(p)
                            notify(errUnreadable)
                        } finally {
                            busy = false
                        }
                    }
                }) {
                    Text(stringResource(R.string.backup_restore_button))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    service.discard(p)
                    preview = null
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Post-restore announcement: what the merge produced (rank move,
    // summed finished-books total, fonts added).
    result?.let { r ->
        val rankBeforeName = RankService.Ranks
            .getOrNull(r.rankBefore.coerceAtLeast(0))
            ?.displayName(isEnglishUi)
            ?: ""
        val rankAfterName = RankService.Ranks
            .getOrNull(r.rankAfter.coerceAtLeast(0))
            ?.displayName(isEnglishUi)
            ?: ""
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text(stringResource(R.string.backup_result_title)) },
            text = {
                Column {
                    if (r.rankAfter > r.rankBefore) {
                        Text(
                            stringResource(
                                R.string.backup_result_rank_upgraded,
                                rankBeforeName,
                                rankAfterName
                            )
                        )
                    } else {
                        Text(stringResource(R.string.backup_result_rank, rankAfterName))
                    }
                    Text(stringResource(R.string.backup_result_books_total, r.finishedTotal).localizedDigits(rememberPersianUi()))
                    if (r.fontsAdded > 0) {
                        Text(stringResource(R.string.backup_result_fonts_added, r.fontsAdded).localizedDigits(rememberPersianUi()))
                    }
                    if (r.fontsSkipped > 0) {
                        Text(stringResource(R.string.backup_result_fonts_skipped, r.fontsSkipped).localizedDigits(rememberPersianUi()))
                    }
                    if (r.fontsFailed > 0) {
                        Text(stringResource(R.string.backup_result_fonts_failed, r.fontsFailed).localizedDigits(rememberPersianUi()))
                    }
                    if (r.recordsApplied > 0) {
                        Text(stringResource(R.string.backup_result_records_applied, r.recordsApplied).localizedDigits(rememberPersianUi()))
                    }
                    if (r.recordsKept > 0) {
                        Text(stringResource(R.string.backup_result_records_kept, r.recordsKept).localizedDigits(rememberPersianUi()))
                    }
                    if (r.ledgerPending > 0) {
                        Text(stringResource(R.string.backup_result_ledger_pending, r.ledgerPending).localizedDigits(rememberPersianUi()))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { result = null }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }
}

/**
 * Diagnostic log (stability item 1), opt-in: a toggle row like the
 * other Settings switches, default OFF, with a short description.
 * Turning it ON first shows a consent dialog (what is recorded, why
 * sending it helps, and that it only reaches the developer when the
 * user shares it); only بله enables it, and only then do the status
 * line and the share button appear. Turning it OFF hides the status
 * and the button again and deletes the log file, so the section looks
 * exactly like a fresh install. The share button stays disabled while
 * the log is empty, so there is never an empty file to send.
 */
@Composable
private fun DiagLogSection(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by viewModel.diagLogEnabled.collectAsState(initial = false)
    var showConsent by remember { mutableStateOf(false) }
    // Re-read after enabling: setEnabled(true) creates the file, and
    // the tick forces a fresh hasLog check once it exists.
    var logTick by remember { mutableStateOf(0) }
    val logFile = DiagLog.logFile()
    @Suppress("UNUSED_VARIABLE")
    val tick = logTick
    val hasLog = logFile?.isFile == true && logFile.length() > 0
    SectionCard(title = stringResource(R.string.diag_log_title), icon = AppIconKind.File) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.diag_log_enable),
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = enabled,
                onCheckedChange = { wantOn ->
                    if (wantOn) {
                        showConsent = true
                    } else {
                        scope.launch {
                            viewModel.setDiagLogEnabled(false)
                            DiagLog.setEnabled(false)
                        }
                    }
                }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.diag_log_desc),
            style = MaterialTheme.typography.bodyMedium
        )
        if (enabled) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(
                    if (hasLog) R.string.diag_log_ready else R.string.diag_log_empty
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            ActionButton(
                label = stringResource(R.string.diag_log_share),
                icon = null,
                primary = false,
                enabled = hasLog,
                onClick = {
                    DiagLog.shareIntent(context)?.let { intent ->
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(
                                    intent,
                                    context.getString(R.string.diag_log_title)
                                )
                            )
                        }
                    }
                }
            )
        }
    }
    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text(stringResource(R.string.diag_log_title)) },
            text = { Text(stringResource(R.string.diag_log_consent)) },
            confirmButton = {
                TextButton(onClick = {
                    showConsent = false
                    scope.launch {
                        viewModel.setDiagLogEnabled(true)
                        DiagLog.setEnabled(true)
                        logTick++
                    }
                }) { Text(stringResource(R.string.yes)) }
            },
            dismissButton = {
                TextButton(onClick = { showConsent = false }) {
                    Text(stringResource(R.string.no))
                }
            }
        )
    }
}

@Composable
private fun IntStepper(
    label: String,
    value: Int,
    step: Int,
    range: IntRange,
    onSet: (Int) -> Unit,
    /**
     * Called instead of [onSet] when a press would pass a bound, so the
     * caller can tell the user the limit instead of silently staying
     * put (the font-size case: minus at 10 looked like a broken app).
     */
    onMinLimit: (() -> Unit)? = null,
    onMaxLimit: (() -> Unit)? = null
) {
    StepperShell(
        label = label,
        valueText = value.toString().localizedDigits(rememberPersianUi()),
        onMinus = {
            val next = value - step
            if (next < range.first) onMinLimit?.invoke() else onSet(next)
        },
        onPlus = {
            val next = value + step
            if (next > range.last) onMaxLimit?.invoke() else onSet(next)
        }
    )
}

@Composable
private fun DoubleStepper(
    label: String,
    value: Double,
    step: Double,
    range: ClosedRange<Double>,
    onSet: (Double) -> Unit
) {
    fun Double.round1(): Double = kotlin.math.round(this * 10) / 10.0
    StepperShell(
        label = label,
        valueText = (if (value % 1.0 == 0.0) value.toInt().toString()
        else value.toString()).localizedDigits(rememberPersianUi()),
        onMinus = { onSet((value - step).round1().coerceIn(range)) },
        onPlus = { onSet((value + step).round1().coerceIn(range)) }
    )
}

/**
 * One stepper row: the label, and a soft pill holding [−] value [+]
 * as a single grouped control (the old rows floated two big outlined
 * buttons next to a "label: value" text).
 */
@Composable
private fun StepperShell(
    label: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepperKey("−", onMinus)
            Text(
                valueText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(46.dp)
            )
            StepperKey("+", onPlus)
        }
    }
}

@Composable
private fun StepperKey(glyph: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, style = MaterialTheme.typography.titleMedium)
    }
}

private fun Double.coerceIn(range: ClosedRange<Double>): Double =
    coerceAtLeast(range.start).coerceAtMost(range.endInclusive)
