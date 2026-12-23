package com.novelfa.reader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "prefs")

class PrefsStore(private val context: Context) {

    companion object {
        val THEME = stringPreferencesKey("theme")
        val ACCENT = stringPreferencesKey("accent")
        val CHAR_THEME = stringPreferencesKey("charTheme")
        val FONT_SIZE = intPreferencesKey("fontSize")
        val SUPPORT_ENABLED = booleanPreferencesKey("supportEnabled")

        // Task 7 additive keys (RankService prefs "MaxRank"/"SecretThemes").
        val MAX_RANK = stringPreferencesKey("MaxRank")
        val SECRET_THEMES = stringPreferencesKey("SecretThemes")
        // Star-gate theme distribution (2026-12-17): grandfathered
        // pre-star-gate unlocks + one-time migration flag.
        val GRANDFATHERED_THEMES = stringPreferencesKey("GrandfatheredThemes")
        val STAR_GATE_MIGRATED = stringPreferencesKey("StarGateMigrated")
        // One-time 75-step grandfather latch (RankService.STEP75_KEY).
        // Must be a real DataStore key: without it the bridge had no
        // persist branch, the latch lived only in the in-memory cache,
        // and the migration re-ran (re-grandfathering by the old
        // 60-step table) on every cold start.
        val STEP75_MIGRATED = stringPreferencesKey("Step75Migrated")
        // XP rank system additive keys (XpStore, same cache pattern).
        val TOTAL_XP = stringPreferencesKey("TotalXp")
        val XP_LEDGER = stringPreferencesKey("XpLedger")
        val XP_PENDING = stringPreferencesKey("XpPendingLedger")
        val XP_MIGRATED = stringPreferencesKey("XpMigrated")
        val XP_CELEBRATED = stringPreferencesKey("XpCelebratedXp")
        val XP_REKEYED = stringPreferencesKey("XpRekeyed")
        val XP_RECOMPUTED = stringPreferencesKey("XpRecomputedV1")
        // Rank progression (prestige/achievements/quests): same
        // RankPrefs string-store pattern, key names owned by
        // ProgressionStore in domain/RankProgression.kt.
        val PROGRESSION_ACHIEVEMENTS = stringPreferencesKey("ProgressionAchievements")
        val PROGRESSION_QUESTS = stringPreferencesKey("ProgressionQuests")
        val PROGRESSION_COUNTERS = stringPreferencesKey("ProgressionCounters")
        val LIFETIME_READING_MINUTES = stringPreferencesKey("LifetimeReadingMinutes")
        // Monotonic max-seen date (yyyy-MM-dd) for quest evaluation:
        // a rewound clock must not re-open already-claimed daily/
        // weekly quest periods (ProgressionStore.MAX_SEEN_DATE_KEY).
        val PROGRESSION_MAX_SEEN_DATE = stringPreferencesKey("ProgressionMaxSeenDate")
        // Lifetime reading SECONDS, accumulated in the same
        // transaction that adds to the per-day history (see
        // addTodayReadSeconds): the history prunes at 90 days and
        // the readers add 30 s chunks, so minutes alone would lose
        // both the pruned days and every sub-minute remainder.
        // RankHook folds seconds/60 into LifetimeReadingMinutes.
        val LIFETIME_READING_SECONDS = longPreferencesKey("LifetimeReadingSeconds")

        // Task 8 additive keys (PIN hash, support counter, locale, reader defaults).
        val PIN_HASH = stringPreferencesKey("pinHash")
        // PIN brute-force throttle, persisted (an in-memory-only throttle
        // was reset by force-stopping the app, defeating the lockout).
        val PIN_FAILURES = intPreferencesKey("pinFailures")
        val PIN_LOCKED_UNTIL = longPreferencesKey("pinLockedUntil")
        // Elapsed-realtime start of the PIN lockout (see PinThrottle):
        // the wall-clock expiry above is kept only as a reboot fallback.
        val PIN_LOCK_START_ELAPSED = longPreferencesKey("pinLockStartElapsed")
        val SUPPORT_SECONDS = intPreferencesKey("supportSeconds")
        val LANG = stringPreferencesKey("Lang")
        val FONT_FAMILY = stringPreferencesKey("fontFamily")
        val READER_LINE_HEIGHT = stringPreferencesKey("readerLineHeight")
        val READER_MARGIN = stringPreferencesKey("readerMargin")
        val READER_SPACING = stringPreferencesKey("readerSpacing")
        val PROFILE_NAME = stringPreferencesKey("profileName")
        val AVATAR = stringPreferencesKey("avatarPath")
        // WPF parity: animated character-theme particle layer (default off,
        // like the desktop client's "0").
        val THEME_PARTICLES = booleanPreferencesKey("themeParticles")
        val PERF_PROFILE = stringPreferencesKey("smartPerfProfile")
        val LIBRARY_UI_MODE = stringPreferencesKey("smartLibraryUiMode")
        val READER_UI_MODE = stringPreferencesKey("smartReaderUiMode")
        val THEME_PARTICLES_LOW_END = booleanPreferencesKey("themeParticlesLowEnd")
        // Status preset collections seeded once (upstream CollectionPresets flag).
        val COLLECTION_PRESETS = booleanPreferencesKey("collectionPresets")
        // Smart reading (upstream SmartSettings, Ali 2026-11-23):
        // auto-scroll mode ("off" | "step" | "smooth"), its step/smooth
        // config, eye care (warmth 0-60, brightness 45-100), reading
        // speed (WPM 80-600) and the daily goal (minutes 5-300).
        val SMART_AUTOSCROLL_MODE = stringPreferencesKey("smartAutoScrollMode")
        val SMART_AUTOSCROLL_INTERVAL = stringPreferencesKey("smartAutoScrollInterval")
        val SMART_AUTOSCROLL_STEP = intPreferencesKey("smartAutoScrollStep")
        val SMART_AUTOSCROLL_SPEED = intPreferencesKey("smartAutoScrollSpeed")
        val SMART_AUTOSCROLL_AUTONEXT = booleanPreferencesKey("smartAutoScrollAutoNext")
        val SMART_AUTOSCROLL_PAUSE = booleanPreferencesKey("smartAutoScrollPause")
        val SMART_EYE_WARMTH = intPreferencesKey("smartEyeWarmth")
        val SMART_BRIGHTNESS = intPreferencesKey("smartBrightness")
        val SMART_WPM = intPreferencesKey("smartWpm")
        val SMART_DAILY_GOAL_MIN = intPreferencesKey("smartDailyGoalMin")
        // Seconds read today, keyed by date (upstream TodayReadSeconds):
        // the date guards the rollover — a stale date reads as 0.
        val SMART_TODAY_DATE = stringPreferencesKey("smartTodayDate")
        val SMART_TODAY_SECONDS = intPreferencesKey("smartTodaySeconds")
        val READING_HISTORY = stringPreferencesKey("readingHistory")
        val GUIDE_SHOWN = booleanPreferencesKey("guideShown")
        // Reading layout mode (replaces the old continuous toggle).
        val READING_MODE = stringPreferencesKey("readingMode")
        // Footnote display: "popup" (default — the note opens in a
        // window on the same page) or "navigate" (tapping a
        // footnote reference jumps to the note).
        val FOOTNOTE_DISPLAY = stringPreferencesKey("footnoteDisplay")
        // One-time migration marker (2026-12-13): installs from
        // before the popup default could hold a persisted
        // "navigate" the user never chose (the spacing-dialog
        // reset bug wrote it), so the popup "never worked" on
        // those phones. The first read after this marker flips a
        // stored "navigate" back to "popup" once; any later
        // explicit choice sets the marker and sticks.
        val FOOTNOTE_DISPLAY_MIGRATED =
            booleanPreferencesKey("footnoteDisplayMigrated")
        // Native comic viewer page background: "dark" (default, the
        // old 0xFF1E1E1E letterbox), "black" or "white".
        val COMIC_BACKGROUND = stringPreferencesKey("comicBackground")
        // Reader top safe area (2026-12-23): extra top padding
        // (dp 0..64) on top of the automatic status-bar/cutout
        // inset in the text reader; image reader opt-in toggle
        // (default off so full-page manhwa is unchanged).
        val READER_TOP_EXTRA_PADDING = intPreferencesKey("readerTopExtraPadding")
        val COMIC_TOP_SAFE_AREA = booleanPreferencesKey("comicTopSafeArea")
        // Native comic viewer cut margin (default off): trim the
        // detected content box around each page at display time.
        val COMIC_CUT_MARGIN = booleanPreferencesKey("comicCutMargin")
        // Kept margins after auto-cropping, percent 0..100
        // (ComicScreen's set_img_crop_auto_pad_h/v): each side
        // grows by this percent of the larger margin on its axis.
        val COMIC_CROP_PAD_H = intPreferencesKey("comicCropPadH")
        val COMIC_CROP_PAD_V = intPreferencesKey("comicCropPadV")
        // Native comic viewer padding switch (ComicScreen's
        // set_img_padding_yn, default off).
        val COMIC_PADDING_ENABLED = booleanPreferencesKey("comicPaddingEnabled")
        // Padding ratio, percent 0..40 (ComicScreen's
        // set_img_padding_ratio, SeekBar max 400 -> 0..0.4).
        // NOTE: this key briefly held dp values (0/8/16/24) in
        // an unshipped commit; the unit is percent now, and no
        // APK ever shipped the dp meaning, so no migration.
        val COMIC_PAGE_MARGIN = intPreferencesKey("comicPageMarginPct")
        // Native comic viewer page fit (ComicScreen's
        // set_img_fitscreen: 0 off / 1 height / 2 width / 3
        // stretch): "width" (default, the old behaviour), "height",
        // "original" (native pixels, pannable both ways) or
        // "stretch" (fill the screen, aspect ignored). Paged mode
        // only; continuous mode always shows native size.
        val COMIC_FIT_MODE = stringPreferencesKey("comicFitMode")
        // Native comic viewer page direction (ComicScreen's
        // set_img_page_direction_pager): true (default) = right to
        // left, the reading direction of the translated books this
        // viewer was built for; false = left to right.
        val COMIC_DIRECTION_RTL = booleanPreferencesKey("comicDirectionRtl")
        // Native comic viewer sharpen (ComicScreen's
        // set_img_filter_sharp_yn, default off): unsharp masking
        // after crop/upscale, strength = level / 10.
        val COMIC_SHARPEN = booleanPreferencesKey("comicSharpen")
        val COMIC_SHARPEN_LEVEL = intPreferencesKey("comicSharpenLevel")
        // Native comic viewer dual page (ComicScreen's 2p view,
        // default off): in paged mode two pages sit side by side
        // per screen, and a single landscape page is split across
        // the pair (its halves, reading order first). Continuous
        // mode ignores it — a strip is one page wide by
        // definition. Paged only, like fit/direction/zoom.
        val COMIC_DUAL_PAGE = booleanPreferencesKey("comicDualPage")
        // Dual page solo cover (default ON): the first page
        // (the cover) sits alone and pairing starts from
        // page 2 — the print convention Koma follows, so
        // spreads land as (2,3), (4,5)… instead of the cover
        // glued to page 2 and every spread shifted by one.
        val COMIC_DUAL_SOLO_COVER = booleanPreferencesKey("comicDualSoloCover")
        // Native comic viewer filters (ComicScreen's filter
        // dialog, all default off): grayscale, contrast by
        // histogram equalisation on luma, invert. Applied after
        // crop/upscale/sharpen, bitmap pages only (animated
        // pages play as-is, like sharpen).
        val COMIC_FILTER_GRAY = booleanPreferencesKey("comicFilterGray")
        val COMIC_FILTER_CONTRAST = booleanPreferencesKey("comicFilterContrast")
        val COMIC_FILTER_INVERT = booleanPreferencesKey("comicFilterInvert")
        // Native comic viewer upscale interpolation (ComicScreen's
        // set_img_filter_upscale_mode): "linear", "cubic"
        // (default — the behaviour before this setting existed),
        // "lanczos". Upscale only; downscale stays area-average.
        val COMIC_UPSCALE_MODE = stringPreferencesKey("comicUpscaleMode")
        // Native comic viewer volume-key turning (default off:
        // volume keys normally adjust volume, and hijacking them
        // is a choice, not a default): volume down = next page,
        // volume up = previous page.
        val COMIC_VOLUME_KEYS = booleanPreferencesKey("comicVolumeKeys")
        // Koma reader settings (defaults match Koma): keep the
        // screen awake in the viewer, show the page indicator,
        // start immersive (chrome hidden), show a time/battery
        // overlay while immersive, and lock orientation
        // ("auto" | "portrait" | "landscape").
        val COMIC_KEEP_SCREEN_ON = booleanPreferencesKey("comicKeepScreenOn")
        val COMIC_SHOW_PAGE_NUMBERS = booleanPreferencesKey("comicShowPageNumbers")
        val COMIC_IMMERSIVE = booleanPreferencesKey("comicImmersiveMode")
        val COMIC_STATUS_OVERLAY = booleanPreferencesKey("comicShowStatusOverlay")
        val COMIC_ORIENTATION_LOCK = stringPreferencesKey("comicOrientationLock")
        val COMIC_TAP_HINT_SEEN = booleanPreferencesKey("comicTapHintSeen")
        // Native comic viewer reading mode, separate from the
        // shared readingMode: the comic viewer keeps its own
        // choice so changing it never moves the EPUB reader.
        // Null = follow the shared key, so existing users keep
        // their mode until they change it in the comic viewer.
        // A stale saved "horizontal" value (the removed strip
        // mode) falls back to paged in ReadingMode.fromKey.
        val COMIC_READING_MODE = stringPreferencesKey("comicReadingMode")
        // Koma parity: vertical-strip gap between pages, dp
        // 0..64 (default 0 = pages touch, the old behaviour).
        // Distinct from COMIC_PAGE_MARGIN, which shrinks each
        // page by a padding percent.
        val COMIC_PAGE_GAP = intPreferencesKey("comicPageGapDp")
        // Koma parity: cap on strip page width, dp; 0 = off
        // (full width), otherwise 480..1200, centred.
        val COMIC_MAX_CONTENT_WIDTH = intPreferencesKey("comicMaxContentWidthDp")
        // Koma parity: default zoom percent 25..300 (default
        // 100) applied when a paged comic opens without a
        // per-book zoom step above fit-width.
        val COMIC_DEFAULT_ZOOM_PCT = intPreferencesKey("comicDefaultZoomPct")
        // Koma parity: strip auto-scroll speed, px/s 20..600
        // (default 140, Koma's default). Playing state itself
        // is session-only in the viewer, never persisted.
        val COMIC_AUTO_SCROLL_SPEED =
            intPreferencesKey("comicAutoScrollSpeed")
        // Koma per-series profiles (default ON, like Koma): when
        // on, the comic viewer remembers mode/direction/fit/gap/
        // width/zoom/filters/dual per series and reapplies them
        // on open. Profiles live as one JSON map (series key ->
        // profile) in COMIC_SERIES_PROFILES.
        val COMIC_PER_SERIES_PROFILES =
            booleanPreferencesKey("comicPerSeriesProfiles")
        val COMIC_SERIES_PROFILES = stringPreferencesKey("comicSeriesProfiles")
        // Mihon reader settings (2026-12-15): tap-zone layout
        // ("default" | "lshape" | "edge" | "rightleft"), inverted
        // tap zones, long-tap action ("none" | "bookmark" |
        // "overview" | "settings"), page-turn transitions,
        // double-tap zoom + its animation speed (ms 50..400,
        // default 120 = the old fixed duration), zoom start
        // position ("center" | "topleft" | "topright"),
        // navigate-pan (tap next pans a zoomed page first),
        // split wide pages in single paged mode, inverted dual
        // page order, brightness overlay (-50..50, 0 = off),
        // and a reading-mode snackbar on open.
        val COMIC_TAP_ZONE_LAYOUT = stringPreferencesKey("comicTapZoneLayout")
        val COMIC_INVERT_TAP_ZONES = booleanPreferencesKey("comicInvertTapZones")
        val COMIC_LONG_TAP_ACTION = stringPreferencesKey("comicLongTapAction")
        val COMIC_PAGE_TRANSITIONS = booleanPreferencesKey("comicPageTransitions")
        val COMIC_DOUBLE_TAP_ZOOM = booleanPreferencesKey("comicDoubleTapZoom")
        val COMIC_DOUBLE_TAP_ZOOM_SPEED =
            intPreferencesKey("comicDoubleTapZoomSpeedMs")
        val COMIC_ZOOM_START_POSITION =
            stringPreferencesKey("comicZoomStartPosition")
        val COMIC_NAVIGATE_PAN = booleanPreferencesKey("comicNavigatePan")
        val COMIC_SPLIT_WIDE_PAGES = booleanPreferencesKey("comicSplitWidePages")
        val COMIC_DUAL_INVERT_ORDER = booleanPreferencesKey("comicDualInvertOrder")
        val COMIC_BRIGHTNESS = intPreferencesKey("comicBrightness")
        val COMIC_SHOW_MODE_TOAST = booleanPreferencesKey("comicShowModeToast")
        // Safe (fast) import: single-read copy + deferred generated
        // covers, toggled from Settings. Default ON: it only changes
        // how import reads and when covers are built, never the book
        // itself, the reader, or books already in the library.
        val FAST_IMPORT = booleanPreferencesKey("fastImport")
        // Library display titles: ON = the library shows the cleaned
        // file name for every book (upstream LibraryService parity,
        // 2026-11-01: AssignDisplayTitles always uses the file name),
        // OFF = the stored title inside the file, with the old
        // duplicate/generic/UUID fallback to the file name. Toggled
        // from Settings; display-only, it never renames a file, a
        // stored title, a record, or a backup entry.
        val LIBRARY_FILE_NAME_TITLE = booleanPreferencesKey("libraryFileNameTitle")
        // In-place import: ON = new imports are read where they
        // live instead of copied into filesDir/books (see
        // InPlaceSource). Default OFF: the copy behaviour is the
        // safe one, and the switch only affects imports started
        // after it changes; books already in the library keep
        // their mode forever.
        val IN_PLACE_IMPORT = booleanPreferencesKey("inPlaceImport")
        // Diagnostic log (Settings > Diagnostics): ON = errors and
        // warnings are written to the capped log file the user can
        // share; OFF = nothing is written and the file is deleted.
        // Default OFF: diagnostics are opt-in, and a fresh install
        // collects nothing.
        val DIAG_LOG_ENABLED = booleanPreferencesKey("diagLogEnabled")
        // Backup/restore: lifetime finished-books floor restored from a
        // backup (see BackupService). Effective finished count is
        // max(libraryFinished, floor) so a restored record survives an
        // empty library on a new device; monotonic, never decreases.
        val FINISHED_BOOKS_RESTORED = intPreferencesKey("FinishedBooksRestored")
        val PENDING_DELETE_IDS = stringPreferencesKey("PendingDeleteIds")
        // Upstream CollectionRegistry parity: manually-created collection
        // names (including empty ones, which have no books to anchor them).
        val MANUAL_COLLECTIONS = stringSetPreferencesKey("manualCollections")
        // Phase 2 (ADR-4 / DB-01): content hashes of private books
        // that were deleted. Local only, never exported; see
        // [privateContentHashesNow].
        val PRIVATE_CONTENT_HASHES = stringSetPreferencesKey("privateContentHashes")
        private val SHA256_HEX = Regex("[0-9a-f]{64}")
    }

    val theme: Flow<String> = context.dataStore.data.map { it[THEME] ?: "dark" }
    val accent: Flow<String> = context.dataStore.data.map { it[ACCENT] ?: "#7C3AED" }
    val charTheme: Flow<String> = context.dataStore.data.map { it[CHAR_THEME] ?: "" }
    val fontSize: Flow<Int> = context.dataStore.data.map { it[FONT_SIZE] ?: 18 }
    val supportEnabled: Flow<Boolean> = context.dataStore.data.map { it[SUPPORT_ENABLED] ?: true }

    // Task 8 additive flows (locale + reader defaults; theme/accent/charTheme/
    // fontSize/supportEnabled already exist above).
    val lang: Flow<String> = context.dataStore.data.map { it[LANG] ?: "fa" }
    val fontFamily: Flow<String> = context.dataStore.data.map { it[FONT_FAMILY] ?: "" }
    val readerLineHeight: Flow<String> = context.dataStore.data.map { it[READER_LINE_HEIGHT] ?: "1.8" }
    val readerMargin: Flow<String> = context.dataStore.data.map { it[READER_MARGIN] ?: "16" }
    val readerSpacing: Flow<String> = context.dataStore.data.map { it[READER_SPACING] ?: "0.6" }
    val profileName: Flow<String> = context.dataStore.data.map { it[PROFILE_NAME] ?: "" }
    /** Custom avatar file path; blank = default Novelfa icon. */
    val avatarPath: Flow<String> = context.dataStore.data.map { it[AVATAR] ?: "" }
    /** Lifetime finished-books floor restored from a backup (default 0). */
    val finishedBooksRestored: Flow<Int> =
        context.dataStore.data.map { it[FINISHED_BOOKS_RESTORED] ?: 0 }
    /** Animated character-theme particles behind the library (default off). */
    val themeParticles: Flow<Boolean> = context.dataStore.data.map { it[THEME_PARTICLES] ?: false }
    val perfProfile: Flow<String> = context.dataStore.data.map { it[PERF_PROFILE] ?: "auto" }
    val libraryUiMode: Flow<String> =
        context.dataStore.data.map { it[LIBRARY_UI_MODE] ?: "standard" }
    val readerUiMode: Flow<String> =
        context.dataStore.data.map { it[READER_UI_MODE] ?: "standard" }
    /** Weak-phone mode: halve the particle count, like WPF PerfHint.LowEnd (default off). */
    val themeParticlesLowEnd: Flow<Boolean> =
        context.dataStore.data.map { it[THEME_PARTICLES_LOW_END] ?: false }
    /** Status preset collections seeded once (upstream CollectionPresets flag). */
    val collectionPresetsSeeded: Flow<Boolean> =
        context.dataStore.data.map { it[COLLECTION_PRESETS] ?: false }

    /** Smart auto-scroll mode: "off" (default) | "step" | "smooth". */
    val smartAutoScrollMode: Flow<String> =
        context.dataStore.data.map { it[SMART_AUTOSCROLL_MODE] ?: "off" }
    /** Step-mode interval, seconds (0.5-30, default 2.0). */
    val smartAutoScrollInterval: Flow<Double> = context.dataStore.data.map {
        (it[SMART_AUTOSCROLL_INTERVAL]?.toDoubleOrNull() ?: 2.0).coerceIn(0.5, 30.0)
    }
    /** Step-mode step, % of the viewport (10-100, default 45). */
    val smartAutoScrollStep: Flow<Int> =
        context.dataStore.data.map { (it[SMART_AUTOSCROLL_STEP] ?: 45).coerceIn(10, 100) }
    /** Smooth-mode speed, px/s (10-240, default 45). */
    val smartAutoScrollSpeed: Flow<Int> =
        context.dataStore.data.map { (it[SMART_AUTOSCROLL_SPEED] ?: 45).coerceIn(10, 240) }
    /** Auto-scroll moves to the next chapter at the end (default true). */
    val smartAutoScrollAutoNext: Flow<Boolean> =
        context.dataStore.data.map { it[SMART_AUTOSCROLL_AUTONEXT] ?: true }
    /** A user scroll pauses auto-scroll for 2.5 s (default true). */
    val smartAutoScrollPause: Flow<Boolean> =
        context.dataStore.data.map { it[SMART_AUTOSCROLL_PAUSE] ?: true }
    /** Eye-care warmth, 0-60 (default 0 = off). */
    val smartEyeWarmth: Flow<Int> =
        context.dataStore.data.map { (it[SMART_EYE_WARMTH] ?: 0).coerceIn(0, 60) }
    /** Reader brightness, 45-100 (default 100 = off). */
    val smartBrightness: Flow<Int> =
        context.dataStore.data.map { (it[SMART_BRIGHTNESS] ?: 100).coerceIn(45, 100) }
    /** Reading speed, words per minute (80-600, default 210). */
    val smartWpm: Flow<Int> =
        context.dataStore.data.map { (it[SMART_WPM] ?: 210).coerceIn(80, 600) }
    /** Daily reading goal, minutes (5-300, default 30). */
    val smartDailyGoalMin: Flow<Int> =
        context.dataStore.data.map { (it[SMART_DAILY_GOAL_MIN] ?: 30).coerceIn(5, 300) }
    /** Seconds read today (0 when the stored date is not today). */
    val todayReadSeconds: Flow<Int> = context.dataStore.data.map { prefs ->
        val today = todayKey()
        if ((prefs[SMART_TODAY_DATE] ?: "") != today) 0
        else (prefs[SMART_TODAY_SECONDS] ?: 0).coerceIn(0, 86_400)
    }

    /** Today's date key, "yyyy-MM-dd" in the device's local zone. */
    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())

    /**
     * Add seconds read today (upstream SmartSettings.AddTodayReadSeconds):
     * a stale stored date resets the counter first; the total caps at
     * one day. Called in 30 s chunks while the reader is open.
     */
    /** Per-day reading seconds history (last ~90 days). */
    val readingHistory: Flow<Map<String, Int>> = context.dataStore.data.map { prefs ->
        val h = com.novelfa.reader.domain.ReadingStats.parse(prefs[READING_HISTORY])
        // Migration: seed from the legacy today-only counter.
        val today = todayKey()
        if (h.isEmpty() && (prefs[SMART_TODAY_DATE] ?: "") == today) {
            val sec = (prefs[SMART_TODAY_SECONDS] ?: 0).coerceIn(0, 86_400)
            if (sec > 0) mapOf(today to sec) else h
        } else h
    }

    suspend fun addTodayReadSeconds(deltaSec: Int) {
        if (deltaSec <= 0) return
        val today = todayKey()
        context.dataStore.edit { prefs ->
            val cur = if ((prefs[SMART_TODAY_DATE] ?: "") == today) {
                (prefs[SMART_TODAY_SECONDS] ?: 0).coerceIn(0, 86_400)
            } else 0
            prefs[SMART_TODAY_DATE] = today
            prefs[SMART_TODAY_SECONDS] = minOf(86_400, cur + deltaSec)
            val hist = com.novelfa.reader.domain.ReadingStats.parse(prefs[READING_HISTORY])
            val seeded = if (hist.isEmpty() && cur > 0) mapOf(today to cur) else hist
            val newHist = com.novelfa.reader.domain.ReadingStats.add(seeded, today, deltaSec)
            prefs[READING_HISTORY] =
                com.novelfa.reader.domain.ReadingStats.serialize(newHist)
            // Lifetime seconds (seed + increment, never double-counted):
            // the first add after this key exists seeds from the
            // history as it stood BEFORE this delta (the seeded map,
            // today included), then only the seconds this call
            // actually landed in the history (cap-aware: a day
            // already at 86,400 s adds 0) are incremented. Later
            // adds only increment, so the 90-day prune can never
            // rewind or re-add a day. A backup restore that merges
            // history without touching this key is folded in by
            // RankHook's seed (max of history minutes vs lifetime).
            val landed = ((newHist[today] ?: 0) - (seeded[today] ?: 0))
                .coerceAtLeast(0)
            val lifetimeBefore = prefs[LIFETIME_READING_SECONDS]
                ?: seeded.values.sum().toLong()
            prefs[LIFETIME_READING_SECONDS] = lifetimeBefore + landed
        }
    }

    /** Lifetime reading seconds (see [LIFETIME_READING_SECONDS]); 0 when never seeded. */
    suspend fun lifetimeReadingSeconds(): Long =
        context.dataStore.data.map {
            (it[LIFETIME_READING_SECONDS] ?: 0L).coerceAtLeast(0L)
        }.first()

    /** Merge a backup's reading history (per-day max wins). */
    suspend fun mergeReadingHistory(raw: String) {
        val incoming = com.novelfa.reader.domain.ReadingStats.parse(raw)
        if (incoming.isEmpty()) return
        context.dataStore.edit { prefs ->
            val cur = com.novelfa.reader.domain.ReadingStats.parse(prefs[READING_HISTORY])
            val merged = (cur.keys + incoming.keys).associateWith {
                maxOf(cur[it] ?: 0, incoming[it] ?: 0)
            }
            prefs[READING_HISTORY] =
                com.novelfa.reader.domain.ReadingStats.serialize(merged)
        }
    }

    /** First-run guide shown (set on Done/Skip; never for existing users). */
    val guideShown: Flow<Boolean> = context.dataStore.data.map { it[GUIDE_SHOWN] ?: false }
    /** Reading layout mode key: "paged" (default) or "continuous". */
    val readingMode: Flow<String> = context.dataStore.data.map { it[READING_MODE] ?: "paged" }
    /** Native comic viewer page background: "dark" (default), "black" or "white". */
    val comicBackground: Flow<String> =
        context.dataStore.data.map { it[COMIC_BACKGROUND] ?: "dark" }
    /** Extra top padding (dp 0..64) beyond the automatic safe inset. */
    val readerTopExtraPadding: Flow<Int> =
        context.dataStore.data.map { (it[READER_TOP_EXTRA_PADDING] ?: 0).coerceIn(0, 64) }
    /** Image reader top safe area (default off). */
    val comicTopSafeArea: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_TOP_SAFE_AREA] ?: false }
    /** Native comic viewer cut margin (default off). */
    val comicCutMargin: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_CUT_MARGIN] ?: false }
    /** Kept margin after auto-cropping, horizontal percent 0..100 (default 0). */
    val comicCropPadH: Flow<Int> =
        context.dataStore.data.map { it[COMIC_CROP_PAD_H] ?: 0 }
    /** Kept margin after auto-cropping, vertical percent 0..100 (default 0). */
    val comicCropPadV: Flow<Int> =
        context.dataStore.data.map { it[COMIC_CROP_PAD_V] ?: 0 }
    /** Native comic viewer padding switch (default off). */
    val comicPaddingEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_PADDING_ENABLED] ?: false }
    /** Native comic viewer padding ratio, percent 0..40 (default 0). */
    val comicPageMargin: Flow<Int> =
        context.dataStore.data.map { it[COMIC_PAGE_MARGIN] ?: 0 }
    val comicFitMode: Flow<String> =
        context.dataStore.data.map { it[COMIC_FIT_MODE] ?: "width" }
    val comicDirectionRtl: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_DIRECTION_RTL] ?: true }
    val comicSharpen: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_SHARPEN] ?: false }
    val comicSharpenLevel: Flow<Int> =
        context.dataStore.data.map { it[COMIC_SHARPEN_LEVEL] ?: 5 }
    /** Native comic viewer dual page (default off, paged mode only). */
    val comicDualPage: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_DUAL_PAGE] ?: false }
    /** Dual page solo cover (default on; see COMIC_DUAL_SOLO_COVER). */
    val comicDualSoloCover: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_DUAL_SOLO_COVER] ?: true }
    /** Native comic viewer filters (all default off). */
    val comicFilterGray: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_FILTER_GRAY] ?: false }
    val comicFilterContrast: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_FILTER_CONTRAST] ?: false }
    val comicFilterInvert: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_FILTER_INVERT] ?: false }
    /** Native comic viewer upscale interpolation (default "cubic"). */
    val comicUpscaleMode: Flow<String> =
        context.dataStore.data.map { it[COMIC_UPSCALE_MODE] ?: "cubic" }
    /** Native comic viewer volume-key turning (default off). */
    val comicVolumeKeys: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_VOLUME_KEYS] ?: false }
    val comicKeepScreenOn: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_KEEP_SCREEN_ON] ?: false }
    val comicShowPageNumbers: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_SHOW_PAGE_NUMBERS] ?: true }
    val comicImmersiveMode: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_IMMERSIVE] ?: false }
    val comicShowStatusOverlay: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_STATUS_OVERLAY] ?: true }
    val comicOrientationLock: Flow<String> =
        context.dataStore.data.map { it[COMIC_ORIENTATION_LOCK] ?: "auto" }
    /** First-open tap hint shown once (default not seen). */
    val comicTapHintSeen: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_TAP_HINT_SEEN] ?: false }
    /** Native comic viewer mode override (null = follow shared mode). */
    val comicReadingMode: Flow<String?> =
        context.dataStore.data.map { it[COMIC_READING_MODE] }
    /** Strip page gap, dp 0..64 (default 0). */
    val comicPageGap: Flow<Int> =
        context.dataStore.data.map { (it[COMIC_PAGE_GAP] ?: 0).coerceIn(0, 64) }
    /** Strip page width cap, dp; 0 = off (default). */
    val comicMaxContentWidth: Flow<Int> =
        context.dataStore.data.map {
            // Guard the read too: a stale/small stored value
            // must never narrow the strip — below the slider's
            // 480 floor means off (full width).
            val v = it[COMIC_MAX_CONTENT_WIDTH] ?: 0
            if (v < 480) 0 else v.coerceAtMost(1200)
        }
    /** Default paged zoom percent 25..300 (default 100). */
    val comicDefaultZoomPct: Flow<Int> =
        context.dataStore.data.map { (it[COMIC_DEFAULT_ZOOM_PCT] ?: 100).coerceIn(25, 300) }
    /** Strip auto-scroll speed, px/s 20..600 (default 140). */
    val comicAutoScrollSpeed: Flow<Int> =
        context.dataStore.data.map {
            (it[COMIC_AUTO_SCROLL_SPEED] ?: 140).coerceIn(20, 600)
        }
    /** Koma per-series profiles toggle (default ON). */
    val comicPerSeriesProfiles: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_PER_SERIES_PROFILES] ?: true }
    /** All saved per-series comic profiles, by series key. */
    val comicSeriesProfiles: Flow<Map<String, ComicSeriesProfile>> =
        context.dataStore.data.map {
            decodeComicSeriesProfiles(it[COMIC_SERIES_PROFILES] ?: "")
        }
    /** Mihon tap-zone layout (default "default"; see COMIC_TAP_ZONE_LAYOUT). */
    val comicTapZoneLayout: Flow<String> =
        context.dataStore.data.map { it[COMIC_TAP_ZONE_LAYOUT] ?: "default" }
    val comicInvertTapZones: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_INVERT_TAP_ZONES] ?: false }
    /** Mihon long-tap action (default "none" = old behaviour). */
    val comicLongTapAction: Flow<String> =
        context.dataStore.data.map { it[COMIC_LONG_TAP_ACTION] ?: "none" }
    /** Page-turn transitions (default ON = the old shrink/fade turn). */
    val comicPageTransitions: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_PAGE_TRANSITIONS] ?: true }
    /** Double-tap zoom (default ON = the old behaviour). */
    val comicDoubleTapZoom: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_DOUBLE_TAP_ZOOM] ?: true }
    /** Double-tap zoom animation, ms 50..400 (default 120). */
    val comicDoubleTapZoomSpeed: Flow<Int> =
        context.dataStore.data.map {
            (it[COMIC_DOUBLE_TAP_ZOOM_SPEED] ?: 120).coerceIn(50, 400)
        }
    /** Zoom start position (default "center"). */
    val comicZoomStartPosition: Flow<String> =
        context.dataStore.data.map { it[COMIC_ZOOM_START_POSITION] ?: "center" }
    val comicNavigatePan: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_NAVIGATE_PAN] ?: false }
    val comicSplitWidePages: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_SPLIT_WIDE_PAGES] ?: false }
    val comicDualInvertOrder: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_DUAL_INVERT_ORDER] ?: false }
    /** Brightness overlay, -50..50 (default 0 = off). */
    val comicBrightness: Flow<Int> =
        context.dataStore.data.map { (it[COMIC_BRIGHTNESS] ?: 0).coerceIn(-50, 50) }
    val comicShowModeToast: Flow<Boolean> =
        context.dataStore.data.map { it[COMIC_SHOW_MODE_TOAST] ?: false }
    /** Safe import toggle (default ON; see FAST_IMPORT). */
    val fastImport: Flow<Boolean> = context.dataStore.data.map { it[FAST_IMPORT] ?: true }

    val diagLogEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[DIAG_LOG_ENABLED] ?: false }
    /** Library file-name titles (default ON; see LIBRARY_FILE_NAME_TITLE). */
    val fileNameTitle: Flow<Boolean> =
        context.dataStore.data.map { it[LIBRARY_FILE_NAME_TITLE] ?: true }
    /** In-place import toggle (default OFF; see IN_PLACE_IMPORT). */
    val inPlaceImport: Flow<Boolean> = context.dataStore.data.map { it[IN_PLACE_IMPORT] ?: false }

    /** The appearance values the first frame is painted with. */
    data class Appearance(
        val theme: String,
        val accent: String,
        val charTheme: String,
        val lang: String
    )

    /**
     * One-shot read of the appearance prefs, used by MainActivity BEFORE
     * the first frame: the flows above only emit after composition has
     * started, so seeding [collectAsState] with their built-in defaults
     * painted every cold start in the default dark/purple/fa for a few
     * frames and then snapped to the user's real theme. Reading the
     * (tiny) preferences file once up front removes that flash.
     * Defaults here MUST match the flows above.
     */
    suspend fun appearanceSnapshot(): Appearance {
        val p = context.dataStore.data.first()
        return Appearance(
            theme = p[THEME] ?: "dark",
            accent = p[ACCENT] ?: "#7C3AED",
            charTheme = p[CHAR_THEME] ?: "",
            lang = p[LANG] ?: "fa"
        )
    }

    suspend fun setTheme(value: String) {
        context.dataStore.edit { it[THEME] = value }
    }

    suspend fun setAccent(value: String) {
        context.dataStore.edit { it[ACCENT] = value }
    }

    suspend fun setCharTheme(value: String) {
        context.dataStore.edit { it[CHAR_THEME] = value }
    }

    suspend fun setFontSize(value: Int) {
        context.dataStore.edit { it[FONT_SIZE] = value }
    }

    suspend fun setSupportEnabled(value: Boolean) {
        context.dataStore.edit { it[SUPPORT_ENABLED] = value }
    }

    // Task 8 additive setters.
    suspend fun setLang(value: String) {
        context.dataStore.edit { it[LANG] = value }
    }

    suspend fun setFontFamily(value: String) {
        context.dataStore.edit { it[FONT_FAMILY] = value }
    }

    suspend fun setReaderLineHeight(value: String) {
        context.dataStore.edit { it[READER_LINE_HEIGHT] = value }
    }

    suspend fun setReaderMargin(value: String) {
        context.dataStore.edit { it[READER_MARGIN] = value }
    }

    suspend fun setReaderSpacing(value: String) {
        context.dataStore.edit { it[READER_SPACING] = value }
    }

    suspend fun setProfileName(value: String) {
        context.dataStore.edit { it[PROFILE_NAME] = value }
    }

    suspend fun setAvatarPath(value: String) {
        context.dataStore.edit { it[AVATAR] = value }
    }

    suspend fun getFinishedBooksRestored(): Int =
        context.dataStore.data.map { it[FINISHED_BOOKS_RESTORED] ?: 0 }.first()

    /** Monotonic: the floor only ever moves up. */
    suspend fun raiseFinishedBooksRestored(value: Int) {
        context.dataStore.edit {
            val cur = it[FINISHED_BOOKS_RESTORED] ?: 0
            if (value > cur) it[FINISHED_BOOKS_RESTORED] = value
        }
    }

    /**
     * Monotonic set (anti-cheat recompute / restore only): the floor
     * only ever moves up — deleting a book never relocks themes
     * (RankService KDoc). A stale-high floor is kept, not corrected
     * down: the floor is always derived from real finished books on
     * this device (backup manifest numbers are never trusted), so it
     * cannot be forged upward through a restore. Same behaviour as
     * [raiseFinishedBooksRestored].
     */
    suspend fun setFinishedBooksRestored(value: Int) {
        raiseFinishedBooksRestored(value)
    }

    /**
     * Books whose delete-with-Undo window was open when the
     * process died. The Undo chance is gone with the process,
     * so the delete itself must still happen on next launch —
     * otherwise the book silently comes back (user report
     * 2026-12-15: delete, close the app, book still there).
     */
    suspend fun getPendingDeleteIds(): Set<String> =
        context.dataStore.data.map {
            it[PENDING_DELETE_IDS]?.split(",")?.filter { id -> id.isNotBlank() }
                ?.toSet() ?: emptySet()
        }.first()

    suspend fun setPendingDeleteIds(ids: Set<String>) {
        context.dataStore.edit {
            if (ids.isEmpty()) it.remove(PENDING_DELETE_IDS)
            else it[PENDING_DELETE_IDS] = ids.joinToString(",")
        }
    }

    suspend fun setThemeParticles(value: Boolean) {
        context.dataStore.edit { it[THEME_PARTICLES] = value }
    }

    suspend fun setPerfProfile(value: String) {
        context.dataStore.edit { it[PERF_PROFILE] = value }
    }

    suspend fun setLibraryUiMode(value: String) {
        context.dataStore.edit { it[LIBRARY_UI_MODE] = value }
    }

    suspend fun setReaderUiMode(value: String) {
        context.dataStore.edit { it[READER_UI_MODE] = value }
    }

    suspend fun setThemeParticlesLowEnd(value: Boolean) {
        context.dataStore.edit { it[THEME_PARTICLES_LOW_END] = value }
    }

    suspend fun setCollectionPresetsSeeded() {
        context.dataStore.edit { it[COLLECTION_PRESETS] = true }
    }

    suspend fun setGuideShown(value: Boolean) {
        context.dataStore.edit { it[GUIDE_SHOWN] = value }
    }

    suspend fun getReadingMode(): String =
        context.dataStore.data.map { it[READING_MODE] ?: "paged" }.first()

    suspend fun setReadingMode(value: String) {
        context.dataStore.edit { it[READING_MODE] = value }
    }

    suspend fun getFootnoteDisplay(): String {
        val prefs = context.dataStore.data.first()
        val stored = prefs[FOOTNOTE_DISPLAY] ?: "popup"
        if (stored == "navigate" && prefs[FOOTNOTE_DISPLAY_MIGRATED] != true) {
            context.dataStore.edit {
                it[FOOTNOTE_DISPLAY] = "popup"
                it[FOOTNOTE_DISPLAY_MIGRATED] = true
            }
            return "popup"
        }
        return stored
    }

    suspend fun setFootnoteDisplay(value: String) {
        context.dataStore.edit {
            it[FOOTNOTE_DISPLAY] = value
            it[FOOTNOTE_DISPLAY_MIGRATED] = true
        }
    }

    /** Smart reading setters (ranges mirror upstream SmartSettings). */
    suspend fun setSmartAutoScrollMode(value: String) {
        val mode = if (value == "step" || value == "smooth") value else "off"
        context.dataStore.edit { it[SMART_AUTOSCROLL_MODE] = mode }
    }

    suspend fun setSmartAutoScrollInterval(seconds: Double) {
        context.dataStore.edit { it[SMART_AUTOSCROLL_INTERVAL] = seconds.coerceIn(0.5, 30.0).toString() }
    }

    suspend fun setSmartAutoScrollStep(percent: Int) {
        context.dataStore.edit { it[SMART_AUTOSCROLL_STEP] = percent.coerceIn(10, 100) }
    }

    suspend fun setSmartAutoScrollSpeed(pxPerSec: Int) {
        context.dataStore.edit { it[SMART_AUTOSCROLL_SPEED] = pxPerSec.coerceIn(10, 240) }
    }

    suspend fun setSmartAutoScrollAutoNext(value: Boolean) {
        context.dataStore.edit { it[SMART_AUTOSCROLL_AUTONEXT] = value }
    }

    suspend fun setSmartAutoScrollPause(value: Boolean) {
        context.dataStore.edit { it[SMART_AUTOSCROLL_PAUSE] = value }
    }

    suspend fun setSmartEyeWarmth(value: Int) {
        context.dataStore.edit { it[SMART_EYE_WARMTH] = value.coerceIn(0, 60) }
    }

    suspend fun setSmartBrightness(value: Int) {
        context.dataStore.edit { it[SMART_BRIGHTNESS] = value.coerceIn(45, 100) }
    }

    suspend fun setSmartWpm(value: Int) {
        context.dataStore.edit { it[SMART_WPM] = value.coerceIn(80, 600) }
    }

    suspend fun setSmartDailyGoalMin(value: Int) {
        context.dataStore.edit { it[SMART_DAILY_GOAL_MIN] = value.coerceIn(5, 300) }
    }

    suspend fun setReaderTopExtraPadding(value: Int) {
        context.dataStore.edit { it[READER_TOP_EXTRA_PADDING] = value.coerceIn(0, 64) }
    }

    suspend fun setComicTopSafeArea(value: Boolean) {
        context.dataStore.edit { it[COMIC_TOP_SAFE_AREA] = value }
    }

    suspend fun setComicBackground(value: String) {
        context.dataStore.edit { it[COMIC_BACKGROUND] = value }
    }

    // Cut margin and page padding are opposites — the first crops
    // the page to its content box, the second shrinks the page to
    // leave a blank margin around it — so turning one on turns the
    // other off. Enforced here (one atomic edit), not in the two
    // UIs that toggle them (top bar + settings sheet), so no
    // caller can leave both on.
    suspend fun setComicCutMargin(value: Boolean) {
        context.dataStore.edit {
            it[COMIC_CUT_MARGIN] = value
            if (value) it[COMIC_PADDING_ENABLED] = false
        }
    }

    suspend fun setComicCropPadH(value: Int) {
        context.dataStore.edit { it[COMIC_CROP_PAD_H] = value }
    }

    suspend fun setComicCropPadV(value: Int) {
        context.dataStore.edit { it[COMIC_CROP_PAD_V] = value }
    }

    suspend fun setComicPaddingEnabled(value: Boolean) {
        context.dataStore.edit {
            it[COMIC_PADDING_ENABLED] = value
            if (value) it[COMIC_CUT_MARGIN] = false
        }
    }

    suspend fun setComicPageMargin(value: Int) {
        context.dataStore.edit { it[COMIC_PAGE_MARGIN] = value }
    }
    suspend fun setComicFitMode(value: String) {
        context.dataStore.edit { it[COMIC_FIT_MODE] = value }
    }
    suspend fun setComicDirectionRtl(value: Boolean) {
        context.dataStore.edit { it[COMIC_DIRECTION_RTL] = value }
    }
    suspend fun setComicSharpen(value: Boolean) {
        context.dataStore.edit { it[COMIC_SHARPEN] = value }
    }
    suspend fun setComicSharpenLevel(value: Int) {
        context.dataStore.edit { it[COMIC_SHARPEN_LEVEL] = value }
    }

    suspend fun setComicDualPage(value: Boolean) {
        context.dataStore.edit { it[COMIC_DUAL_PAGE] = value }
    }

    suspend fun setComicDualSoloCover(value: Boolean) {
        context.dataStore.edit { it[COMIC_DUAL_SOLO_COVER] = value }
    }

    suspend fun setComicFilterGray(value: Boolean) {
        context.dataStore.edit { it[COMIC_FILTER_GRAY] = value }
    }

    suspend fun setComicFilterContrast(value: Boolean) {
        context.dataStore.edit { it[COMIC_FILTER_CONTRAST] = value }
    }

    suspend fun setComicFilterInvert(value: Boolean) {
        context.dataStore.edit { it[COMIC_FILTER_INVERT] = value }
    }

    suspend fun setComicUpscaleMode(value: String) {
        context.dataStore.edit { it[COMIC_UPSCALE_MODE] = value }
    }

    suspend fun setComicVolumeKeys(value: Boolean) {
        context.dataStore.edit { it[COMIC_VOLUME_KEYS] = value }
    }
    suspend fun setComicTapHintSeen(value: Boolean) {
        context.dataStore.edit { it[COMIC_TAP_HINT_SEEN] = value }
    }
    suspend fun setComicKeepScreenOn(value: Boolean) {
        context.dataStore.edit { it[COMIC_KEEP_SCREEN_ON] = value }
    }
    suspend fun setComicShowPageNumbers(value: Boolean) {
        context.dataStore.edit { it[COMIC_SHOW_PAGE_NUMBERS] = value }
    }
    suspend fun setComicImmersiveMode(value: Boolean) {
        context.dataStore.edit { it[COMIC_IMMERSIVE] = value }
    }
    suspend fun setComicShowStatusOverlay(value: Boolean) {
        context.dataStore.edit { it[COMIC_STATUS_OVERLAY] = value }
    }
    suspend fun setComicOrientationLock(value: String) {
        context.dataStore.edit { it[COMIC_ORIENTATION_LOCK] = value }
    }

    suspend fun setComicReadingMode(value: String) {
        context.dataStore.edit { it[COMIC_READING_MODE] = value }
    }
    suspend fun setComicPageGap(value: Int) {
        context.dataStore.edit { it[COMIC_PAGE_GAP] = value.coerceIn(0, 64) }
    }
    suspend fun setComicMaxContentWidth(value: Int) {
        context.dataStore.edit {
            it[COMIC_MAX_CONTENT_WIDTH] =
                if (value <= 0) 0 else value.coerceIn(480, 1200)
        }
    }
    suspend fun setComicDefaultZoomPct(value: Int) {
        context.dataStore.edit {
            it[COMIC_DEFAULT_ZOOM_PCT] = value.coerceIn(25, 300)
        }
    }
    suspend fun setComicAutoScrollSpeed(value: Int) {
        context.dataStore.edit {
            it[COMIC_AUTO_SCROLL_SPEED] = value.coerceIn(20, 600)
        }
    }
    suspend fun setComicPerSeriesProfiles(value: Boolean) {
        context.dataStore.edit { it[COMIC_PER_SERIES_PROFILES] = value }
    }
    suspend fun setComicTapZoneLayout(value: String) {
        context.dataStore.edit { it[COMIC_TAP_ZONE_LAYOUT] = value }
    }
    suspend fun setComicInvertTapZones(value: Boolean) {
        context.dataStore.edit { it[COMIC_INVERT_TAP_ZONES] = value }
    }
    suspend fun setComicLongTapAction(value: String) {
        context.dataStore.edit { it[COMIC_LONG_TAP_ACTION] = value }
    }
    suspend fun setComicPageTransitions(value: Boolean) {
        context.dataStore.edit { it[COMIC_PAGE_TRANSITIONS] = value }
    }
    suspend fun setComicDoubleTapZoom(value: Boolean) {
        context.dataStore.edit { it[COMIC_DOUBLE_TAP_ZOOM] = value }
    }
    suspend fun setComicDoubleTapZoomSpeed(value: Int) {
        context.dataStore.edit {
            it[COMIC_DOUBLE_TAP_ZOOM_SPEED] = value.coerceIn(50, 400)
        }
    }
    suspend fun setComicZoomStartPosition(value: String) {
        context.dataStore.edit { it[COMIC_ZOOM_START_POSITION] = value }
    }
    suspend fun setComicNavigatePan(value: Boolean) {
        context.dataStore.edit { it[COMIC_NAVIGATE_PAN] = value }
    }
    suspend fun setComicSplitWidePages(value: Boolean) {
        context.dataStore.edit { it[COMIC_SPLIT_WIDE_PAGES] = value }
    }
    suspend fun setComicDualInvertOrder(value: Boolean) {
        context.dataStore.edit { it[COMIC_DUAL_INVERT_ORDER] = value }
    }
    suspend fun setComicBrightness(value: Int) {
        context.dataStore.edit { it[COMIC_BRIGHTNESS] = value.coerceIn(-50, 50) }
    }
    suspend fun setComicShowModeToast(value: Boolean) {
        context.dataStore.edit { it[COMIC_SHOW_MODE_TOAST] = value }
    }

    /** One-shot toggle read for viewer open (flow initial races). */
    suspend fun comicPerSeriesProfilesEnabled(): Boolean =
        context.dataStore.data.map { it[COMIC_PER_SERIES_PROFILES] ?: true }.first()

    suspend fun comicSeriesProfile(seriesKey: String): ComicSeriesProfile? =
        decodeComicSeriesProfiles(
            context.dataStore.data.map { it[COMIC_SERIES_PROFILES] ?: "" }.first()
        )[seriesKey]

    suspend fun saveComicSeriesProfile(
        seriesKey: String,
        profile: ComicSeriesProfile
    ) {
        context.dataStore.edit { prefs ->
            val all = decodeComicSeriesProfiles(
                prefs[COMIC_SERIES_PROFILES] ?: ""
            ).toMutableMap()
            all[seriesKey] = profile
            prefs[COMIC_SERIES_PROFILES] = encodeComicSeriesProfiles(all)
        }
    }

    suspend fun deleteComicSeriesProfile(seriesKey: String) {
        context.dataStore.edit { prefs ->
            val all = decodeComicSeriesProfiles(
                prefs[COMIC_SERIES_PROFILES] ?: ""
            ).toMutableMap()
            if (all.remove(seriesKey) != null) {
                prefs[COMIC_SERIES_PROFILES] = encodeComicSeriesProfiles(all)
            }
        }
    }

    /** Apply a series profile to the live comic prefs, one edit. */
    suspend fun applyComicSeriesProfile(profile: ComicSeriesProfile) {
        context.dataStore.edit {
            it[COMIC_READING_MODE] = profile.mode
            it[COMIC_DIRECTION_RTL] = profile.directionRtl
            it[COMIC_FIT_MODE] = profile.fitMode
            it[COMIC_PAGE_GAP] = profile.pageGap.coerceIn(0, 64)
            it[COMIC_MAX_CONTENT_WIDTH] =
                if (profile.maxContentWidth <= 0) 0
                else profile.maxContentWidth.coerceIn(480, 1200)
            it[COMIC_DEFAULT_ZOOM_PCT] = profile.defaultZoom.coerceIn(25, 300)
            it[COMIC_FILTER_GRAY] = profile.filterGray
            it[COMIC_FILTER_CONTRAST] = profile.filterContrast
            it[COMIC_FILTER_INVERT] = profile.filterInvert
            it[COMIC_DUAL_PAGE] = profile.dualPage
        }
    }

    suspend fun setFastImport(value: Boolean) {
        context.dataStore.edit { it[FAST_IMPORT] = value }
    }

    suspend fun setDiagLogEnabled(value: Boolean) {
        context.dataStore.edit { it[DIAG_LOG_ENABLED] = value }
    }

    suspend fun setFileNameTitle(value: Boolean) {
        context.dataStore.edit { it[LIBRARY_FILE_NAME_TITLE] = value }
    }

    suspend fun setInPlaceImport(value: Boolean) {
        context.dataStore.edit { it[IN_PLACE_IMPORT] = value }
    }

    /** Sync read of the in-place import toggle (suspend: never blocks the main thread). */
    suspend fun inPlaceImportNow(): Boolean =
        context.dataStore.data.map { it[IN_PLACE_IMPORT] ?: false }.first()

    /** Sync read of the fast-import toggle (suspend: never blocks the main thread). */
    suspend fun fastImportNow(): Boolean =
        context.dataStore.data.map { it[FAST_IMPORT] ?: true }.first()

    /** Sync read of the diagnostics toggle (suspend: never blocks the main thread). */
    suspend fun diagLogEnabledNow(): Boolean =
        context.dataStore.data.map { it[DIAG_LOG_ENABLED] ?: false }.first()

    /** Manually-created collection names (survive even when empty). */
    val manualCollections: Flow<Set<String>> =
        context.dataStore.data.map { it[MANUAL_COLLECTIONS] ?: emptySet() }

    suspend fun getManualCollections(): Set<String> = manualCollections.first()

    suspend fun addManualCollection(name: String) {
        context.dataStore.edit { it[MANUAL_COLLECTIONS] = (it[MANUAL_COLLECTIONS] ?: emptySet()) + name }
    }

    suspend fun removeManualCollection(name: String) {
        context.dataStore.edit { it[MANUAL_COLLECTIONS] = (it[MANUAL_COLLECTIONS] ?: emptySet()) - name }
    }

    suspend fun renameManualCollection(old: String, new: String) {
        context.dataStore.edit {
            it[MANUAL_COLLECTIONS] = (it[MANUAL_COLLECTIONS] ?: emptySet()) - old + new
        }
    }

    /** Per-book reader page theme id (WPF parity); blank = default dark. */
    suspend fun getReaderTheme(bookId: String): String =
        context.dataStore.data.map { it[stringPreferencesKey("readerTheme_$bookId")] ?: "" }.first()

    suspend fun setReaderTheme(bookId: String, themeId: String) {
        context.dataStore.edit { it[stringPreferencesKey("readerTheme_$bookId")] = themeId }
    }

    /**
     * Phase 2 (DB-03): actually REMOVE the per-book reader theme
     * key (the old remove path only blanked it, leaving one
     * orphaned key per deleted book). Idempotent.
     */
    suspend fun removeReaderTheme(bookId: String) {
        context.dataStore.edit { it.remove(stringPreferencesKey("readerTheme_$bookId")) }
    }

    /**
     * Phase 2 (ADR-4 / DB-01): the confidential hash list — the
     * SHA-256 content hashes of private books that were DELETED.
     * Local only, by design: it is never read by backup export
     * (it is only read to EXCLUDE ledger entries and records),
     * it stores no title, file name or path, and it survives
     * ordinary book deletion — deleting it would re-expose the
     * deleted private book's ledger in later backups. Only
     * lowercase 64-hex hashes are ever stored; anything else is
     * ignored, so a corrupt value can never poison the filter.
     */
    suspend fun privateContentHashesNow(): Set<String> =
        context.dataStore.data.map {
            (it[PRIVATE_CONTENT_HASHES] ?: emptySet())
                .filter { h -> SHA256_HEX.matches(h) }.toSet()
        }.first()

    suspend fun addPrivateContentHash(hash: String) {
        val clean = hash.lowercase()
        if (!SHA256_HEX.matches(clean)) return
        context.dataStore.edit { prefs ->
            val current = (prefs[PRIVATE_CONTENT_HASHES] ?: emptySet())
                .filter { SHA256_HEX.matches(it) }.toMutableSet()
            if (current.add(clean)) prefs[PRIVATE_CONTENT_HASHES] = current
        }
    }

    suspend fun removePrivateContentHash(hash: String) {
        val clean = hash.lowercase()
        context.dataStore.edit { prefs ->
            val current = (prefs[PRIVATE_CONTENT_HASHES] ?: emptySet())
                .filter { SHA256_HEX.matches(it) }.toMutableSet()
            if (current.remove(clean)) prefs[PRIVATE_CONTENT_HASHES] = current
        }
    }

    // Task 7 additive generic string access (used by RankService wiring).
    suspend fun getString(key: Preferences.Key<String>, default: String): String =
        context.dataStore.data.map { it[key] ?: default }.first()

    suspend fun setString(key: Preferences.Key<String>, value: String) {
        context.dataStore.edit { it[key] = value }
    }

    /**
     * Writes several string keys in ONE DataStore transaction, so a pair
     * that must move together (XP ledger + total) can never persist
     * half-written when the process dies between two separate edits.
     */
    suspend fun setStrings(entries: Map<Preferences.Key<String>, String>) {
        context.dataStore.edit { prefs ->
            for ((key, value) in entries) prefs[key] = value
        }
    }

    // Task 8 additive generic int access (used by the SupportTracker wiring).
    suspend fun getInt(key: Preferences.Key<Int>, default: Int): Int =
        context.dataStore.data.map { it[key] ?: default }.first()

    suspend fun setInt(key: Preferences.Key<Int>, value: Int) {
        context.dataStore.edit { it[key] = value }
    }

    suspend fun getLong(key: Preferences.Key<Long>, default: Long): Long =
        context.dataStore.data.map { it[key] ?: default }.first()

    suspend fun setLong(key: Preferences.Key<Long>, value: Long) {
        context.dataStore.edit { it[key] = value }
    }

    /** Sync read of the support toggle (suspend: never blocks the main thread). */
    suspend fun supportEnabledNow(): Boolean =
        context.dataStore.data.map { it[SUPPORT_ENABLED] ?: true }.first()
}

/**
 * Koma per-series comic profile: the viewer settings remembered
 * per series. [mode] is a ReadingMode key ("paged"/"continuous"),
 * [fitMode] a comic fit key, the rest mirror their prefs.
 */
data class ComicSeriesProfile(
    val mode: String,
    val directionRtl: Boolean,
    val fitMode: String,
    val pageGap: Int,
    val maxContentWidth: Int,
    val defaultZoom: Int,
    val filterGray: Boolean,
    val filterContrast: Boolean,
    val filterInvert: Boolean,
    val dualPage: Boolean
)

/**
 * Series identity for per-series profiles: the collection name
 * when the book sits in one, else the title with trailing
 * chapter/volume numbering stripped, so "Solo Leveling Ch. 12"
 * and "Solo Leveling فصل ۱۳" land on the same profile.
 * Normalized: fa/ar digits to ASCII, lowercase, separators and
 * repeated spaces collapsed. A title that is only a number is
 * kept as-is (stripping would leave nothing to key on).
 */
fun comicSeriesKey(collectionName: String?, title: String): String {
    fun normalize(raw: String): String {
        val ascii = buildString {
            for (c in raw) append(
                when (c) {
                    in '۰'..'۹' -> '0' + (c - '۰')
                    in '٠'..'٩' -> '0' + (c - '٠')
                    else -> c
                }
            )
        }
        return ascii.lowercase()
            .replace(Regex("[_\\-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.', ' ', '#', ':', '(', ')', '[', ']')
    }
    collectionName?.takeIf { it.isNotBlank() }?.let { return normalize(it) }
    var key = normalize(title)
    // Strip trailing numbering repeatedly: "vol 2 ch 12",
    // "chapter 12.5", "#12", "- 12", bare "12".
    val numbered = Regex(
        // No \b: it is ASCII-only and never matches before فصل.
        """[\s#.:()\[\]-]*(chapter|chap|ch|volume|vol|episode|ep|part|بخش|فصل|جلد|قسمت)\s*\.?\s*\d+(\.\d+)?$"""
    )
    val bare = Regex("""[\s#.:()\[\]-]+\d+(\.\d+)?$""")
    // Numbered first, repeatedly: applying `bare` in the same
    // pass would strip ". 2" off "vol. 2" and leave a dangling
    // "vol" that no later pass can remove.
    while (true) {
        val next = key.replace(numbered, "").trim()
            .trim('.', ' ', '#', ':', '(', ')', '[', ']')
        if (next.isEmpty() || next == key) break
        key = next
    }
    while (true) {
        val next = key.replace(bare, "").trim()
            .trim('.', ' ', '#', ':', '(', ')', '[', ']')
        if (next.isEmpty() || next == key) break
        key = next
    }
    return key.ifEmpty { normalize(title) }
}

/** JSON map codec for [ComicSeriesProfile]s (one prefs string). */
internal fun encodeComicSeriesProfiles(
    profiles: Map<String, ComicSeriesProfile>
): String {
    val root = org.json.JSONObject()
    for ((key, p) in profiles) {
        root.put(
            key,
            org.json.JSONObject()
                .put("mode", p.mode)
                .put("rtl", p.directionRtl)
                .put("fit", p.fitMode)
                .put("gap", p.pageGap)
                .put("maxW", p.maxContentWidth)
                .put("zoom", p.defaultZoom)
                .put("gray", p.filterGray)
                .put("contrast", p.filterContrast)
                .put("invert", p.filterInvert)
                .put("dual", p.dualPage)
        )
    }
    return root.toString()
}

internal fun decodeComicSeriesProfiles(
    json: String
): Map<String, ComicSeriesProfile> {
    if (json.isBlank()) return emptyMap()
    return runCatching {
        val root = org.json.JSONObject(json)
        val out = mutableMapOf<String, ComicSeriesProfile>()
        for (key in root.keys()) {
            val o = root.optJSONObject(key) ?: continue
            out[key] = ComicSeriesProfile(
                mode = o.optString("mode", "paged"),
                directionRtl = o.optBoolean("rtl", true),
                fitMode = o.optString("fit", "width"),
                pageGap = o.optInt("gap", 0).coerceIn(0, 64),
                maxContentWidth = o.optInt("maxW", 0),
                defaultZoom = o.optInt("zoom", 100).coerceIn(25, 300),
                filterGray = o.optBoolean("gray", false),
                filterContrast = o.optBoolean("contrast", false),
                filterInvert = o.optBoolean("invert", false),
                dualPage = o.optBoolean("dual", false)
            )
        }
        out
    }.getOrDefault(emptyMap())
}
