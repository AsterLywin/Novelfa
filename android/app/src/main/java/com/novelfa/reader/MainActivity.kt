package com.novelfa.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.settings.SettingsViewModel
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.theme.buildPlainPalette
import com.novelfa.reader.theme.parseHex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    /**
     * Book opened from a file manager (ACTION_VIEW, WPF file-association
     * parity) or shared to the app (ACTION_SEND, e.g. Telegram's Share:
     * the file rides in EXTRA_STREAM; ACTION_SEND_MULTIPLE shares
     * 2+ files the same way, and the first one is opened).
     * singleTop + onNewIntent so tapping a file while the app is
     * open reuses this activity instead of stacking a new one.
     * Both actions land on OpeningScreen, straight into the
     * reader — never the library.
     */
    private var viewUri by mutableStateOf<Uri?>(null)
    private var openBookId by mutableStateOf<String?>(null)
    private var openStats by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        // targetSdk 35: Android 15 enforces edge-to-edge; Scaffolds apply the
        // WindowInsets padding so content stays clear of system bars.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        viewUri = extractBookUri(intent)
        openBookId = intent?.getStringExtra(com.novelfa.reader.widget.ContinueReadingWidget.EXTRA_OPEN_BOOK_ID)
        openStats = intent?.getBooleanExtra(com.novelfa.reader.widget.ContinueReadingWidget.EXTRA_OPEN_STATS, false) == true
        // Cold-start flash fix: read the appearance prefs ONCE, before the
        // first frame, and seed the UI with them. Without this the first
        // frames render with the collectAsState defaults (dark base,
        // default purple accent, no character theme, Persian) and then
        // visibly snap to the user's real theme when DataStore emits.
        // The preferences file is tiny; the read costs a few milliseconds
        // under the system launch window, far less than a wrong-theme
        // flash. A failed read falls back to the old defaults.
        //
        // ONE blocking wait for both pre-first-frame reads: the rank
        // bridge is created first so its preload (11 DataStore reads)
        // runs on IO CONCURRENTLY with the appearance snapshot,
        // instead of the old shape — appearance runBlocking, then a
        // second runBlocking that only then started the preload and
        // waited for all of it serially before the first frame.
        val prefsStore = PrefsStore(applicationContext)
        val rankBridge = PrefsStoreRankPrefs(prefsStore)
        var effectiveCharTheme = ""
        val appearance = runBlocking(Dispatchers.IO) {
            val snapshot = async {
                runCatching { prefsStore.appearanceSnapshot() }.getOrNull()
            }
            val snap = snapshot.await()
            // Startup reconcile (Windows SetCharacter parity, applied
            // to the stored value): a theme saved while unlocked must
            // never stay active after it stops being unlocked —
            // otherwise the app paints its colors while the picker
            // shows it locked (the active-but-locked state users
            // reported on Windows). The check MUST wait for the rank
            // bridge's preload: before it, maxRank reads -1 and
            // totalXp reads 0, so every theme looks locked and a
            // legitimate theme would be cleared on cold start. By
            // now the preload has had the whole appearance read to
            // finish in parallel. Unknown ids (find returns null) are
            // left alone — the app already renders plain colors.
            effectiveCharTheme = snap?.charTheme.orEmpty()
            if (effectiveCharTheme.isNotBlank()) {
                val storedTheme = CharacterThemes.find(effectiveCharTheme)
                if (storedTheme != null) {
                    runCatching {
                        rankBridge.awaitLoaded()
                        if (!RankService(rankBridge).isUnlocked(storedTheme)) {
                            prefsStore.setCharTheme("")
                            effectiveCharTheme = ""
                        }
                    }
                }
            }
            snap
        }
        // Apply the saved in-app language to this Activity's resources
        // BEFORE the first frame. String resources (and LocalConfiguration)
        // resolve from the Activity configuration, which nothing else
        // seeds at startup: setLocale's applyLocale only runs when the
        // user taps the language switch in Settings. Without this, a cold
        // start came up with the Compose layout direction following the
        // saved language (LTR for English) while every text still
        // resolved in the SYSTEM locale (Persian).
        appearance?.let { snap ->
            SettingsViewModel.applyLocale(this, snap.lang)
        }
        // Paint the window itself with the theme's background color so
        // even the pre-first-frame window matches the app.
        appearance?.let { snap ->
            val isLight = snap.theme == "light"
            val bg = effectiveCharTheme.takeIf { it.isNotBlank() }
                ?.let { CharacterThemes.find(it) }
                ?.let { parseHex(it.palette(isLight).bg) }
                ?: buildPlainPalette(isLight, snap.accent).bg
            window.setBackgroundDrawable(ColorDrawable(bg.toArgb()))
        }
        setContent {
            NovelfaApp(
                appearance = appearance?.copy(charTheme = effectiveCharTheme),
                openBookUri = viewUri,
                onBookUriConsumed = { viewUri = null },
                openBookId = openBookId,
                onBookIdConsumed = { openBookId = null },
                openStats = openStats,
                onStatsConsumed = { openStats = false }
            )
        }
    }

    override fun onStop() {
        super.onStop()
        // Progress/today-minutes may have changed while reading.
        com.novelfa.reader.widget.ContinueReadingWidget.requestUpdate(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractBookUri(intent)?.let { viewUri = it }
        intent.getStringExtra(com.novelfa.reader.widget.ContinueReadingWidget.EXTRA_OPEN_BOOK_ID)
            ?.let { openBookId = it }
        if (intent.getBooleanExtra(com.novelfa.reader.widget.ContinueReadingWidget.EXTRA_OPEN_STATS, false)) {
            openStats = true
        }
    }

    private fun extractBookUri(intent: Intent?): Uri? {
        return when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            // Share: the file is EXTRA_STREAM (a text share has none
            // and falls through as null — a normal launch).
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
                intent, Intent.EXTRA_STREAM, Uri::class.java
            )
            // Share of 2+ files: EXTRA_STREAM is a list, not one
            // Uri — open the first file, exactly as a single-file
            // share opens its one file. (Falling through to else
            // dropped the whole share: the library opened and
            // nothing was imported.)
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(
                intent, Intent.EXTRA_STREAM, Uri::class.java
            )?.firstOrNull()
            else -> null
        }
    }
}

/** Unwraps nested [ContextWrapper]s to locate the hosting [Activity], if any. */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
