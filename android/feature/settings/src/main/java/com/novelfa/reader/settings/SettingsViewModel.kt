package com.novelfa.reader.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.novelfa.reader.data.BookRepository
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.domain.CharacterTheme
import com.novelfa.reader.domain.CharacterThemes
import com.novelfa.reader.domain.RankPrefs
import com.novelfa.reader.domain.RankService
import com.novelfa.reader.theme.ThemeUnlockInfo
import com.novelfa.reader.domain.XpLevel
import com.novelfa.reader.domain.XpRank
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Full XP progress for the settings Progress card (replaces the old
 * finished-books-only rank: the home header already showed the XP level,
 * so settings showed a different rank than home for the same user). */
data class XpProgressSummary(
    val totalXp: Int,
    val level: XpLevel,
    val finishedBooks: Int,
    val legacyRankName: String,
    val legacyIndex: Int,
    /** Nearest still-locked theme by its XP gate, or null when all are open. */
    val nextLockedTheme: CharacterTheme?
)

/**
 * Settings backing model (a real lifecycle ViewModel, so the instance
 * survives configuration changes and stays alive while Settings is on
 * the back stack, instead of being rebuilt by remember on every
 * recomposition cycle). Owns theme/accent/character/font/locale/
 * support/PIN/rank state over [PrefsStore], [PinManager], [BookRepository] and
 * [SupportTracker].
 */
class SettingsViewModel(
    val prefs: PrefsStore,
    val pinManager: PinManager,
    val repo: BookRepository,
    val rankPrefs: RankPrefs,
    val support: SupportTracker
) : ViewModel() {
    val theme: Flow<String> = prefs.theme
    val accent: Flow<String> = prefs.accent
    val charTheme: Flow<String> = prefs.charTheme
    val fontSize: Flow<Int> = prefs.fontSize
    val fontFamily: Flow<String> = prefs.fontFamily
    val readerLineHeight: Flow<String> = prefs.readerLineHeight
    val readerMargin: Flow<String> = prefs.readerMargin
    val readerSpacing: Flow<String> = prefs.readerSpacing
    val lang: Flow<String> = prefs.lang
    val supportEnabled: Flow<Boolean> = prefs.supportEnabled
    val themeParticles: Flow<Boolean> = prefs.themeParticles
    val perfProfile: Flow<String> = prefs.perfProfile
    val libraryUiMode: Flow<String> = prefs.libraryUiMode
    val readerUiMode: Flow<String> = prefs.readerUiMode
    val themeParticlesLowEnd: Flow<Boolean> = prefs.themeParticlesLowEnd
    val fastImport: Flow<Boolean> = prefs.fastImport
    val diagLogEnabled: Flow<Boolean> = prefs.diagLogEnabled
    val inPlaceImport: Flow<Boolean> = prefs.inPlaceImport
    val fileNameTitle: Flow<Boolean> = prefs.fileNameTitle
    /** Smart reading prefs (upstream SmartSettings). */
    val smartAutoScrollMode: Flow<String> = prefs.smartAutoScrollMode
    val smartAutoScrollInterval: Flow<Double> = prefs.smartAutoScrollInterval
    val smartAutoScrollStep: Flow<Int> = prefs.smartAutoScrollStep
    val smartAutoScrollSpeed: Flow<Int> = prefs.smartAutoScrollSpeed
    val smartAutoScrollAutoNext: Flow<Boolean> = prefs.smartAutoScrollAutoNext
    val smartAutoScrollPause: Flow<Boolean> = prefs.smartAutoScrollPause
    val smartEyeWarmth: Flow<Int> = prefs.smartEyeWarmth
    val smartBrightness: Flow<Int> = prefs.smartBrightness
    val smartWpm: Flow<Int> = prefs.smartWpm
    val smartDailyGoalMin: Flow<Int> = prefs.smartDailyGoalMin

    fun rankService(): RankService = RankService(rankPrefs)

    suspend fun setTheme(value: String) = prefs.setTheme(value)
    suspend fun setAccent(value: String) = prefs.setAccent(value)
    /**
     * Stores the active character theme. Refuses a theme the user has
     * not unlocked (Windows ThemeManager.SetCharacter parity: it
     * returns false for a locked theme and stores nothing) — otherwise
     * the app would paint a locked theme's colors while the picker
     * shows it locked. Null/blank clears the theme (always allowed).
     * Returns true when the value was stored.
     */
    suspend fun setCharTheme(value: String?): Boolean {
        val id = value.orEmpty()
        if (id.isNotBlank()) {
            val theme = CharacterThemes.find(id)
            if (theme != null && !rankService().isUnlocked(theme)) return false
        }
        prefs.setCharTheme(id)
        return true
    }
    suspend fun setFontSize(value: Int) = prefs.setFontSize(value.coerceIn(10, 72))
    /**
     * Stores a custom font-family name. Returns false (and stores nothing)
     * when the name is blank or contains path separators / markup: the value
     * flows into a CSS font-family and matched file names, so it needs the
     * same sanitization as the font-import dialog.
     */
    suspend fun setFontFamily(value: String): Boolean {
        val clean = value.trim()
        if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') ||
            clean.contains("..") || clean.contains('<') || clean.contains('>')
        ) {
            return false
        }
        prefs.setFontFamily(clean)
        return true
    }

    /** Default (no font selected): clears the family back to blank. */
    suspend fun clearFontFamily() {
        prefs.setFontFamily("")
    }
    suspend fun setReaderLineHeight(value: String) = prefs.setReaderLineHeight(value)
    suspend fun setReaderMargin(value: String) = prefs.setReaderMargin(value)
    suspend fun setReaderSpacing(value: String) = prefs.setReaderSpacing(value)
    suspend fun setSmartAutoScrollMode(value: String) = prefs.setSmartAutoScrollMode(value)
    suspend fun setSmartAutoScrollInterval(seconds: Double) = prefs.setSmartAutoScrollInterval(seconds)
    suspend fun setSmartAutoScrollStep(percent: Int) = prefs.setSmartAutoScrollStep(percent)
    suspend fun setSmartAutoScrollSpeed(pxPerSec: Int) = prefs.setSmartAutoScrollSpeed(pxPerSec)
    suspend fun setSmartAutoScrollAutoNext(value: Boolean) = prefs.setSmartAutoScrollAutoNext(value)
    suspend fun setSmartAutoScrollPause(value: Boolean) = prefs.setSmartAutoScrollPause(value)
    suspend fun setSmartEyeWarmth(value: Int) = prefs.setSmartEyeWarmth(value)
    suspend fun setSmartBrightness(value: Int) = prefs.setSmartBrightness(value)
    suspend fun setSmartWpm(value: Int) = prefs.setSmartWpm(value)
    suspend fun setSmartDailyGoalMin(value: Int) = prefs.setSmartDailyGoalMin(value)
    suspend fun setSupportEnabled(value: Boolean) {
        prefs.setSupportEnabled(value)
        support.setEnabled(value)
    }

    suspend fun setThemeParticles(value: Boolean) = prefs.setThemeParticles(value)
    suspend fun setPerfProfile(value: String) = prefs.setPerfProfile(value)
    suspend fun setLibraryUiMode(value: String) = prefs.setLibraryUiMode(value)
    suspend fun setReaderUiMode(value: String) = prefs.setReaderUiMode(value)
    suspend fun setThemeParticlesLowEnd(value: Boolean) = prefs.setThemeParticlesLowEnd(value)

    suspend fun setFastImport(value: Boolean) = prefs.setFastImport(value)

    suspend fun setDiagLogEnabled(value: Boolean) = prefs.setDiagLogEnabled(value)

    suspend fun setFileNameTitle(value: Boolean) = prefs.setFileNameTitle(value)

    suspend fun setInPlaceImport(value: Boolean) = prefs.setInPlaceImport(value)

    /**
     * Minimal port of Loc.SetLanguage: persist "Lang" ("fa"/"en") and apply
     * the locale to [context] resources. Callers recreate the Activity so the
     * new locale takes effect. (AppCompatDelegate.setApplicationLocales is
     * intentionally NOT used — appcompat is not a dependency; this is the
     * dep-free equivalent.)
     */
    suspend fun setLocale(context: Context, tag: String) {
        val clean = if (tag.startsWith("en")) "en" else "fa"
        prefs.setLang(clean)
        applyLocale(context, clean)
    }

    /**
     * XP level + finished-book count + legacy rank, after the one-time XP
     * migration (idempotent: later calls just read the migrated totals).
     * The effective finished count includes the backup-restored floor, so
     * the display matches the restored record even on an empty library
     * (plan §7).
     */
    suspend fun xpProgress(): XpProgressSummary {
        val floor = prefs.getFinishedBooksRestored()
        val level = RankHook.xpLevelNow(repo, rankPrefs, floor, prefs)
        val finished = maxOf(
            repo.finishedCount(),
            floor
        )
        val service = rankService()
        val legacyIndex = service.rankIndexFor(finished)
        val isEnglish = prefs.lang.first().startsWith("en")
        // Star gate: the "next" theme is the locked, non-secret
        // theme with the lowest step threshold. Secret-only themes
        // stay hidden, so they are never the advertised next step.
        val nextLocked = CharacterThemes.All
            .filter { theme -> !theme.secretOnly && !service.isUnlocked(theme) }
            .minByOrNull { XpRank.xpForStep(it.stepTitle, it.stepStar) }
        return XpProgressSummary(
            totalXp = level.xp,
            level = level,
            finishedBooks = finished,
            legacyRankName = RankService.Ranks[legacyIndex].displayName(isEnglish),
            legacyIndex = legacyIndex,
            nextLockedTheme = nextLocked
        )
    }

    /**
     * Unlock condition for one character theme under the star gate:
     * its unique (title, star) step and the XP that step needs.
     */
    suspend fun themeUnlockInfo(theme: CharacterTheme, isEnglish: Boolean): ThemeUnlockInfo {
        val progress = xpProgress()
        val title = XpRank.Titles.getOrNull(theme.stepTitle)
        return ThemeUnlockInfo(
            xpNow = progress.totalXp,
            xpNeed = XpRank.xpForStep(theme.stepTitle, theme.stepStar),
            xpTitleName = title?.displayName(isEnglish) ?: "",
            xpStars = theme.stepStar
        )
    }

    companion object {
        fun applyLocale(context: Context, tag: String) {
            val locale = Locale.forLanguageTag(
                if (tag.startsWith("en")) "en" else "fa"
            )
            Locale.setDefault(locale)
            // Activity AND application resources: snackbar /
            // widget / service strings read the application
            // context, and applying only to the Activity left
            // those in the system language (fa/en mixing).
            for (ctx in listOf(context, context.applicationContext)) {
                val res = ctx.resources
                val config = res.configuration
                config.setLocale(locale)
                config.setLayoutDirection(locale)
                @Suppress("DEPRECATION")
                res.updateConfiguration(config, res.displayMetrics)
            }
        }
    }
}

/**
 * Factory for entry-scoped [SettingsViewModel] instances (see NavGraph):
 * the ViewModel survives configuration changes and stays alive while
 * Settings is on the back stack, instead of being rebuilt by remember.
 */
class SettingsViewModelFactory(
    private val prefs: PrefsStore,
    private val pinManager: PinManager,
    private val repo: BookRepository,
    private val rankPrefs: RankPrefs,
    private val support: SupportTracker
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return SettingsViewModel(prefs, pinManager, repo, rankPrefs, support) as T
    }
}
