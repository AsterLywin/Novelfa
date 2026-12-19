package com.novelfa.reader

import android.content.Context
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.novelfa.reader.data.FontStore
import com.novelfa.reader.data.PrefsStore
import com.novelfa.reader.data.PrefsStoreRankPrefs
import com.novelfa.reader.data.RoomBookRepository
import com.novelfa.reader.settings.PinManager
import com.novelfa.reader.settings.PrefsStorePinPrefs
import com.novelfa.reader.settings.PrefsStoreSupportPrefs
import com.novelfa.reader.settings.SettingsRoute
import com.novelfa.reader.settings.SettingsViewModel
import com.novelfa.reader.settings.SupportTracker
import com.novelfa.reader.theme.CharacterSheet
import com.novelfa.reader.theme.RanksDialog
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * UI leg of the modular smoke: library navigation surface, settings
 * route, character-theme picker and rank dialog all compose against
 * the modular tree. One method only — classes with several compose
 * methods hang in ActivityScenario.close() teardown on Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    application = NovelfaApplication::class,
    qualifiers = "w800dp-h1200dp"
)
class ModularSmokeUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun waitForText(
        text: String,
        timeoutMs: Long = 25_000,
        substring: Boolean = false
    ): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            try {
                composeRule.onNodeWithText(text, substring = substring)
                    .assertExists()
                return true
            } catch (_: Throwable) {
                // Not composed yet.
            }
            shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
            Thread.sleep(50)
        }
        return false
    }

    @Test
    fun library_settings_themePicker_rankDialog_compose() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context.applicationContext as NovelfaApplication
        val prefs = PrefsStore(context.applicationContext)

        // 1) Library (NavGraph start destination).
        composeRule.activity.setContent {
            NavGraph(openBookUri = null, onBookUriConsumed = {})
        }
        assertTrue(
            "library search field never composed",
            waitForText(context.getString(R.string.search_books))
        )

        // 2) Settings route (same wiring NavGraph uses).
        val settingsVm = SettingsViewModel(
            prefs = prefs,
            pinManager = PinManager(PrefsStorePinPrefs(prefs)),
            repo = RoomBookRepository(app.db.bookDao(), context.applicationContext),
            rankPrefs = PrefsStoreRankPrefs(prefs),
            support = SupportTracker(PrefsStoreSupportPrefs(prefs))
        )
        composeRule.activity.setContent {
            SettingsRoute(
                viewModel = settingsVm,
                fontStore = FontStore(context),
                onClose = {}
            )
        }
        assertTrue(
            "settings personalization section never composed",
            waitForText(context.getString(R.string.personalization))
        )
        // Scroll to the character-theme section and open the picker
        // through its real row when reachable.
        val specialThemes = context.getString(R.string.special_themes)
        val reachedThemes = waitForText(specialThemes, timeoutMs = 10_000) ||
            run {
                // LazyColumn: scroll until the section composes.
                var found = false
                repeat(12) {
                    if (!found) {
                        try {
                            composeRule.onNodeWithText(
                                context.getString(R.string.app_color)
                            ).performScrollTo()
                        } catch (_: Throwable) {
                        }
                        shadowOf(Looper.getMainLooper())
                            .idleFor(200, TimeUnit.MILLISECONDS)
                        found = waitForText(specialThemes, timeoutMs = 1_500)
                    }
                }
                found
            }
        assertTrue("special themes section never composed", reachedThemes)

        // 3) Theme picker directly (all unlocked): categories render
        // and a category expands.
        var picked: String? = "unset"
        composeRule.activity.setContent {
            CharacterSheet(
                activeId = null,
                isUnlocked = { true },
                onPick = { picked = it },
                onDismiss = {}
            )
        }
        val shadowSlave = context.getString(R.string.theme_category_shadowslave)
        assertTrue(
            "theme picker categories never composed",
            waitForText(shadowSlave)
        )
        composeRule.onNodeWithText(shadowSlave).performScrollTo().performClick()
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
        assertTrue(
            "expanding a theme category showed no theme rows",
            waitForText("Sunless", substring = true, timeoutMs = 10_000) ||
                waitForText("سانلس", substring = true, timeoutMs = 2_000)
        )

        // 4) Rank dialog at a mid-curve XP value.
        composeRule.activity.setContent {
            RanksDialog(totalXp = 9_000, isEnglishUi = true, onDismiss = {})
        }
        assertTrue(
            "rank dialog never composed",
            waitForText(context.getString(R.string.ranks_title))
        )
    }
}
