package com.novelfa.reader.reader

import com.novelfa.reader.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HtmlBuilderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun build(
        body: String = "<p>سلام</p>",
        isEnglish: Boolean = false,
        fontFaceCss: String = "",
        docGen: Int = 1
    ): String = HtmlBuilder.build(
        "file:///tmp/", body, Themes.DARK, "Vazirmatn",
        18, 1.8, 24, 0.0, isEnglish, fontFaceCss, docGen
    )

    @Test
    fun build_containsBgHex() {
        assertTrue(build().contains("#1C1A2A"))
    }

    @Test
    fun build_rtlForPersian() {
        assertTrue(build().contains("dir=\"rtl\"") || build().contains("direction:rtl"))
    }

    @Test
    fun build_ltrWhenEnglish() {
        assertTrue(build(isEnglish = true).contains("direction:ltr"))
    }

    @Test
    fun build_containsFontSizeAndStack() {
        val html = build()
        assertTrue(html.contains("font-size:18px"))
        assertTrue(html.contains("Vazirmatn"))
        assertTrue(html.contains("'NovelfaFallback',sans-serif"))
    }

    @Test
    fun build_containsFontFaceContent() {
        val css = "@font-face{font-family:'Vazirmatn';}"
        assertTrue(build(fontFaceCss = css).contains(css))
        assertTrue(build(fontFaceCss = css).contains("id=\"rdrFontFace\""))
    }

    @Test
    fun build_spacingLineHeight() {
        assertTrue(build().contains("line-height:1.8"))
        assertTrue(build().contains("id=\"readerSpacing\""))
    }

    @Test
    fun build_wideViewport_capsTextColumn() {
        // Windows parity (BuildSpacingCss, MaximizedTextWidth=1000):
        // on a wide viewport the text column is limited and centered
        // so lines don't stretch across the whole screen. The rule
        // must be scoped to vertical mode — in paged mode the
        // JS-packed .rdr-page boxes own the geometry.
        val html = build()
        assertTrue(html.contains("max-width:min(1000px,85%)"))
        assertTrue(html.contains("html:not(.rdr-paged) body"))
    }

    @Test
    fun build_wideViewport_capExcludesPagedMode() {
        // The :not(.rdr-paged) scope above only works if paged pages
        // actually carry the class on <html>.
        val paged = HtmlBuilder.build(
            "file:///tmp/", "<p>سلام</p>", Themes.DARK, "Vazirmatn",
            18, 1.8, 24, 0.0, false, "", 1, paged = true
        )
        assertTrue(paged.contains("class=\"rdr-paged\""))
    }

    @Test
    fun build_noChromeWebview() {
        assertFalse(build().contains("chrome.webview"))
    }

    @Test
    fun build_noShortcutKeys() {
        assertFalse(build().contains("__rdrKeys"))
    }

    @Test
    fun build_scrollReporterUsesAndroidBridge() {
        val html = build()
        assertTrue(html.contains("Android.onScroll"))
        assertTrue(html.contains("setInterval(r,200)"))
        assertTrue(html.contains("__rdrGen=1"))
    }

    @Test
    fun build_scrollReporterScriptIsBalanced() {
        // Regression (2026-11-07): the reporter had a missing `}` — the
        // `try{var chs=...` block was never closed before `catch`, so the
        // whole <script> was a syntax error and never ran. Vertical mode
        // then never appended the next chapter and scrolling felt dead
        // on every single-chapter page. A brace imbalance is exactly
        // that bug; the block must be balanced (and it holds no string
        // literal containing braces, so counting is exact here).
        val html = build()
        val start = html.indexOf("<script>(function(){var lt=-1")
        assertTrue("reporter script present", start >= 0)
        val end = html.indexOf("</script>", start)
        assertTrue("reporter script closed", end > start)
        val script = html.substring(start, end)
        assertEquals(
            "reporter braces balanced",
            0, script.count { it == '{' } - script.count { it == '}' }
        )
        assertEquals(
            "reporter parens balanced",
            0, script.count { it == '(' } - script.count { it == ')' }
        )
        assertTrue(script.contains("Android.onScroll(t,h,c,window.__rdrGen)"))
        assertTrue(script.contains("setInterval(r,200)"))
    }

    @Test
    fun build_scrollReporterUsesTrueContentHeight() {
        // Regression (2026-11-08, Shinomonogatari II): the reporter
        // measured h as max(documentElement.scrollHeight, body
        // .scrollHeight). documentElement.scrollHeight floors at the
        // viewport height, so a document shorter than the viewport
        // never changed h (32px -> 193px of real growth still read
        // as 891px) and the change gate never fired onScroll again —
        // the append chain stalled after the first stitch and the
        // book stuck on its one-line chapter 2 with maxScroll 0.
        // The height must come from the body, which holds every
        // chapter: its scrollHeight is the true content height.
        val html = build()
        val start = html.indexOf("<script>(function(){var lt=-1")
        assertTrue("reporter script present", start >= 0)
        val end = html.indexOf("</script>", start)
        assertTrue("reporter script closed", end > start)
        val script = html.substring(start, end)
        assertTrue(script.contains("h=b.scrollHeight||d.scrollHeight||0"))
        assertFalse(
            "reporter must not use the viewport-floored max() height",
            script.contains("Math.max(d.scrollHeight")
        )
        // Same true-height rule in the resize restore and in the
        // prepend scroll-compensation measurement.
        assertTrue(script.contains("var h=b.scrollHeight||d.scrollHeight||0"))
        assertTrue(
            HtmlBuilder.prependJs(1, "<p>x</p>", "<div>d</div>")
                .contains("b.scrollHeight||d.scrollHeight||0")
        )
    }

    @Test
    fun divider_markup() {
        val div = ChapterDivider.divider("فصل 2", Themes.DARK)
        assertTrue(div.contains("فصل 2"))
        assertTrue(div.contains("#2A2838"))
        assertTrue(div.contains("#A78BFA"))
    }

    @Test
    fun divider_escapesTitle() {
        val div = ChapterDivider.divider("a<b>&\"c\"", Themes.DARK)
        assertTrue(div.contains("&lt;b&gt;"))
        assertFalse(div.contains("<b>"))
    }

    @Test
    fun escapeForJs_noRawNewlines() {
        val input = "a\\b'c" + "\r" + "\n" + "d" + 8232.toChar() + "e" + 8233.toChar() + "f"
        val got = HtmlText.escapeForJs(input)
        assertFalse(got.contains("\n"))
        assertFalse(got.contains("\r"))
        assertFalse(got.contains(8232.toChar().toString()))
        assertFalse(got.contains(8233.toChar().toString()))
        assertTrue(got.contains("a\\\\b\\'c"))
        assertTrue(got.contains("c\\nd"))
        assertTrue(got.contains("d\\u2028e"))
        assertTrue(got.contains("\\u2028"))
        assertTrue(got.contains("\\u2029"))
    }

    @Test
    fun fontFaceCss_weightAndMime() {
        val bold = File(tmp.newFolder(), "MyFont-Bold.ttf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val css = HtmlBuilder.fontFaceCss("MyFont", listOf(bold))
        assertTrue(css.contains("font-weight:700"))
        assertTrue(css.contains("font/ttf"))
        assertTrue(css.contains("AQID"))
    }

    @Test
    fun fontFaceCss_otfRegular() {
        val reg = File(tmp.newFolder(), "MyFont-Regular.otf").apply { writeBytes(byteArrayOf(4, 5)) }
        val css = HtmlBuilder.fontFaceCss("MyFont", listOf(reg))
        assertTrue(css.contains("font-weight:400"))
        assertTrue(css.contains("font/otf"))
    }

    @Test
    fun fontFaceCss_emptyFamily_empty() {
        assertEquals("", HtmlBuilder.fontFaceCss("", listOf(File("x.ttf"))))
    }

    @Test
    fun spacingCss_paragraphSpacing() {
        val css = HtmlBuilder.spacingCss(2.0, 32, 0.5)
        assertTrue(css.contains("line-height:2.0"))
        assertTrue(css.contains("padding:16px 32px"))
        assertTrue(css.contains("margin-bottom:0.5em"))
    }

    @Test
    fun spacingCss_zeroParagraph_explicitZeroRule() {
        // 2026-12-13: the p rule is always emitted so paragraph
        // separation never falls back to the UA default; 0 is 0.
        assertTrue(
            HtmlBuilder.spacingCss(1.8, 24, 0.0).contains("margin-bottom:0.0em")
        )
    }

    @Test
    fun appendJs_noRawNewlines() {
        val js = HtmlBuilder.appendJs(3, "<div>line1\nline2</div>")
        assertTrue(js.contains("insertAdjacentHTML"))
        assertTrue(js.contains("__rdrGen!==3"))
        assertFalse(js.contains("\n"))
    }

    // --- Render-pipeline hardening (ported from AI Studio defect pass) ---

    @Test
    fun build_containsViewportMeta() {
        assertTrue(build().contains("name=\"viewport\""))
        assertTrue(build().contains("width=device-width"))
    }

    @Test
    fun build_noColorInheritKill() {
        assertFalse(build().contains("color:inherit"))
    }

    @Test
    fun build_linkColorReadable() {
        // DARK theme link color must be present and distinguishable.
        assertTrue(build().contains("color:#A78BFA"))
    }

    @Test
    fun build_tableAndPreContained() {
        val html = build()
        assertTrue(html.contains("overflow-x:auto"))
        assertTrue(html.contains("pre-wrap"))
        assertTrue(html.contains("max-width:100%"))
    }

    @Test
    fun build_darkThemeAttrPresent() {
        assertTrue(build().contains("data-theme=\"dark\""))
    }

    @Test
    fun fontFaceCss_hasFontDisplaySwap() {
        val f = File(tmp.newFolder(), "F.ttf").apply { writeBytes(byteArrayOf(1)) }
        assertTrue(HtmlBuilder.fontFaceCss("F", listOf(f)).contains("font-display:swap"))
    }

    /**
     * Vertical-mode `#frag` regression (2026-11-16): the LINK_JS
     * `#frag` branch used to preventDefault only when the paged
     * pager hook existed, so a vertical-mode tap on a footnote or
     * cross-reference navigated the WebView itself to the
     * chapter-folder URL and out of the reader. The branch must
     * always preventDefault, and route a non-paged tap to the app
     * (Android.onLink) so it scrolls the target into view.
     */
    @Test
    fun build_fragLinks_alwaysPreventDefaultAndRouteToApp() {
        val html = build()
        val frag = html.indexOf("if (h.charAt(0) === '#')")
        assertTrue("LINK_JS has no #frag branch", frag >= 0)
        val branch = html.substring(frag, minOf(html.length, frag + 900))
        val prevent = branch.indexOf("e.preventDefault();")
        assertTrue("frag branch never preventDefaults", prevent >= 0)
        val pager = branch.indexOf("if (window.rdrGoToAnchor)")
        assertTrue("frag branch lost the paged jump", pager > prevent)
        assertTrue(
            "vertical frag taps must reach Android.onLink",
            branch.contains("Android.onLink(h, ci)")
        )
    }
}
