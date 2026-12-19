package com.novelfa.reader.theme

import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.novelfa.reader.MainActivity
import com.novelfa.reader.domain.CharacterThemes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Celebration rework: theme hero names every unlocked theme,
 * the hidden-achievement row flips from «؟؟؟» to its real name,
 * reduced motion lands on the final state instantly, and the
 * rank emblem renders at every reveal stage.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp", application = com.novelfa.reader.NovelfaApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CelebrationTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun themeHero_showsHeroAndOtherThemeNames() {
        val hero = CharacterThemes.All[0]
        val other = CharacterThemes.All[1]
        compose.activity.setContent {
            MaterialTheme {
                ThemeUnlockHero(
                    theme = hero,
                    others = listOf(other),
                    isEnglishUi = false,
                    light = false
                )
            }
        }
        compose.mainClock.advanceTimeBy(3000)
        compose.onNodeWithText(hero.displayName(false)).assertIsDisplayed()
        compose.onNodeWithText(other.displayName(false)).assertIsDisplayed()
    }

    @Test
    fun mysteryReveal_flipsFromMaskedToRealName() {
        // Explicit: test order must not leak the reduced-motion
        // test's animator scale into this one.
        Settings.Global.putFloat(
            compose.activity.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        compose.mainClock.autoAdvance = false
        compose.activity.setContent {
            MaterialTheme {
                MysteryAchievementReveal(
                    name = "راز بزرگ",
                    desc = "توضیح راز",
                    xpText = "+۵۰ XP",
                    nameColor = Color.White,
                    descColor = Color.LightGray
                )
            }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("؟؟؟", substring = true).assertIsDisplayed()
        // 900ms hold + 600ms flip.
        compose.mainClock.advanceTimeBy(2000)
        compose.onNodeWithText("راز بزرگ", substring = true).assertIsDisplayed()
    }

    @Test
    fun mysteryReveal_reducedMotionShowsNameImmediately() {
        Settings.Global.putFloat(
            compose.activity.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
        try {
            // No clock advance: the name must be there on frame one.
            compose.mainClock.autoAdvance = false
            compose.activity.setContent {
                MaterialTheme {
                    MysteryAchievementReveal(
                        name = "راز بزرگ",
                        desc = "توضیح راز",
                        xpText = "+۵۰ XP",
                        nameColor = Color.White,
                        descColor = Color.LightGray
                    )
                }
            }
            compose.mainClock.advanceTimeBy(100)
            compose.onNodeWithText("راز بزرگ", substring = true).assertIsDisplayed()
        } finally {
            Settings.Global.putFloat(
                compose.activity.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }
    }

    @Test
    fun rankIcon_rendersAtEveryRevealStage() {
        compose.activity.setContent {
            MaterialTheme {
                Column {
                    RankIcon(
                        rankIndex = 13, size = 96.dp, earned = true,
                        evolutionStars = 5, prestigeTier = 4, reveal = 0f,
                        modifier = Modifier.testTag("reveal0")
                    )
                    RankIcon(
                        rankIndex = 13, size = 96.dp, earned = true,
                        evolutionStars = 5, prestigeTier = 4, reveal = 0.5f,
                        modifier = Modifier.testTag("revealHalf")
                    )
                    AnimatedRankIcon(
                        rankIndex = 8, size = 96.dp,
                        evolutionStars = 3, prestigeTier = 2,
                        modifier = Modifier.testTag("animated")
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(3000)
        compose.onNodeWithTag("reveal0").assertIsDisplayed()
        compose.onNodeWithTag("revealHalf").assertIsDisplayed()
        compose.onNodeWithTag("animated").assertIsDisplayed()
    }
}
