package com.novelfa.reader.reader

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.Html
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.view.ViewTreeObserver
import com.novelfa.reader.R
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.FontStore
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.ReaderExtrasStore
import com.novelfa.reader.domain.localizedDigits
import com.novelfa.reader.domain.readerUiModeOf
import com.novelfa.reader.domain.perfProfileOf
import com.novelfa.reader.domain.particlesAllowed
import com.novelfa.reader.domain.ReaderUiMode
import com.novelfa.reader.domain.rememberPersianUi
import com.novelfa.reader.data.TextBookmark
import com.novelfa.reader.data.TextHighlight
import com.novelfa.reader.data.TextQuote
import com.novelfa.reader.data.sha256OfFile
import com.novelfa.reader.parser.BookFormat
import com.novelfa.reader.parser.PdfImageBook
import com.novelfa.reader.parser.engine.ArchiveCandidate
import com.novelfa.reader.parser.engine.ZipEngine
import com.novelfa.reader.parser.engine.ZipKind
import com.novelfa.reader.settings.SupportDialog
import com.novelfa.reader.settings.SupportTracker
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import com.novelfa.reader.theme.AppIcon
import com.novelfa.reader.theme.AppIconKind
import com.novelfa.reader.theme.ContrastIcon
import com.novelfa.reader.theme.Themes
import com.novelfa.reader.theme.hexToColor
import com.novelfa.reader.theme.ThemePreviewCard
import kotlin.math.roundToInt
import com.novelfa.reader.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import androidx.compose.material3.rememberDrawerState
import coil.compose.AsyncImage
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.theme.ParticleLayer
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.domain.ProgressionStore
import com.novelfa.reader.domain.ReadingStats
import com.novelfa.reader.domain.XpContentKeyResolver
import com.novelfa.reader.domain.XpStore
import com.novelfa.reader.theme.characterPages


/** Highlight colors offered for text highlights (light fills, so the mark text stays dark). */
internal val HIGHLIGHT_COLORS = listOf("#FFE45E", "#F8BBD0", "#C8E6C9", "#BBDEFB", "#E1BEE7")

/**
 * Mutable machinery for the vertical in-section restore (see
 * SectionPosition.kt). Deliberately NOT Compose state: it is mutated
 * from WebView bridge callbacks and must not recompose the reader.
 * All generation fields are docGen values, so a new document makes
 * every stale entry fail its comparison on its own — no reset needed.
 */
internal class SectionRestoreTracker {
    /** Latest position written to the store (the restore source of truth). */
    var saved: SectionPosition? = null
    /** Latest position reported by the page, before the save throttle. */
    var lastReported: SectionPosition? = null
    var lastSaveMs: Long = 0L
    /** Doc generation the initial restore ran for (-1 = none). */
    var restoredGen: Int = -1
    /** Doc generation a user scroll (scrollTop > 0) was seen in. */
    var scrolledGen: Int = -1
    /** Doc generation a restore scrollTop was captured for. */
    var appliedGen: Int = -1
    /** scrollTop the restore landed on (from the restore JS result). */
    var appliedTop: Int? = null
    /** Document height when the restore top was captured. */
    var appliedHeight: Int? = null
}

/**
 * Reader settings tapped but not yet persisted (font size /
 * spacing steppers): each tap applies live in the document via
 * one JS eval (HtmlBuilder.liveSettingsJs) and only the final
 * values reach the ViewModel — and its Room write + HTML patch —
 * once tapping pauses (debounced in ReaderScreen, flushed on
 * close). Null field = no pending change for that setting; the
 * steppers display pending ?: ViewModel value. Not Compose
 * state: taps bump `rev` to recompose, like the rest of the
 * reader machinery.
 */
internal class PendingReaderSettings {
    var fontSize: Int? = null
    var lineHeight: Double? = null
    var sideMargin: Int? = null
    var paragraphSpacing: Double? = null
    var job: Job? = null

    fun hasPending(): Boolean =
        fontSize != null || lineHeight != null ||
            sideMargin != null || paragraphSpacing != null

    /**
     * Persists the pending values through the ViewModel (which
     * also patches its HTML copy and bumps docGen; the caller
     * re-syncs the live document afterwards). Clears first, so a
     * tap landing mid-flush starts a fresh pending set instead
     * of being swallowed.
     */
    suspend fun flush(v: ReaderViewModel) {
        val f = fontSize; val lh = lineHeight
        val m = sideMargin; val para = paragraphSpacing
        fontSize = null; lineHeight = null
        sideMargin = null; paragraphSpacing = null
        if (f != null && f != v.fontSize) v.setFontSize(f)
        if (lh != null || m != null || para != null) {
            v.applySpacing(
                lh ?: v.lineHeight,
                m ?: v.sideMargin,
                para ?: v.paragraphSpacing
            )
        }
    }
}

