package com.novelfa.reader.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.novelfa.reader.MainActivity
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertTrue
import kotlin.math.abs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Regression (user screenshot 2026-12-13): the rank icon beside the
 * title in Settings sat visibly below the rank name. Centre
 * alignment on the tall Vazirmatn text node is not glyph-centre
 * alignment; the row now baseline-aligns via
 * [rankIconBaselineModifier]. This renders that exact row and
 * asserts the icon centre lands on the glyph centre
 * (baseline - 0.38em, measured on device).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h200dp", application = com.novelfa.reader.NovelfaApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RankIconAlignmentTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun rankIcon_centreAlignsWithTitleGlyphs() {
        var baselinePx = 0f
        compose.activity.setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(primary = Color.Magenta),
                typography = rememberAppTypography()
            ) {
                Row(
                    modifier = Modifier.background(Color.White).padding(16.dp)
                ) {
                    RankIcon(
                        rankIndex = 2, size = 28.dp, earned = true,
                        modifier = rankIconBaselineModifier(22.sp).testTag("icon")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "کتاب‌باز",
                        style = MaterialTheme.typography.titleLarge.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both
                            )
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = Color.Magenta,
                        onTextLayout = { baselinePx = it.firstBaseline },
                        modifier = Modifier.alignByBaseline().testTag("title")
                    )
                }
            }
        }
        compose.waitForIdle()
        val iconBounds = compose.onNodeWithTag("icon").getBoundsInRoot()
        val titleBounds = compose.onNodeWithTag("title").getBoundsInRoot()
                val density = compose.activity.resources.displayMetrics.density
        val baselineDp = titleBounds.top.value + baselinePx / density
        val iconCenterDp = (iconBounds.top.value + iconBounds.bottom.value) / 2f
        val glyphCenterDp = baselineDp - 22f * 0.38f
                assertTrue(
            "icon centre $iconCenterDp vs glyph centre $glyphCenterDp",
            abs(iconCenterDp - glyphCenterDp) <= 1.5f
        )
    }
}
