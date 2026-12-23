package com.novelfa.reader.reader

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.novelfa.reader.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Reader top safe area (2026-12-23): content must start below
 * the larger of status bar / display cutout, plus the user's
 * extra padding. Fake insets are injected (Robolectric's real
 * ones are 0), same pattern as PdfSearchOverlayTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = com.novelfa.reader.NovelfaApplication::class)
class TopSafeAreaTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun content_clearsCutoutPlusExtra() {
        composeRule.activity.setContent {
            MaterialTheme {
                Box(
                    Modifier.fillMaxSize().topSafeAreaPadding(
                        extraDp = 10,
                        statusInsets = WindowInsets(top = 24.dp),
                        cutoutInsets = WindowInsets(top = 40.dp)
                    )
                ) {
                    Box(Modifier.size(10.dp).testTag("probe"))
                }
            }
        }
        repeat(10) {
            shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
            Thread.sleep(20)
        }
        val top = composeRule.onNodeWithTag("probe", useUnmergedTree = true)
            .getBoundsInRoot().top
        // max(24, 40) + 10 extra = 50dp.
        assertTrue("content top $top, expected 50dp", abs(top.value - 50f) <= 1f)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun tapZoneDiagram_isPortraitOnPortraitPhone() {
        composeRule.activity.setContent {
            MaterialTheme {
                NativeSettingsTapZoneDiagram("default", true, true, false)
            }
        }
        repeat(10) {
            shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
            Thread.sleep(20)
        }
        val b = composeRule.onNodeWithTag("tapZoneDiagram", useUnmergedTree = true)
            .getBoundsInRoot()
        assertTrue(
            "diagram ${b.right - b.left} x ${b.bottom - b.top}, expected portrait",
            (b.bottom - b.top) > (b.right - b.left)
        )
    }
}
