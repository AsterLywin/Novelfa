package com.novelfa.reader.reader

import com.novelfa.reader.theme.ReaderTheme
import java.io.File
import java.util.Base64
import java.util.Locale

/**
 * Pure-JVM port of MainWindow.xaml.cs BuildStyledHtml (672-705),
 * BuildSpacingCss (1605-1619), ApplySpacingLive JS (1621-1629),
 * BuildFontFaceCss/AppendFontFace (2527-2590, base64 @font-face part),
 * and the Append/Prepend insertAdjacentHTML scripts (2062-2149).
 *
 * Dropped per spec (no keyboard on mobile): the shortcut-key script and the
 * `chrome.webview.postMessage` bridge. The scroll reporter is kept, adapted
 * to `Android.onScroll(t,h,c,gen)` via a JavascriptInterface, including the
 * lr-restore `z()` used after prepend. Horizontal page turns in paged mode
 * are driven by the rdrPager script (PAGER_JS_A/B at the bottom of this file):
 * `window.rdrTurn(d)` / `window.rdrLast()`.
 */
object HtmlBuilder {

    /**
     * Family name of the bundled fallback face. The reader font stack
     * ends with this face (see [build]) so text NEVER resolves to the
     * phone's own system font: a user-installed phone font must not be
     * able to re-shape the reader's layout or glyphs. The face is fed
     * by the bundled Vazirmatn files (the same files the app UI font
     * comes from); when they are absent it simply resolves to nothing
     * and the old system-sans-serif fallback applies.
     */
    const val FALLBACK_FAMILY = "NovelfaFallback"

    fun cssQuote(s: String): String =
        (s).replace("\\", "\\\\").replace("'", "\\'")

    fun build(
        baseUrl: String,
        bodyContent: String,
        theme: ReaderTheme,
        fontFamily: String,
        fontSize: Int,
        lineHeight: Double,
        sideMargin: Int,
        paragraphSpacing: Double,
        isEnglish: Boolean,
        fontFaceCss: String,
        docGen: Int,
        paged: Boolean = false,
        // Footnote popup mode: LINK_JS hands marked footnote links
        // to Android.onFootnoteLink instead of navigating. The flag
        // is part of the document (and of the cached-HTML key in
        // ReaderViewModel), so flipping the setting rebuilds the page.
        footnotePopup: Boolean = false
    ): String {
        val sb = StringBuilder()
        val themeAttr = if (theme.isDark) " data-theme=\"dark\"" else " data-theme=\"light\""
        sb.append("<!DOCTYPE html><html")
        if (paged) {
            // Horizontal paging: CSS multicol lays the chapter out as
            // 100vw pages; the flow direction follows the book language
            // (RTL books paginate right-to-left, LTR left-to-right).
            sb.append(" class=\"rdr-paged\" dir=\"")
                .append(if (isEnglish) "ltr" else "rtl").append("\"")
        }
        sb.append(themeAttr).append("><head><meta charset=\"utf-8\">")
        if (paged) {
            // Paged mode MUST render at scale 1: the 100vw pagination math
            // (rdrTurn) breaks if the WebView zooms out to fit the whole
            // N-page strip or the user pinch-zooms. maximum-scale=1 +
            // user-scalable=no locks the scale; font size stays adjustable
            // via the A+/A-/numeric controls.
            sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no\">")
        } else {
            sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        }
        sb.append("<base href=\"")
            .append(baseUrl).append("\">")
        sb.append("<style>html,body{margin:0;padding:0;background-color:")
            .append(theme.bg).append(";scrollbar-width:none;overflow-anchor:none;}")
        sb.append("html::-webkit-scrollbar,body::-webkit-scrollbar{width:0;height:0;display:none;}")
        if (isEnglish) {
            sb.append("html{direction:ltr;}body{direction:ltr;text-align:left;font-family:'")
        } else {
            sb.append("body{direction:rtl;text-align:right;font-family:'")
        }
        sb.append(cssQuote(fontFamily)).append("','").append(FALLBACK_FAMILY).append("',sans-serif;font-size:").append(fontSize)
        sb.append("px;line-height:1.8;padding:16px 24px;background-color:")
            .append(theme.bg).append(";color:").append(theme.text)
            .append(";animation:rdrFade .3s ease-out;}")
        sb.append("@keyframes rdrFade{from{opacity:.3;}to{opacity:1;}}")
        // Windows parity (MainWindow BuildSpacingCss, MaximizedTextWidth=1000):
        // on a wide window the text column is limited and centered so the
        // lines don't stretch too far. The Android port skipped this branch
        // ("mobile"), but a phone in landscape / a tablet IS a wide window —
        // without it the text spans the whole width. Vertical mode only: in
        // paged mode the JS-packed .rdr-page boxes own the geometry. The
        // min() keeps the 1000px cap on very wide screens while still
        // leaving margins on a landscape phone. Shared by every converted
        // format (TXT, Markdown, EPUB, DOCX, ...), so this also covers
        // Markdown, not just TXT.
        sb.append("@media (min-width:700px){html:not(.rdr-paged) body{max-width:min(1000px,85%) !important;margin-left:auto !important;margin-right:auto !important;}}")
        sb.append("body{-webkit-text-size-adjust:100%;overflow-wrap:break-word;word-wrap:break-word;}")
        sb.append("h1,h2,h3,h4,h5,h6{line-height:1.4;margin-top:1.1em;margin-bottom:0.5em;}")
        sb.append("a,a:link,a:visited{color:").append(theme.link)
            .append(" !important;text-decoration:underline;}")
        sb.append("[data-rdr=\"l\"]{direction:ltr;text-align:left;}")
        sb.append("[data-rdr=\"r\"]{direction:rtl;text-align:right;}")
        sb.append("img,svg{max-width:95% !important;width:auto !important;height:auto !important;}")
        sb.append("img{display:block;margin:12px auto;object-fit:contain;}")
        sb.append("table{max-width:100% !important;width:auto !important;display:block !important;")
        sb.append("overflow-x:auto !important;border-collapse:collapse;margin:1em 0;}")
        sb.append("th,td{padding:6px 10px;border:1px solid rgba(128,128,128,0.35);}")
        sb.append("pre{max-width:100% !important;white-space:pre-wrap !important;")
        sb.append("word-break:break-word !important;overflow-x:auto !important;}")
        sb.append("code{word-break:break-word;}")
        // Markdown / EPUB code and quotes: without these, a fenced code
        // block and a blockquote look exactly like plain paragraphs.
        // rgba greys work in both light and dark themes; the
        // start-side border follows the paragraph direction (RTL/LTR).
        sb.append("blockquote{margin:1em 0;padding:0.2em 1em;border-inline-start:3px solid rgba(128,128,128,0.5);background:rgba(128,128,128,0.08);}")
        sb.append("pre{font-family:monospace;background:rgba(128,128,128,0.12);padding:12px;border-radius:8px;}")
        sb.append("code{font-family:monospace;background:rgba(128,128,128,0.12);padding:0 4px;border-radius:4px;}")
        sb.append("pre code{background:transparent;padding:0;border-radius:0;}")
        sb.append("th{background:rgba(128,128,128,0.12);}")
        // th/td text follows the paragraph's own alignment attribute
        // (flexmark's TablesExtension writes align="left|right|center"
        // per GFM's :---/:---:/---: column syntax) rather than
        // inheriting the page's RTL default on every cell.
        sb.append("th[align],td[align]{text-align:inherit;}")
        sb.append("hr{border:none;border-top:1px solid rgba(128,128,128,0.35);margin:1.5em 0;}")
        // Markdown lists (flexmark's plain <ul>/<ol>/<li>, GFM task
        // lists, and Windows-parity nesting): the WebView UA sheet
        // indents lists with the PHYSICAL margin-left/padding-left,
        // which is backwards for an RTL body (the bullets/numbers and
        // the hanging indent end up on the wrong side, and a list
        // inside a right-aligned paragraph looks unstyled/broken).
        // padding-inline-start follows the element's own direction
        // instead, so a nested English code block or link (wrapped in
        // [data-rdr="l"] by HtmlText) still indents correctly even
        // inside an RTL list.
        sb.append("ul,ol{margin:0.5em 0;padding-inline-start:1.6em;padding-left:0;padding-right:0;}")
        // Windows parity: the Windows reader's bare <li> items sit
        // tight with no gap between them. The 0.25em item margin made
        // every Markdown list look gappy next to Windows even after
        // the <p> unwrap (2026-11-26 follow-up: Aster still saw list
        // spacing wrong on the phone with the unwrap in place).
        sb.append("li{margin:0;}")
        sb.append("li>ul,li>ol{margin:0;}")
        // GFM task list ([ ] / [x]): flexmark's TaskListExtension
        // renders <li class="task-list-item"><input type="checkbox"
        // disabled ...>. The bare native checkbox is a tiny OS widget
        // that is barely visible (and often literally invisible) in
        // the dark theme, and it sits flush against the RTL-mirrored
        // list indent with no breathing room — this is the single
        // most common "didn't render" complaint for Markdown task
        // lists. Drop its own marker and give it a plain, theme-aware
        // box instead; the item keeps its normal bullet removed since
        // the checkbox already marks it.
        sb.append("li.task-list-item{list-style:none;margin-inline-start:-1.6em;padding-inline-start:1.6em;}")
        sb.append("input.task-list-item-checkbox{width:1em;height:1em;margin-inline-end:0.4em;vertical-align:middle;accent-color:")
            .append(theme.link).append(";}")
        // Definition lists (flexmark's DefinitionExtension: <dl><dt>
        // term</dt><dd>definition</dd></dl>) had no rule at all, so
        // every <dd> sat flush left under its <dt> with no visual
        // relationship between them — indistinguishable from plain
        // paragraphs. The indent follows direction like blockquote.
        sb.append("dt{font-weight:bold;margin-top:0.6em;}")
        sb.append("dd{margin:0.1em 0 0.6em;padding-inline-start:1.2em;border-inline-start:2px solid rgba(128,128,128,0.3);}")
        // Footnote references ({ElementExtension} FootnoteExtension):
        // the inline marker is <sup class="footnote-ref"><a href=
        // "#fn-N">N</a></sup>; the block at the document's end is
        // <div class="footnotes"><hr/><ol><li id="fn-N">...<a
        // class="footnote-backref">↩</a></li></ol></div>. Neither the
        // ref nor the backref had their own style, so both inherited
        // the page's big reading font size and full link-color
        // underline — a footnote marker the same size as the running
        // text, underlined like a normal link, reads as unstyled.
        sb.append("sup.footnote-ref{font-size:0.7em;line-height:0;}")
        sb.append("sup.footnote-ref a,a.footnote-backref{text-decoration:none !important;}")
        sb.append(".footnotes{font-size:0.9em;}")
        sb.append(".footnotes ol{padding-inline-start:1.4em;}")
        sb.append(".footnotes li{margin:0.4em 0;}")
        sb.append("a.footnote-backref{margin-inline-start:0.3em;}")
        // Footnote references are a single superscript digit: the
        // paged tap hit-test is exact, so a near miss turned the
        // page instead of opening the popup (phone report
        // 2026-12-13). Invisible padding grows the tap target;
        // the negative margin keeps layout untouched.
        sb.append("a[data-novelfa-footnote]{padding:0.45em 0.35em;margin:-0.45em -0.35em;}")
        // Plain (non-footnote) <sup>/<sub> (SuperscriptExtension /
        // StrikethroughSubscriptExtension): the WebView UA default
        // shrinks the font but keeps the line-box tall, which opens a
        // visible gap above/below the line wherever one appears — on
        // the reader's already-large font size and custom line-height
        // this gap is much more noticeable than on an ordinary web
        // page. line-height:0 keeps the line from being pushed apart.
        sb.append("sup,sub{line-height:0;}")
        sb.append("del,s{opacity:0.75;}")
        sb.append("[data-theme=\"dark\"] [style*=\"background:#fff\" i],")
        sb.append("[data-theme=\"dark\"] [style*=\"background:white\" i]{background-color:transparent !important;}")
        // Search + highlight marks. The highlight background comes
        // from the mark's inline style (the chosen color); search
        // marks use fixed bright colors so the current match reads
        // in both themes.
        sb.append("mark.rdr-find{background-color:#FF8C00 !important;color:#000 !important;}")
        sb.append("mark.rdr-find-cur{background-color:#FFD400 !important;color:#000 !important;outline:2px solid #FF8C00;}")
        // Highlight fills are all light, so the marked text stays dark
        // in both themes (inherited light text on a light fill would
        // be unreadable in dark mode).
        sb.append("mark.rdr-hl{color:#000;}")
        sb.append("</style>")
        sb.append("<style id=\"rdrFontFace\">").append(fontFaceCss).append("</style>")
        sb.append("<style id=\"readerSpacing\">")
            .append(spacingCss(lineHeight, sideMargin, paragraphSpacing)).append("</style>")
        if (paged) {
            // Paged layout overrides: the body becomes a horizontal
            // multicol pager (one 100vw column = one page); side margins
            // move onto the chapter div so columns stay exactly 100vw.
            // This style block comes after #readerSpacing on purpose.
            sb.append("<style id=\"rdrPaged\">").append(pagedCss(sideMargin))
                .append("</style>")
        }
        sb.append("<script>window.__rdrGen=").append(docGen).append(";</script>")
        sb.append("<script>window.__rdrFootnotePopup=")
            .append(if (footnotePopup) "true" else "false").append(";</script>")
        sb.append("<script>(function(){")
        sb.append("var lt=-1,lh=-1,lc=-1,lr=-1,lci=-1,lpt=0,lfr=-1,lst=0,lht=0,spans=null,spansH=-1;")
        // Height is the BODY's scrollHeight, NOT max(documentElement,
        // body): documentElement.scrollHeight floors at the viewport
        // height, so while the document is shorter than the viewport
        // its growth is invisible (h stays == c) and the change gate
        // below never fires onScroll again. The append chain then
        // stalls after the first stitch: a book whose leading
        // chapters are short (Shinomonogatari II: chapter 1 empty,
        // chapter 2 one line, ~193px at 18sp vs a ~891px viewport)
        // stuck on chapter 2 forever, with maxScroll 0 so no scroll
        // event could ever rescue it. The body holds every chapter,
        // so its scrollHeight IS the true content height — and once
        // content exceeds the viewport it equals d.scrollHeight, so
        // tall documents report exactly what they did before.
        // Paged documents skip the reporter entirely: the pill and
        // anchor come from onPagerReport, and the 200ms forced-layout
        // reads (querySelectorAll + offset*) landed mid page-turn
        // animation on weak phones (lag report 2026-12-13). A
        // torn-down pager removes the rdr-paged class, so reporting
        // resumes exactly when the document becomes a scrolling flow.
        sb.append("function r(){try{var d=document.documentElement,b=document.body;")
        sb.append("if(d.classList.contains('rdr-paged'))return;")
        sb.append("var t=Math.round(Math.max(d.scrollTop||0,b.scrollTop||0)),")
        sb.append("h=b.scrollHeight||d.scrollHeight||0,")
        sb.append("c=d.clientHeight||b.clientHeight||0;")
        // Idle fast path: geometry identical to the last report
        // and no resend/height re-measure due — the 200ms tick
        // then costs three cached reads instead of the chapter
        // span walk + bridge resends. Any geometry change, the
        // 1s dropped-report resend, the 3s section resend and
        // the 1.2s height re-measure still take the full path.
        sb.append("var nw0=Date.now();if(t==lt&&h==lh&&c==lc&&nw0-lst<=1000&&nw0-lpt<=3000&&nw0-lht<=1200)return;")
        // Visible-chapter tracking: the chapter div whose span holds the
        // viewport top is the chapter being READ. Reported on change via
        // Android.onChapter — appends/prepends stitch the continuous
        // window around the reading position and must not move it.
        // Chapter spans are cached and rebuilt only when the document
        // height changes (stitch/trim/image settle): querySelectorAll +
        // offsetTop/offsetHeight on EVERY scroll event forced a layout
        // read per frame on weak phones (EPUB lag report 2026-12-17).
        sb.append("var ci=-1,co=0,chh=1;try{if(spans==null||spansH!=h){spans=[];spansH=h;var chs=d.querySelectorAll('.rdr-chap');")
        sb.append("for(var k=0;k<chs.length;k++){spans.push([parseInt(chs[k].getAttribute('data-idx'),10),chs[k].offsetTop||0,chs[k].offsetHeight||0]);}}")
        sb.append("for(var k=0;k<spans.length;k++){var o=spans[k][1],hh=spans[k][2];")
        sb.append("if(t>=o&&t<o+hh){ci=spans[k][0];co=o;chh=hh;break;}}")
        sb.append("if(ci<0&&spans.length){var fq=spans[0],lq=spans[spans.length-1];")
        sb.append("if(t<fq[1]){ci=fq[0];co=fq[1];chh=fq[2];}")
        sb.append("else if(t>=lq[1]){ci=lq[0];co=lq[1];chh=lq[2];}}}catch(x){}")
        sb.append("if(ci!=lci){lci=ci;if(ci>=0){try{Android.onChapter(ci,window.__rdrGen);}catch(x){}}}")
        // In-section position: the fraction of the top chapter's height
        // above the viewport top (see SectionPosition.kt). Reported
        // when it moves by 1% of the chapter or 1000ms pass, so the
        // Kotlin side can persist it without a bridge call per frame.
        // It fires before onScroll below, so a height change and its
        // new fraction arrive in the same order on the Kotlin side.
        sb.append("if(ci>=0){var fr=chh>0?Math.min(0.999,Math.max(0,(t-co)/chh)):0;")
        sb.append("var now=Date.now();")
        sb.append("if(Math.abs(fr-lfr)>=0.01||now-lpt>3000){lpt=now;lfr=fr;")
        sb.append("try{Android.onSectionPos(ci,fr,window.__rdrGen);}catch(x){}}}")
        // Vertical page counts (see onChapterScreens): each chapter's
        // height in screens, reported when it changes — a chapter
        // newly stitched in, or images/fonts settling and moving its
        // height. The native side records it into the per-layout
        // chapter-count map, so the vertical pill can show the same
        // book-wide numbers as the paged pill. Paged documents are
        // excluded: their .rdr-chap is the fixed stage (one viewport
        // tall), so every chapter would report 1 screen and pollute
        // the vertical map. A zero viewport reports nothing (the
        // division would invent screens). The block is failure-proof:
        // a missing bridge or a bad measurement must never break the
        // scroll/chapter/section reports around it.
        // Report the chapter's height in CSS px, NOT whole screens:
        // chapters stitch with no page break, so per-chapter ceil
        // inflated the book total by up to a screen per chapter,
        // and screen counts also changed whenever the chrome
        // resized the viewport (2026-12-13). Height depends only
        // on width/layout; the native side sums heights and
        // divides by the current viewport once.
        // Height re-measure at most twice a second: offsetHeight per
        // chapter on every scroll event is a forced-layout read; the
        // 200ms interval still catches settles within ~1.2s.
        sb.append("if(c>0&&Date.now()-lht>1200){lht=Date.now();try{")
        sb.append("if(window.__rdrHeights==null)window.__rdrHeights={};")
        sb.append("var chs2=d.querySelectorAll('.rdr-chap');")
        sb.append("for(var k2=0;k2<chs2.length;k2++){var el2=chs2[k2];")
        sb.append("var ix2=parseInt(el2.getAttribute('data-idx'),10);")
        sb.append("if(isNaN(ix2))continue;")
        sb.append("var sc2=Math.round(el2.offsetHeight||0);")
        sb.append("if(sc2>0&&window.__rdrHeights[ix2]!==sc2){window.__rdrHeights[ix2]=sc2;")
        sb.append("try{Android.onChapterScreens(ix2,sc2,window.__rdrGen);}catch(x){}}}}catch(x){}}")
        // Re-send at most once a second even when geometry is
        // unchanged: a report dropped native-side (mid-stitch
        // isAppending / tryLock) was otherwise lost forever when
        // the document could not scroll to generate a new one —
        // the first-section stall (phone report 2026-12-13). The
        // native guards make repeats cheap and idempotent.
        sb.append("var nw2=Date.now();")
        sb.append("if(t!=lt||h!=lh||c!=lc||nw2-lst>1000){lt=t;lh=h;lc=c;lst=nw2;")
        sb.append("try{Android.onScroll(t,h,c,window.__rdrGen);}catch(x){}}")
        sb.append("else if(h>c){lr=t/(h-c);}}catch(x){}}")
        sb.append("function z(){try{if(lr>=0){var d=document.documentElement,b=document.body;")
        sb.append("var h=b.scrollHeight||d.scrollHeight||0,")
        sb.append("c=d.clientHeight||b.clientHeight||0;")
        sb.append("var nt=Math.round(lr*Math.max(h-c,0));d.scrollTop=nt;b.scrollTop=nt;}}catch(x){}")
        // A resize changes every chapter's screens: forget the
        // reported values so r() re-reports them all for the new
        // viewport (the native map is keyed by viewport too).
        sb.append("window.__rdrHeights={};spans=null;lht=0;r();}")
        // Scroll reports coalesce to one per animation frame (passive,
        // so the browser never waits on us to scroll); the 200ms
        // interval remains the safety net for non-scroll changes.
        sb.append("var raf=0;function rs(){if(!raf)raf=requestAnimationFrame(function(){raf=0;r();});}")
        sb.append("window.addEventListener('scroll',rs,{passive:true});window.addEventListener('resize',z);setInterval(r,200);")
        sb.append("})();</script>")
        // In-book link interception for every build (see LINK_JS):
        // without it a tapped link navigates the WebView itself out of
        // the reader shell.
        sb.append("<script>").append(LINK_JS).append("</script>")
        // Image-save taps (see IMAGE_JS): every build, paged and
        // vertical, so an image tap always opens the save dialog.
        sb.append("<script>").append(IMAGE_JS).append("</script>")
        // In-chapter search + highlight marks + selection reporting
        // (see SEARCH_JS / SELECT_JS): every build, paged and
        // vertical. The mark styles live in the main style block.
        sb.append("<script>").append(SEARCH_JS).append("</script>")
        sb.append("<script>").append(SELECT_JS).append("</script>")
        if (paged) {
            // rdrPager: deterministic block-level pagination (see PAGER_JS).
            // Runs before <body> is parsed; its boot waits for
            // DOMContentLoaded, then for fonts/images to settle.
            sb.append("<script>").append(PAGER_JS_A).append(PAGER_JS_B).append("</script>")
        }
        sb.append("</head><body>").append(bodyContent).append("</body></html>")
        return sb.toString()
    }

    /**
     * Paged-mode overrides (v2, rdrPager). The chapter div becomes a
     * fixed stage; the pager script measures the chapter's blocks and
     * packs them into explicit .rdr-page boxes inside a transformed
     * .rdr-strip. No multicol, no scroll geometry: page positions are
     * constructed in JS pixels. The side margin lives on .rdr-page
     * padding; ReaderViewModel.refreshSpacing() rebuilds this block so
     * margin changes apply on the next load (live swaps go through
     * pagedStyleUpdateJs + rdrPaginate()).
     */
    fun pagedCss(sideMargin: Int): String {
        val sb = StringBuilder()
        sb.append("html.rdr-paged,html.rdr-paged body{height:100%;}")
        sb.append("html.rdr-paged{overflow:hidden;}")
        // The WebView now receives ACTION_DOWN in paged mode (so tall
        // pages can scroll); without this, every tap flashes the
        // WebView's default tap highlight over the page.
        sb.append("html.rdr-paged body{-webkit-tap-highlight-color:transparent;}")
        sb.append("html.rdr-paged body{margin:0 !important;padding:0 !important;")
        // Windows parity: chapter fades in on load (rdrFade .3s).
        sb.append("animation:rdrFade .3s ease-out;}")
        sb.append("@keyframes rdrFade{from{opacity:.3;}to{opacity:1;}}")
        // touch-action:pan-y — the browser owns vertical panning
        // (tall-page scroll); horizontal moves are delivered to
        // the drag handler instead of being taken over/cancelled.
        sb.append("html.rdr-paged .rdr-chap{position:absolute;top:0;right:0;bottom:0;left:0;overflow:hidden;touch-action:pan-y;}")
        // will-change is permanent: toggling it in JS around
        // every turn/drag promoted+demoted the chapter-wide
        // layer each time (re-raster on weak GPUs).
        sb.append(".rdr-strip{position:absolute;top:0;bottom:0;left:0;will-change:transform;")
        sb.append("transition:transform .28s ease;}")
        sb.append(".rdr-strip.rdr-notrans{transition:none !important;}")
        sb.append(".rdr-page{position:absolute;top:0;height:100%;overflow:hidden;")
        sb.append("box-sizing:border-box;padding:16px ").append(sideMargin).append("px;}")
        sb.append(".rdr-tallwrap{height:100%;overflow-y:auto;}")
        // Windows parity for images: an image always fits COMPLETELY inside
        // one page. The cap leaves room for the page padding (32px), the
        // image's own margins (24px) and a possible caption, so a figure
        // can never overflow its page or force a phantom page.
        sb.append("html.rdr-paged img{max-height:calc(100vh - 128px) !important;}")
        // Full-bleed image pages (see markImagePages in PAGER_JS): the
        // page padding is dropped, the single image fills the whole
        // content box (contain: never cropped, never distorted), and a
        // blurred cover copy of the same image sits behind it, so the
        // aspect-mismatch remainder reads as artwork-colored ambience
        // instead of empty black bars. The backdrop rule is deliberately
        // more specific than the main-image rule below so it wins.
        sb.append(".rdr-page.rdr-imgpage{padding:0 !important;}")
        sb.append(".rdr-page.rdr-imgpage>:not(.rdr-imgbg){position:relative;z-index:1;height:100% !important;margin:0 !important;display:flex;align-items:center;justify-content:center;}")
        sb.append(".rdr-page.rdr-imgpage img,.rdr-page.rdr-imgpage svg{width:100% !important;height:100% !important;max-width:100% !important;max-height:none !important;margin:0 !important;object-fit:contain !important;}")
        sb.append(".rdr-imgbg{position:absolute;top:0;right:0;bottom:0;left:0;overflow:hidden;pointer-events:none;}")
        sb.append(".rdr-page.rdr-imgpage .rdr-imgbg img,.rdr-page.rdr-imgpage .rdr-imgbg svg{width:100% !important;height:100% !important;max-width:none !important;max-height:none !important;margin:0 !important;object-fit:cover !important;filter:blur(28px) brightness(0.65);transform:scale(1.15);}")
        return sb.toString()
    }

    /** Port of BuildSpacingCss; the maximized max-width branch is skipped (mobile). */
    fun spacingCss(lineHeight: Double, sideMargin: Int, paragraphSpacing: Double): String {
        var css = "body{line-height:" + String.format(Locale.US, "%.1f", lineHeight) +
            " !important;padding:16px " + sideMargin + "px !important;}" +
            "body *{line-height:inherit !important;}"
        // Always emit the paragraph rule (0 truly means 0): with
        // no rule at all, separation fell back to the WebView UA
        // default and TXT/MD paragraphs rendered flat (phone
        // report 2026-12-13). Unset books default to 0.9em in
        // ReaderViewModel, so the common case gets real spacing.
        css += "p{margin-top:0 !important;margin-bottom:" +
            String.format(Locale.US, "%.1f", paragraphSpacing) + "em !important;}"
        return css
    }

    /** Port of ApplySpacingLive: JS replacing the #readerSpacing style element. */
    fun spacingUpdateJs(css: String): String {
        val esc = css.replace("\\", "\\\\").replace("'", "\\'")
        return "(function(){var s=document.getElementById('readerSpacing');if(!s){return 'no';}" +
            "if(s.styleSheet){s.styleSheet.cssText='$esc';}else{s.innerHTML='$esc';}return 'ok';})();" +
            REPAGINATE_JS
    }

    /**
     * Live swap of the #rdrPaged style element (paged mode's margin lives
     * there, on .rdr-page padding) followed by a repagination, since page
     * geometry depends on it. No-op in continuous documents (no such
     * element, no rdrPaginate global).
     */
    fun pagedStyleUpdateJs(css: String): String {
        val esc = css.replace("\\", "\\\\").replace("'", "\\'")
        return "(function(){var s=document.getElementById('rdrPaged');if(!s){return 'no';}" +
            "if(s.styleSheet){s.styleSheet.cssText='$esc';}else{s.innerHTML='$esc';}return 'ok';})();" +
            REPAGINATE_JS
    }

    /**
     * One-eval live settings swap (font size + spacing + paged
     * margin + docGen sync), replacing the old per-tap full
     * document reload: the style elements are swapped in place,
     * the body font-size is set inline (the same value a rebuild
     * would bake into the body rule), `window.__rdrGen` is moved
     * to the generation the ViewModel patched into its HTML copy
     * (so bridge reports from this still-live document are not
     * dropped as stale), and the pager repaginates once.
     */
    fun liveSettingsJs(
        spacingCss: String,
        pagedCss: String,
        fontSizePx: Int,
        docGen: Int
    ): String {
        fun esc(css: String) = css.replace("\\", "\\\\").replace("'", "\\'")
        return "(function(){try{window.__rdrGen=$docGen;" +
            "if(document.body)document.body.style.fontSize='${fontSizePx}px';" +
            "var s=document.getElementById('readerSpacing');" +
            "if(s){if(s.styleSheet){s.styleSheet.cssText='${esc(spacingCss)}';}" +
            "else{s.innerHTML='${esc(spacingCss)}';}}" +
            "var p=document.getElementById('rdrPaged');" +
            "if(p){if(p.styleSheet){p.styleSheet.cssText='${esc(pagedCss)}';}" +
            "else{p.innerHTML='${esc(pagedCss)}';}}" +
            "}catch(e){}})();" + REPAGINATE_JS
    }

    private fun jsStringLiteral(s: String): String =
        "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'"

    /**
     * Paged mode: jump to the page holding the element with id [frag]
     * (rdrGoToAnchor queues the jump if pagination is still running).
     */
    fun anchorJumpJs(frag: String): String =
        "(function(){try{if(window.rdrGoToAnchor)window.rdrGoToAnchor(" +
            jsStringLiteral(frag) + ");}catch(e){}})();"

    /**
     * Vertical mode: scroll the element with id [frag] (or a legacy
     * <a name>) into view — used for in-book links whose target lives in
     * another chapter file.
     */
    fun anchorScrollJs(frag: String): String =
        "(function(){try{var id=" + jsStringLiteral(frag) + ";" +
            "var el=document.getElementById(id)||document.querySelector('a[name=\"'+id+'\"]');" +
            "if(el){el.scrollIntoView();return 'ok';}return 'miss';}catch(e){return 'err';}})();"

    /**
     * Vertical mode: scroll to a fraction inside a chapter — the
     * in-section restore. Finds .rdr-chap[data-idx] and sets scrollTop
     * to its top + fraction * height, then returns that scrollTop as
     * a number so the caller can track it ('miss'/'err' otherwise).
     * The fraction comes from [SectionPosition] via the scroll
     * reporter; it survives font/spacing reflows, unlike a pixel
     * offset (see SectionPosition.kt).
     */
    fun sectionRestoreJs(chapterIdx: Int, fraction: Float): String {
        val frac = "%.4f".format(Locale.US, fraction.coerceIn(0f, 0.999f))
        return "(function(){try{var el=document.querySelector('.rdr-chap[data-idx=\"$chapterIdx\"]');" +
            "if(!el)return 'miss';var y=el.offsetTop+el.offsetHeight*$frac;" +
            "document.documentElement.scrollTop=y;document.body.scrollTop=y;return ''+Math.round(y);}" +
            "catch(e){return 'err';}})();"
    }

    /** Ask the pager (if present) to rebuild after a live style swap. */
    private const val REPAGINATE_JS =
        "(function(){try{if(window.rdrPaginate)window.rdrPaginate();}catch(e){}})();"

    /**
     * Port of AppendFontFace: weight 700 if the filename contains "bold"
     * else 400, mime font/otf for .otf else font/ttf.
     *
     * Fonts are base64-embedded, as they were before 2026-10-29.
     * The novelfa-font:// interceptor tried in 001c9f2b NEVER served
     * a font on device and broke every user-chosen font: with the
     * `novelfa-font://<name>` form, Android's Uri puts the name in
     * the authority, not the path, so lastPathSegment is null and the
     * interceptor returned null for every face — the text fell back
     * to the system font in EPUB, TXT, Markdown and DOCX alike. Do
     * NOT reintroduce a custom-scheme font URL without a device test
     * proving a font actually renders; the base64 form is slower
     * (multi-MB page strings) but it is the proven one. The cost is
     * contained by ReaderViewModel's cachedFontFaceCss (rebuilt only
     * when the font changes) and by the shared document cache.
     */
    fun fontFaceCss(family: String, files: List<File>): String {
        if (family.isEmpty()) {
            return ""
        }
        val sb = StringBuilder()
        for (f in files) {
            val bytes = try {
                f.readBytes()
            } catch (e: Exception) {
                continue
            }
            val lowerName = f.nameWithoutExtension.lowercase(Locale.ROOT)
            val weight = if (lowerName.contains("bold")) "700" else "400"
            val mime = if (f.name.lowercase(Locale.ROOT).endsWith(".otf")) "font/otf" else "font/ttf"
            sb.append("@font-face{font-family:'").append(cssQuote(family))
                .append("';font-weight:").append(weight)
                .append(";font-display:swap;src:url(data:").append(mime).append(";base64,")
                .append(Base64.getEncoder().encodeToString(bytes)).append(");}")
        }
        return sb.toString()
    }

    /** Port of the AppendNextChapter insert script (docGen-guarded). */
    fun appendJs(docGen: Int, chunk: String): String =
        "(function(){if(window.__rdrGen!==$docGen)return 0;" +
            "document.body.insertAdjacentHTML('beforeend', '" +
            HtmlText.escapeForJs(chunk) + "');return 1;})();"

    /**
     * Removes out-of-window chapters from the DOM (continuous-mode trim):
     * deletes every `.rdr-chap` div whose `data-idx` falls outside
     * [keepFirst]..[keepLast], then compensates `scrollTop` ONLY for height
     * removed ABOVE the viewport (removing below-viewport chapters must not
     * move the scroll position). `querySelectorAll` returns a static list,
     * so removal during iteration is safe. DocGen-guarded like the
     * append/prepend scripts.
     */
    fun dropJs(docGen: Int, keepFirst: Int, keepLast: Int): String =
        "(function(){if(window.__rdrGen!==$docGen)return 0;" +
            "var d=document.documentElement,b=document.body;" +
            "function T(){return Math.max(d.scrollTop||0,b.scrollTop||0);}" +
            "function S(v){d.scrollTop=v;b.scrollTop=v;}" +
            "var ot=T(),removedAbove=0;" +
            "var chaps=b.querySelectorAll('.rdr-chap');" +
            "for(var i=0;i<chaps.length;i++){" +
            "var idx=parseInt(chaps[i].getAttribute('data-idx'),10);" +
            "if(idx<$keepFirst||idx>$keepLast){" +
            "var r=chaps[i].getBoundingClientRect();" +
            "if(r.bottom<=1)removedAbove+=r.height;" +
            "chaps[i].parentNode.removeChild(chaps[i]);}}" +
            "S(Math.max(0,ot-removedAbove));" +
            "return 1;})();"

    /** Port of the PrependPreviousChapter insert script (scroll-preserving). */
    fun prependJs(docGen: Int, chunk: String, divider: String): String =
        "(function(){if(window.__rdrGen!==$docGen)return 0;" +
            "var d=document.documentElement,b=document.body;" +
            // Same true-height rule as the scroll reporter (see r()):
            // with the viewport-floored max(), prepending a short
            // chapter above a short document measured ph-oh as 0, so
            // the reading content jumped down by the inserted height
            // instead of staying put.
            "function H(){return b.scrollHeight||d.scrollHeight||0;}" +
            "function T(){return Math.max(d.scrollTop||0,b.scrollTop||0);}" +
            "function S(v){d.scrollTop=v;b.scrollTop=v;}" +
            "var cs=b.getElementsByTagName('div'),f=null;" +
            "for(var i=0;i<cs.length;i++){if(cs[i].className=='rdr-chap'){f=cs[i];break;}}" +
            "var oh=H(),ot=T();" +
            "if(f){f.insertAdjacentHTML('afterbegin','" + HtmlText.escapeForJs(divider) + "');}" +
            "b.insertAdjacentHTML('afterbegin','" + HtmlText.escapeForJs(chunk) + "');" +
            "var ph=H();S(ot+(ph-oh));" +
            "return 1;})();"

    /**
     * rdrPager script (paged builds only) — GENERATED, DO NOT REINDENT.
     * Byte-identical to the pager.js verified in headless Chromium
     * (488 pagination checks + 68 link checks: text integrity, per-page
     * fit, turn contract, RTL+LTR geometry, repagination anchors,
     * in-book link navigation). It assigns window.rdrTurn /
     * window.rdrLast / window.rdrGoToAnchor explicitly: the old multicol
     * versions were declared inside the reporter script's IIFE and were
     * never callable from native code (verified:
     * typeof window.rdrTurn === 'undefined').
     */
    private const val PAGER_JS_A = """// rdrPager — deterministic block-level pagination for Novelfa paged mode.
//
// Replaces the CSS-multicol pager. Why: multicol page geometry was DERIVED
// from Blink's fragmentation layout (scrollWidth / scrollLeft), which is
// inexact — phantom pages, sliced images, RTL scroll-model drift. Here the
// geometry is CONSTRUCTED: after fonts/images settle, the chapter's blocks
// are measured at the exact page content size and packed into explicit
// .rdr-page boxes; navigation is a physical translateX on the strip.
// No vw units, no scrollWidth, no scrollLeft anywhere.
//
// Contract with native code (unchanged from the multicol version):
//   rdrTurn(d)  -> 'page' | 'start' | 'end' | 'busy' | 'torn'
//   ('torn' = the pager tore down: the document is a scrolling flow
//   page now, so native code must NOT retry it as a busy pager —
//   it must fall back to a viewport scroll / chapter move, or the
//   reader goes silently dead after its one reload is spent.)
//   rdrLast()   -> 'ok' | 'no'   (land on the last page)
//   Android.onScroll(t,h,c,gen) is fed synthesized values
//   (t = page*clientH, h = pages*clientH) so the bridge stays meaningful.
// Extra: rdrPaginate() rebuilds (spacing/margin/font/resize), restoring the
// reading position by anchor block; rdrPageCount()/rdrCurrentPage().
(function () {
    var de = document.documentElement;
    if (!de.classList.contains('rdr-paged')) return;

    var EPS = 1.5;              // packing tolerance (px)
    var TURN_MS = 320;          // rAF page-turn duration (with swing)
    var JUMP_MS = 300;          // rAF jump-glide duration (no swing)
    var SETTLE_TIMEOUT = 2500;  // max wait for fonts/images before paginating
    // Was 3: images in one chapter often arrive staggered, and each
    // arrival schedules one debounced repagination — 3 was exhausted
    // before the last images landed, leaving pages measured with
    // zero-height images and their overflow CLIPPED (.rdr-page
    // overflow:hidden), i.e. "the next page never renders fully".
    // 10 stays bounded (loads are finite) while covering staggered
    // image arrivals in image-heavy chapters.
    var MAX_AUTO_REPAGINATE = 10;

    var rtl = de.getAttribute('dir') === 'rtl';
    var chap = null;            // .rdr-chap — becomes the stage
    var source = null;          // .rdr-source — pristine chapter content (display:none)
    var strip = null;           // .rdr-strip — transformed page strip
    var pages = [];             // [{el, firstLi, firstTok}]
    var cur = 0;
    var ready = false;
    var lockUntil = 0;
    var pendingLast = false;
    var pendingAnchor = null;
    // Text-point restore queued by native code (rdrGoToAnchorFrag)
    // while the pager is still building: applied by paginate() when
    // its build finishes, then cleared, so a later repagination
    // (late images, resize, spacing) never jumps back to it after
    // the user has turned pages.
    var pendingFrag = null;
    var autoRepag = 0;
    var repagTimer = 0;
    var building = false;

    // ------------------------------------------------------------------
    // Tag classification (structure-based; EPUB XHTML is semantic enough
    // that computed styles are not needed to classify blocks).
    // ------------------------------------------------------------------
    var ATOMIC_TAGS = {
        IMG: 1, TABLE: 1, PRE: 1, HR: 1, FIGURE: 1, VIDEO: 1, AUDIO: 1,
        IFRAME: 1, SVG: 1, CANVAS: 1, OBJECT: 1, EMBED: 1, FORM: 1,
        FIELDSET: 1, MATH: 1
    };
    var TEXT_TAGS = {
        P: 1, H1: 1, H2: 1, H3: 1, H4: 1, H5: 1, H6: 1, LI: 1, DT: 1, DD: 1,
        SUMMARY: 1, FIGCAPTION: 1, CAPTION: 1, TD: 1, TH: 1
    };
    var BLOCK_TAGS = {
        P: 1, DIV: 1, SECTION: 1, ARTICLE: 1, ASIDE: 1, NAV: 1, HEADER: 1,
        FOOTER: 1, MAIN: 1, H1: 1, H2: 1, H3: 1, H4: 1, H5: 1, H6: 1,
        UL: 1, OL: 1, LI: 1, DL: 1, DT: 1, DD: 1, BLOCKQUOTE: 1, FIGURE: 1,
        FIGCAPTION: 1, TABLE: 1, PRE: 1, HR: 1, FORM: 1, FIELDSET: 1,
        ADDRESS: 1, DETAILS: 1
    };
    // Elements that make a text block unsafe to split (splitting would
    // need to reason about their layout) — such blocks fall back instead.
    var UNSPLITTABLE_INSIDE = 'img,svg,table,video,audio,iframe,object,embed,pre,math,canvas';

    function isBlockLevel(node) {
        return node.nodeType === 1 && !!BLOCK_TAGS[node.tagName];
    }

    // Group a container's children into top-level items: block elements
    // stand alone; runs of text/inline nodes are wrapped in .rdr-anon so
    // they become measurable, movable blocks.
    function topItems(container) {
        var items = [], run = null, i, n;
        function flush() {
            if (run && run.childNodes.length) items.push(run);
            run = null;
        }
        for (i = 0; i < container.childNodes.length; i++) {
            n = container.childNodes[i];
            if (isBlockLevel(n)) {
                flush();
                items.push(n);
            } else if (n.nodeType === 3 && !/\S/.test(n.nodeValue)) {
                // whitespace-only text between blocks: layout-irrelevant
                continue;
            } else {
                if (!run) {
                    run = document.createElement('div');
                    run.className = 'rdr-anon';
                }
                run.appendChild(n.cloneNode(true));
            }
        }
        flush();
        return items;
    }

    function hasBlockChild(el) {
        for (var i = 0; i < el.childNodes.length; i++) {
            if (isBlockLevel(el.childNodes[i])) return true;
        }
        return false;
    }

    // Flatten the chapter tree into an ordered leaf stream. Containers are
    // descended into; each leaf remembers its wrapper chain (outermost
    // first) so page fragments can be wrapped in shallow clones of the
    // original containers (styles, backgrounds, indents preserved).
    // Returns [{chain:[el,...], leaf:el}]
    function flatten(container, chain, out) {
        var items = topItems(container), i, it;
        for (i = 0; i < items.length; i++) {
            it = items[i];
            if (!ATOMIC_TAGS[it.tagName] && !TEXT_TAGS[it.tagName] && hasBlockChild(it)) {
                flatten(it, chain.concat([it]), out);
            } else {
                out.push({ chain: chain, leaf: it });
            }
        }
        return out;
    }

    // Wrap a leaf clone in shallow clones of its chain (innermost last).
    function wrapFragment(chain, leafClone) {
        var node = leafClone, i, w;
        for (i = chain.length - 1; i >= 0; i--) {
            w = chain[i].cloneNode(false);
            w.appendChild(node);
            node = w;
        }
        return node;
    }

    // ------------------------------------------------------------------
    // Text splitting. A splittable leaf (pure text + inline markup) is
    // tokenized into words / atomic inline elements, each token knowing
    // its inline-ancestor chain. Fragments are rebuilt by replaying a
    // token range and cloning the chain — so a split never loses or
    // duplicates a character (the token stream partitions the text).
    // ------------------------------------------------------------------
    function tokenize(leaf) {
        var tokens = [];
        function walk(node, chain) {
            var i, ch, m, last, re;
            for (i = 0; i < node.childNodes.length; i++) {
                ch = node.childNodes[i];
                if (ch.nodeType === 3) {
                    var s = ch.nodeValue;
                    re = /\S+\s*/g; last = 0;
                    while ((m = re.exec(s)) !== null) {
                        if (m.index > last) {
                            tokens.push({ t: 'w', text: s.slice(last, m.index), chain: chain.slice() });
                        }
                        tokens.push({ t: 'w', text: m[0], chain: chain.slice() });
                        last = m.index + m[0].length;
                    }
                    if (last < s.length) {
                        tokens.push({ t: 'w', text: s.slice(last), chain: chain.slice() });
                    }
                } else if (ch.nodeType === 1) {
                    if (ch.tagName === 'BR' || !hasText(ch)) {
                        tokens.push({ t: 'e', el: ch, chain: chain.slice() });
                    } else {
                        walk(ch, chain.concat([ch]));
                    }
                }
            }
        }
        function hasText(el) {
            return /\S/.test(el.textContent || '');
        }
        walk(leaf, []);
        return tokens;
    }

    function buildFragment(leaf, tokens, from, to) {
        var frag = leaf.cloneNode(false);
        frag.className = (frag.className ? frag.className + ' ' : '') + 'rdr-frag';
        var open = []; // [{src, el}]
        function parentEl() { return open.length ? open[open.length - 1].el : frag; }
        for (var i = from; i < to; i++) {
            var tok = tokens[i], want = tok.chain, k = 0, j, c;
            while (k < open.length && k < want.length && open[k].src === want[k]) k++;
            open.length = k;
            for (j = k; j < want.length; j++) {
                c = want[j].cloneNode(false);
                parentEl().appendChild(c);
                open.push({ src: want[j], el: c });
            }
            if (tok.t === 'w') parentEl().appendChild(document.createTextNode(tok.text));
            else parentEl().appendChild(tok.el.cloneNode(true));
        }
        return frag;
    }

    function isSplittable(leaf) {
        if (ATOMIC_TAGS[leaf.tagName]) return false;
        if (!TEXT_TAGS[leaf.tagName] && hasBlockChild(leaf)) return false;
        if (leaf.querySelector && leaf.querySelector(UNSPLITTABLE_INSIDE)) return false;
        return true;
    }

    // ------------------------------------------------------------------
    // NPE-2.3 pause rule (see NOVELFA_PAGE_ARCHITECTURE.md §17): a page
    // must never end mid-phrase. Pauses are tiered by what they close:
    //   STRONG — a complete unit closes (sentence end or independent
    //     clause/list item): . ؟ ! … ؛ (+ Latin . ? ! … ;)
    //   WEAK — a phrase closes but the sentence still depends on what
    //     follows (introductory phrase, announcement): ، : (+ Latin , :)
    // The break is the latest STRONG pause that wastes at most 3 lines
    // (the same "standard" as the tail exception); if the strong pause
    // is farther back, the latest WEAK pause after it; if there is no
    // weak pause after it, the strong pause anyway; if the page has no
    // pause at all, the fill-point break (last resort). A pause that
    // would leave a first fragment of a single line is skipped (orphan
    // guard) — the leaf then starts fresh on the next page instead.
    // ------------------------------------------------------------------
    var PAUSE_STRONG = '.؟!…؛?;';
    var PAUSE_WEAK = '،:,';
    var PAUSE_CLOSERS = '»«“”‘’\'")]}';
    var PAUSE_WASTE_STD = 3;
    // Tier of the pause a word token ends with ('strong' / 'weak' / '').
    // Trailing whitespace and trailing quote/bracket closers are stripped
    // first, so «می‌سوزد.»» counts as a sentence end and «گفت:«» as a
    // colon — Persian quotes otherwise hide the pause.
    function pauseKind(tokText) {
        var w = tokText, c;
        while (w.length && /\s/.test(w.charAt(w.length - 1))) w = w.slice(0, -1);
        while (w.length && PAUSE_CLOSERS.indexOf(w.charAt(w.length - 1)) >= 0) w = w.slice(0, -1);
        if (!w.length) return '';
        c = w.charAt(w.length - 1);
        if (PAUSE_STRONG.indexOf(c) >= 0) return 'strong';
        if (PAUSE_WEAK.indexOf(c) >= 0) return 'weak';
        return '';
    }

    // ------------------------------------------------------------------
    // Page construction.
    // ------------------------------------------------------------------
    // Build generation: incremented whenever a newer build supersedes
    // the running one (a resize mid-build). Slices of the old build
    // check their captured generation at each slice boundary and stop
    // silently — they must never call onDone or tear the document down
    // after a newer build has taken over.
    var buildSeq = 0;
    // Stage telemetry: what the device actually measured, so a
    // diagnostic screenshot settles "transient vs permanently broken"
    // instead of another round of guessing. stageDbg() returns a short
    // string with no '|' (the native dialog splits on it); the native
    // side reads it via window.__rdrStageDbg().
    var stageRefused = '', stageResizes = 0, stageLast = '', stagePolls = 0, stageCollapse = '';
    var stageSrcW = '', stageSrcH = '';
    function stageNote() {
        stageLast = stageW() + 'x' + stageH() + ' (' + stageSrcW + '/' + stageSrcH + ')';
    }
    function stageDbg() {
        var d = 'refused ' + (stageRefused || '-') + ', resizes ' + stageResizes + ', last ' + (stageLast || '-') + ', polls ' + stagePolls;
        if (stageCollapse) d += ', collapse ' + stageCollapse;
        return d;
    }
    window.__rdrStageDbg = stageDbg;
    // Collapsed-stage wait, v2: when a build is refused because the
    // stage is implausibly small, DO NOT depend on a resize event to
    // heal it — on the reporting phone the stage stayed insane for the
    // whole 3s with no healing resize (the resize fired before the
    // listener attached, or the WebView grew without one). Poll the
    // stage every 250ms and restart the build the moment it is sane,
    // whatever woke it up; the resize handler stays as the fast path.
    // If the stage never becomes sane within 6s, tear down with the
    // measured values in the error so the diagnostic names the actual
    // numbers instead of a bare guess. Cleared the moment a real
    // build starts.
    var stageWaitTimer = 0, stageWaitDeadline = 0;
    function clearStageWait() {
        if (stageWaitTimer) { clearTimeout(stageWaitTimer); stageWaitTimer = 0; }
        stageWaitDeadline = 0;
    }
    function stageWaitTick() {
        stageWaitTimer = 0;
        if (tornDown || !building || ready) return;
        stagePolls++;
        var Wpx = stageW(), Hpx = stageH();
        stageNote();
        if (Wpx >= 50 && Hpx >= 120) {
            // Healed without a resize event: restart exactly like the
            // resize handler does (abort the waiting build first).
            buildSeq++;
            building = false;
            window.__rdrPagerBuilding = false;
            clearStageWait();
            paginate();
            return;
        }
        if (Date.now() >= stageWaitDeadline) {
            teardown(new Error('stage never reached usable size (last ' + stageLast + ', resizes ' + stageResizes + ')'));
            return;
        }
        stageWaitTimer = setTimeout(stageWaitTick, 250);
    }
    function armStageWait() {
        if (stageWaitTimer) return;
        stageWaitDeadline = Date.now() + 6000;
        stageWaitTimer = setTimeout(stageWaitTick, 250);
    }
    function newPageEl() {
        var p = document.createElement('div');
        p.className = 'rdr-page';
        return p;
    }

    function physLeft(i, count, w) {
        return rtl ? (count - 1 - i) * w : i * w;
    }

    // The stage (.rdr-chap) must exactly fill the viewport. If its CSS
    // fails on an old WebView (e.g. no `inset` support -> shrink-wrapped
    // stage), chap.clientWidth/Height are garbage (max-content width,
    // full-chapter height) and every page lands off-screen: a completely
    // blank reader. The window size is the ground truth in that case.
    function stageW() {
        var w = chap ? chap.clientWidth : 0;
        var iw = window.innerWidth || 0;
        if (iw && (!w || Math.abs(w - iw) > 2)) { stageSrcW = 'win'; return iw; }
        if (w || iw) { stageSrcW = w ? 'chap' : 'win'; return w || iw; }
        // Both window and stage read 0 (a WebView whose window object
        // lags its layout): the document element's client size is the
        // same viewport by another measurement — use it rather than
        // refusing a build on a stage that is really there.
        var dw = document.documentElement ? document.documentElement.clientWidth : 0;
        stageSrcW = dw ? 'doc' : 'none';
        return dw;
    }
    function stageH() {
        var h = chap ? chap.clientHeight : 0;
        var ih = window.innerHeight || 0;
        if (ih && (!h || Math.abs(h - ih) > 2)) { stageSrcH = 'win'; return ih; }
        if (h || ih) { stageSrcH = h ? 'chap' : 'win'; return h || ih; }
        var dh = document.documentElement ? document.documentElement.clientHeight : 0;
        stageSrcH = dh ? 'doc' : 'none';
        return dh;
    }

    // onDone(earlyRestored) runs when the build finishes. progressive
    // is true for the FIRST build of a document (pages appear as they
    // are built); a repagination rebuilds for a new size/font, and
    // showing half-built pages there would flicker and then jump back
    // to the restored page — so repaginations keep the strip hidden
    // until the build finishes, exactly like the old synchronous build.
    function buildPages(onDone, progressive) {
        var myGen = buildSeq;
        var Wpx = stageW(), Hpx = stageH();
        // Collapsed-stage guard: a stage only a few dozen px tall (or
        // narrow) cannot be a real reader viewport — it is the WebView
        // still settling (bars animating in, first layout). Building
        // on it packs one token per page (contentH below one line
        // height) into a thousand-page strip that then takes minutes
        // to grind through, while the native side reports the growing
        // garbage count as real pages. Refuse the build instead: the
        // resize handler restarts it once the stage is sane, and the
        // wait timer above bounds the wait. Nothing is reported, no
        // pages are built, the document is not torn down.
        if (Wpx < 50 || Hpx < 120) { stageRefused = Wpx + 'x' + Hpx; stageNote(); armStageWait(); return; }

        // Pages MUST carry their final width from the start: an
        // absolutely-positioned page without a width shrink-wraps, and
        // every measurement taken inside it would be garbage.
        function mkPage() {
            var p = newPageEl();
            p.style.width = Wpx + 'px';
            p.style.height = Hpx + 'px';
            p.style.left = '0px';
            return p;
        }

        // Padding probe, appended to the stage (not the strip) so the
        // strip's existing pages are untouched if the content-height
        // guard below refuses the build.
        var padProbe = mkPage();
        padProbe.style.visibility = 'hidden';
        chap.appendChild(padProbe);
        var pcs = window.getComputedStyle(padProbe);
        var padT = parseFloat(pcs.paddingTop) || 0;
        var padB = parseFloat(pcs.paddingBottom) || 0;
        chap.removeChild(padProbe);
        var contentH = Hpx - padT - padB;
        if (contentH < 48) { stageRefused = Wpx + 'x' + Hpx + ' (contentH ' + Math.round(contentH) + ')'; stageNote(); armStageWait(); return; }
        clearStageWait();
        // Explicit px heights: the pager already sets explicit px WIDTHS
        // because a shrink-wrapped page measures garbage. Heights had
        // the same fragility in reverse: they relied on the CSS
        // containing-block chain (page 100% of strip 100% of chap
        // inset-0 of viewport), and on the reporting phone that chain
        // breaks (chapH 0, stripH 0 with a sane 632 window — reproduced
        // in Chromium by forcing chap+strip static, which yields the
        // exact same collapse geometry). Pinning every link to Hpx
        // makes the geometry independent of that chain, whatever broke
        // it; on a healthy document these equal the CSS values anyway.
        if (chap) chap.style.height = Hpx + 'px';
        if (strip) strip.style.height = Hpx + 'px';

        strip.innerHTML = '';
        pages = [];
        // Progressive display: on the first build the strip stays
        // visible from the first slice, so the reader shows real pages
        // as they are built instead of a blank "preparing" screen for
        // the whole chapter. Only the page under construction (the
        // probe) is hidden until it is finalized; finished pages are
        // revealed by finalizePage as soon as they are complete.
        strip.style.visibility = progressive ? '' : 'hidden';

        var probe = mkPage();
        // visibility:hidden (never display:none): the probe still has
        // layout, so every measurement taken inside it is identical
        // to the old hidden-strip build — only its pixels are hidden.
        probe.style.visibility = 'hidden';
        strip.appendChild(probe);

        var leaves = flatten(source, [], []);
        var cur1 = { el: probe, frags: [] };
        var li = 0;
        var splitState = null;
        var earlyRestored = false;

        function probeTop() { return probe.getBoundingClientRect().top + padT; }
        function usedH() {
            var last = probe.lastElementChild;
            if (!last) return 0;
            return last.getBoundingClientRect().bottom - probeTop();
        }
        function tagFrag(root, li, tokFrom, tokTo) {
            root.setAttribute('data-rdr-li', li);
            root.setAttribute('data-rdr-tok', tokFrom);
            root.setAttribute('data-rdr-tokend', tokTo);
        }
        function finalizePage() {
            if (cur1.frags.length) {
                pages.push(cur1);
                // The page is complete: reveal it now, not at the end
                // of the whole chapter.
                cur1.el.style.visibility = '';
            } else if (probe.parentNode === strip) {
                // Empty construction page (e.g. finalize called twice in a
                // row around a tall page): discard it — a stray .rdr-page
                // left in the strip would corrupt the page geometry.
                strip.removeChild(probe);
            }
            probe = mkPage();
            probe.style.visibility = 'hidden';
            strip.appendChild(probe);
            cur1 = { el: probe, frags: [] };
        }
        function emitTallPage(chain, leaf, li, tokFrom, tokTo) {
            // finalizePage leaves a fresh empty probe as the construction
            // page; insert the tall page BEFORE it (keeps DOM order ==
            // page order) and keep building into that same probe. (An
            // earlier version created a second probe here and orphaned
            // the first one as a stray .rdr-page in the strip.)
            finalizePage();
            var pg = mkPage();
            pg.className = 'rdr-page rdr-tall';
            var wrap = document.createElement('div');
            wrap.className = 'rdr-tallwrap';
            var frag = wrapFragment(chain, leaf.cloneNode(true));
            tagFrag(frag, li, tokFrom || 0, (tokTo === undefined ? -1 : tokTo));
            wrap.appendChild(frag);
            pg.appendChild(wrap);
            strip.insertBefore(pg, probe);
            pages.push({ el: pg, frags: [frag] });
        }

        // Try to place a whole leaf on the current page; returns true if placed.
        function tryWhole(chain, leaf, li) {
            var frag = wrapFragment(chain, leaf.cloneNode(true));
            tagFrag(frag, li, 0, -1);
            probe.appendChild(frag);
            if (usedH() <= contentH + EPS) {
                cur1.frags.push(frag);
                return true;
            }
            probe.removeChild(frag);
            return false;
        }

        // --- Splittable-leaf pagination, one fragment per step. ---
        // splitLeaf used to run its whole while loop synchronously:
        // one binary search per page-fragment, each step a forced
        // layout — for a long leaf, the whole chapter's layout work
        // in a single JS task, i.e. seconds of frozen UI on a phone,
        // during which native polls queue up and the pager looks
        // stuck. The step form below performs exactly the same
        // fragment decisions in the same order (geometry-identical
        // output); the slice driver just yields to the event loop
        // between steps.
        function startSplit(chain, leaf, li, availH) {
            var tokens = tokenize(leaf);
            // A leaf with no tokens (an empty block, a spacer div with
            // only padding) must be skipped, not split: the split loop
            // would otherwise read tokens[from] past the end and throw
            // mid-build, tearing down a healthy chapter.
            if (!tokens.length) return null;
            var lineH = 0;
            try { lineH = parseFloat(window.getComputedStyle(leaf).lineHeight) || 0; } catch (e) { }
            if (!lineH) lineH = 24;
            return {
                chain: chain, leaf: leaf, li: li, availH: availH,
                tokens: tokens, from: 0, first: true,
                fragIndex: 0, lineH: lineH
            };
        }
        // One iteration of the old splitLeaf while loop. Returns true
        // when the leaf is fully consumed.
        function stepSplit(st) {
            var tokens = st.tokens, chain = st.chain, leaf = st.leaf, li = st.li;
            var lineH = st.lineH;
            var avail = st.first ? st.availH : contentH;
            if (avail < lineH) { finalizePage(); avail = contentH; }
            var hi = tokens.length, best = st.from, trial = null;
            function measure(end) {
                if (trial) { probe.removeChild(trial); trial = null; }
                var f = buildFragment(leaf, tokens, st.from, end);
                if (st.fragIndex > 0) f.style.marginTop = '0px';
                if (end < tokens.length) f.style.marginBottom = '0px';
                var w = wrapFragment(chain, f);
                tagFrag(w, li, st.from, end);
                probe.appendChild(w);
                trial = w;
                return usedH() <= contentH + EPS;
            }
            if (measure(hi)) {
                best = hi;
            } else {
                var a = st.from, b = hi;
                while (a < b) {
                    var mid = (a + b + 1) >> 1;
                    if (measure(mid)) a = mid; else b = mid - 1;
                }
                best = a;
                if (best > st.from) measure(best); // leave the best trial in the probe
            }
            if (best === st.from) {
                if (trial) { probe.removeChild(trial); trial = null; }
                if (usedH() > 0) {
                    // Not even one token fits in THIS page's remaining
                    // space (margin collapsing can eat more room than
                    // the line-height estimate suggested) — that is
                    // normal: finish the page and retry on a fresh one
                    // before concluding the token is oversize.
                    finalizePage();
                    st.first = false;
                    return false;
                }
                // Even on an empty page one token does not fit: force
                // it onto its own tall page rather than losing it or
                // looping forever.
                var one = buildFragment(leaf, tokens, st.from, st.from + 1);
                if (st.fragIndex > 0) one.style.marginTop = '0px';
                if (st.from + 1 < tokens.length) one.style.marginBottom = '0px';
                emitTallPage(chain, one, li, st.from, st.from + 1);
                st.from += 1;
                st.fragIndex++;
                st.first = false;
                return st.from >= tokens.length;
            }
                // ---- NPE-2.3 pause rule: never end a page mid-phrase.
                // The binary search above chose `best` (the fill point).
                // Backtrack to a pause inside the fitted tokens instead:
                // latest STRONG pause if it wastes <= PAUSE_WASTE_STD
                // lines, else latest WEAK pause after it, else the strong
                // pause anyway. If there is no pause and this is the first
                // fragment on a non-empty page, the last pause on the page
                // is at the end of an earlier block: finish the page and
                // let the leaf start fresh (§17.5 fallback). Otherwise
                // keep the fill-point break (last resort).
                var chosenEnd = best;
                if (best < tokens.length) {
                    var sEnd = -1, wEnd = -1, ti, pk;
                    for (ti = best - 1; ti >= st.from; ti--) {
                        if (tokens[ti].t !== 'w') continue;
                        pk = pauseKind(tokens[ti].text);
                        if (pk === 'strong' && sEnd < 0) sEnd = ti + 1;
                        else if (pk === 'weak' && wEnd < 0) wEnd = ti + 1;
                        if (sEnd >= 0 && wEnd >= 0) break;
                    }
                    var cand = -1;
                    if (sEnd >= 0) {
                        var usedBest = usedH();
                        measure(sEnd);
                        var waste = Math.round((usedBest - usedH()) / (lineH || 24));
                        if (waste <= PAUSE_WASTE_STD) cand = sEnd;
                        else if (wEnd > sEnd) cand = wEnd;
                        else cand = sEnd;
                    } else if (wEnd >= 0) {
                        cand = wEnd;
                    }
                    if (cand >= 0 && st.fragIndex === 0) {
                        // Orphan guard: a first fragment of a single line
                        // is not a break (approximation: fragment height
                        // vs 1.5 line heights — leaf padding can blur it,
                        // but the guard only ever skips a break, never
                        // creates one, so a miss is harmless).
                        if (cand !== best) measure(cand);
                        var fh = trial ? trial.getBoundingClientRect().height : 0;
                        if (fh <= (lineH || 24) * 1.5 + EPS) cand = -1;
                    }
                    if (cand >= 0) {
                        chosenEnd = cand;
                    } else if (st.fragIndex === 0 && cur1.frags.length > 0) {
                        if (trial) { probe.removeChild(trial); trial = null; }
                        finalizePage();
                        st.first = false;
                        return false;
                    } else {
                        chosenEnd = best;
                    }
                    // The trial in the probe must be exactly the chosen
                    // fragment (measure() swaps the trial and re-tags it).
                    measure(chosenEnd);
                }
            // The trial in the probe is exactly the chosen fragment.
            cur1.frags.push(trial);
            trial = null;
            st.from = chosenEnd;
            st.fragIndex++;
            st.first = false;
            if (st.from < tokens.length) finalizePage();
            return st.from >= tokens.length;
        }

        // One unit of leaf work. Returns true when every leaf is done.
        function stepWork() {
            if (splitState) {
                if (stepSplit(splitState)) { splitState = null; li++; }
                return splitState === null && li >= leaves.length;
            }
            if (li >= leaves.length) return true;
            var chain = leaves[li].chain, leaf = leaves[li].leaf;
            if (tryWhole(chain, leaf, li)) { li++; return li >= leaves.length; }
            var avail = contentH - usedH();
            var lineH = 0;
            try { lineH = parseFloat(window.getComputedStyle(leaf).lineHeight) || 0; } catch (e) { }
            if (isSplittable(leaf) && (cur1.frags.length === 0 || avail >= (lineH || 24))) {
                splitState = startSplit(chain, leaf, li, avail);
                if (!splitState) { li++; return li >= leaves.length; }
                return false;
            } else if (cur1.frags.length) {
                finalizePage();
                if (!tryWhole(chain, leaf, li)) {
                    if (isSplittable(leaf)) {
                        splitState = startSplit(chain, leaf, li, contentH);
                        if (!splitState) { li++; return li >= leaves.length; }
                        return false;
                    } else emitTallPage(chain, leaf, li);
                }
                li++;
                return li >= leaves.length;
            } else {
                emitTallPage(chain, leaf, li);
                li++;
                return li >= leaves.length;
            }
        }

        function refreshBuiltGeometry() {
            var i;
            for (i = 0; i < pages.length; i++) {
                pages[i].el.style.left = physLeft(i, pages.length, Wpx) + 'px';
                pages[i].el.style.width = Wpx + 'px';
            }
            strip.style.width = (pages.length * Wpx) + 'px';
            // Keep the page the user is looking at in view as the
            // strip grows (RTL: a page's offset depends on the total
            // count, so it shifts with every appended page).
            if (pages.length) show(cur, 0);
        }

        // Has the pager built far enough that a queued text-point
        // restore (li:tok) can land on its final page? True once a
        // built fragment starts strictly after the target while an
        // earlier built fragment starts at or before it: the fragment
        // covering the target is then built, and its page is already
        // finalized (a page only ever gains fragments before it is
        // finalized, never after).
        function builtCoversFrag(tli, ttok) {
            var seenAt = false, seenAfter = false, i, j, f, fli, ftok;
            function scan(frags) {
                for (j = 0; j < frags.length; j++) {
                    f = frags[j];
                    fli = parseInt(f.getAttribute('data-rdr-li'), 10) || 0;
                    ftok = parseInt(f.getAttribute('data-rdr-tok'), 10) || 0;
                    if (fli < tli || (fli === tli && ftok <= ttok)) seenAt = true;
                    else seenAfter = true;
                    if (seenAt && seenAfter) return true;
                }
                return false;
            }
            for (i = 0; i < pages.length; i++) {
                if (scan(pages[i].frags)) return true;
            }
            if (scan(cur1.frags)) return true;
            return false;
        }
"""
    // NOTE: the closing quotes above stay flush-left on purpose — this
    // raw string has no trimIndent, so indenting them would inject
    // spaces into the script. PAGER_JS is split in two because a
    // single const string over 65535 bytes breaks the Kotlin backend
    // (ByteVector.putUTF8); keep each half well under that limit.
    private const val PAGER_JS_B = """
        function maybeEarlyRestore() {
            if (pendingFrag) {
                var pp = String(pendingFrag).split(':');
                var pli = parseInt(pp[0], 10), ptok = parseInt(pp[1], 10);
                if (!isNaN(pli) && !isNaN(ptok) && builtCoversFrag(pli, ptok)) {
                    pendingFrag = null;
                    earlyRestored = true;
                    show(pageForAnchor({ li: pli, tok: ptok }), 0);
                }
            } else if (pendingAnchor) {
                if (findAnchor(pendingAnchor)) {
                    var id = pendingAnchor;
                    pendingAnchor = null;
                    earlyRestored = true;
                    goToAnchorNow(id);
                }
            }
        }

        function finishBuild() {
            finalizePage();
            // Drop the trailing empty construction page finalizePage created.
            if (probe.parentNode === strip && !probe.childNodes.length) {
                strip.removeChild(probe);
            }
            if (!pages.length) {
                var only = newPageEl();
                strip.appendChild(only);
                pages.push({ el: only, frags: [] });
            }
            // Geometry: explicit px positions, direction-aware.
            var i;
            for (i = 0; i < pages.length; i++) {
                pages[i].el.style.left = physLeft(i, pages.length, Wpx) + 'px';
                pages[i].el.style.width = Wpx + 'px';
            }
            strip.style.width = (pages.length * Wpx) + 'px';
            strip.style.visibility = '';
            onDone(earlyRestored);
        }

        // Time-sliced driver: at most ~30ms of layout work per slice,
        // then yield so the page stays responsive (scrolling, taps,
        // the native "preparing" poll) while a long chapter builds.
        function runSlice() {
            if (myGen !== buildSeq) return;
            var t0 = Date.now(), done = false;
            try {
                while (!done && Date.now() - t0 < 30) done = stepWork();
            } catch (e) {
                teardown(e);
                return;
            }
            if (done) {
                finishBuild();
                return;
            }
            if (progressive) {
                refreshBuiltGeometry();
                maybeEarlyRestore();
            }
            setTimeout(runSlice, 0);
        }
        runSlice();
    }

    // ------------------------------------------------------------------
    // Navigation.
    // ------------------------------------------------------------------
    function report() {
        try {
            // Dedicated page-report channel (see ScrollBridge):
            // never onScroll. onScroll carries real scroll geometry,
            // and a torn document's scroll geometry (screens tall)
            // used to masquerade as page numbers in the native pill
            // once the native torn flag was missed.
            // The total is final-only: during a progressive build
            // pages.length is still growing (refreshBuiltGeometry
            // shows each slice as it finalizes), so a report sent
            // mid-build would hand the pill a climbing total — the
            // count looking like it cannot identify the chapter.
            // While building, send total 0: the native side drops
            // it and keeps the "preparing" pill until onBuilt
            // shows the finished strip and reports the true total.
            if (window.Android && Android.onPagerReport) {
                Android.onPagerReport(cur + 1, building ? 0 : pages.length);
            }
        } catch (e) { }
    }

    // Turn + jump animation, driven per frame (not the CSS
    // transition): a transition can only slide the strip flat,
    // while a turn should swing in 3D. anim: 0 = instant
    // (restore, repagination, load), 1 = turn (swing), 2 = jump
    // (straight glide, no swing — a far jump must not wobble).
    // curTx tracks the strip's live position so a turn started
    // mid-animation retargets smoothly instead of snapping back.
    var turnAnim = 0;
    var dragRaf = 0;            // pending coalesced drag write
    var curTx = 0;
    function show(i, anim) {
        if (!pages.length) return;
        cur = Math.max(0, Math.min(i, pages.length - 1));
        var tx = -physLeft(cur, pages.length, stageW());
        if (turnAnim) { cancelAnimationFrame(turnAnim); turnAnim = 0; }
        // A coalesced drag write must not land after show() has
        // taken over the transform (one-frame snap back).
        if (dragRaf) { cancelAnimationFrame(dragRaf); dragRaf = 0; }
        // Window the strip: only the current page and its two
        // neighbours on each side stay visible. The strip is one
        // chapter-wide layer (50+ pages); with every page painted,
        // each turn frame re-rasterised far-off pages on weak GPUs
        // — the repeated horizontal-mode lag (phone report
        // 2026-12-14). visibility:hidden keeps layout/geometry
        // (anchors, hit tests on the visible page) untouched.
        for (var wi = 0; wi < pages.length; wi++) {
            var wv = Math.abs(wi - cur) <= 1 ? '' : 'hidden';
            if (pages[wi].el.style.visibility !== wv) {
                pages[wi].el.style.visibility = wv;
            }
        }
        if (anim === 0) {
            strip.classList.add('rdr-notrans');
            strip.style.transform = 'translate3d(' + tx + 'px,0,0)';
            curTx = tx;
            // Force reflow so the no-transition jump applies before the
            // class is removed again.
            void strip.offsetWidth;
            strip.classList.remove('rdr-notrans');
        } else {
            var from = curTx;
            var dur = anim === 1 ? Math.max(120, Math.min(TURN_MS, Math.abs(tx - from) / Math.max(1, stageW()) * TURN_MS)) : JUMP_MS;
            var dir = tx >= from ? 1 : -1;
            var t0 = performance.now();
            lockUntil = Date.now() + dur;
            // Transitions off during the frames, or the CSS
            // transition would fight every frame set.
            strip.classList.add('rdr-notrans');
            var step = function (now) {
                var t = Math.min(1, (now - t0) / dur);
                var e;
                if (anim === 1) e = 1 - Math.pow(1 - t, 3);
                else e = t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
                curTx = from + (tx - from) * e;
                // Flat slide only: the old rotateY swing under
                // perspective forced the chapter-wide strip layer
                // to re-rasterise every frame on weak GPUs — the
                // returned horizontal-mode lag (2026-12-16).
                strip.style.transform = 'translate3d(' + curTx + 'px,0,0)';
                if (t < 1) {
                    turnAnim = requestAnimationFrame(step);
                } else {
                    turnAnim = 0;
                    curTx = tx;
                    strip.style.transform = 'translate3d(' + tx + 'px,0,0)';
                    strip.classList.remove('rdr-notrans');
                }
            };
            turnAnim = requestAnimationFrame(step);
        }
        report();
    }

    function currentAnchor() {
        if (!pages.length || !pages[cur].frags.length) return { li: 0, tok: 0 };
        var f = pages[cur].frags[0];
        return {
            li: parseInt(f.getAttribute('data-rdr-li'), 10) || 0,
            tok: parseInt(f.getAttribute('data-rdr-tok'), 10) || 0
        };
    }

    function pageForAnchor(a) {
        var best = 0, i, j;
        for (i = 0; i < pages.length; i++) {
            for (j = 0; j < pages[i].frags.length; j++) {
                var f = pages[i].frags[j];
                var li = parseInt(f.getAttribute('data-rdr-li'), 10) || 0;
                var tok = parseInt(f.getAttribute('data-rdr-tok'), 10) || 0;
                if (li < a.li || (li === a.li && tok <= a.tok)) best = i;
                else return best;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------
    // (Re)pagination with anchor restore + a catastrophic-failure escape
    // hatch: if anything throws (or the stage measures zero), TEAR DOWN
    // to a normal flowing document — the pristine source children move
    // back into .rdr-chap, the strip is dropped, and the rdr-paged class
    // is removed so every paged CSS rule stops applying. Whatever goes
    // wrong on a given device, the chapter stays readable as a scrolling
    // page instead of a blank screen.
    // ------------------------------------------------------------------
    var tornDown = false;
    function teardown(err) {
        if (tornDown) return;
        tornDown = true;
        window.__rdrPagerError = String(err && err.message || err || 'teardown');
        window.__rdrPagerFailed = true;
        try { if (window.Android && Android.onPagerError) Android.onPagerError(window.__rdrPagerError); } catch (e) { }
        try {
            if (strip && strip.parentNode) strip.parentNode.removeChild(strip);
            if (source && chap) {
                while (source.firstChild) chap.appendChild(source.firstChild);
                if (source.parentNode) source.parentNode.removeChild(source);
            }
            if (document.documentElement) document.documentElement.classList.remove('rdr-paged');
            // The explicit px height from buildPages must not stick to
            // the restored flow chapter (it would freeze it at one
            // viewport height instead of flowing naturally).
            if (chap) chap.style.height = '';
            // Let in-book '#frag' taps fall back to native fragment
            // scrolling in the restored flow document.
            window.rdrGoToAnchor = undefined;
        } catch (e) { }
        pages = [];
        building = false;
        window.__rdrPagerBuilding = false;
        ready = false;
    }

    function paginate() {
        if (!chap || building || tornDown) return;
        var anchor = ready ? currentAnchor() : { li: 0, tok: 0 };
        var progressive = !ready;
        building = true;
        window.__rdrPagerBuilding = true;
        // New generation: any slices still queued from a superseded
        // build die on their generation check instead of finishing
        // into (or tearing down) this document.
        buildSeq++;
        lastW = stageW(); lastH = stageH();
        // Remember the build size so the completion can rebuild once
        // for the current size instead of leaving pages built for a
        // stale viewport (a resize mid-build restarts the build
        // outright via the resize handler below; this is the belt
        // to its braces for changes that arrive between slices).
        var buildW = stageW(), buildH = stageH();
        var buildRetried = false;
        function onBuilt(earlyRestored) {
            try {
                if (stageW() <= 0 || stageH() <= 0) throw new Error('zero-size stage');
                if (!pages.length && source && source.childNodes.length) {
                    throw new Error('no pages from non-empty source');
                }
                if (pages.length && stageH() > 0) {
                    // A collapsed stage (old WebView dropping the stage
                    // offsets) can leave JS geometry "valid" while the pages
                    // render a few px tall: garbage that throws nothing.
                    // A transient stage glitch must not kill the chapter
                    // outright: rebuild once with fresh geometry, and
                    // only tear down if it repeats.
                    // The collapse error carries the whole geometry
                    // chain, because CSS theory says it cannot happen
                    // with the shipped stylesheet: the next diagnostic
                    // must name the broken link (page? strip? chap?
                    // window?) instead of another round of guessing.
                    var pr = pages[0].el.getBoundingClientRect();
                    if (pr && pr.height < stageH() * 0.5) {
                        stageCollapse = 'pageH ' + Math.round(pr.height) +
                            ', pageOff ' + pages[0].el.offsetHeight +
                            ', stripH ' + (strip ? strip.clientHeight : -1) +
                            ', chapH ' + (chap ? chap.clientHeight : -1) +
                            ', winH ' + (window.innerHeight || 0) +
                            ', stageH ' + stageH();
                        throw new Error('page height collapse (' + stageCollapse + ')');
                    }
                }
                window.__rdrPagerError = null;
            } catch (e) {
                // Zero-size stage at completion is the same family: the
                // build measured a sane stage while slicing, but the
                // window reads zero now (a resize racing the debounced
                // abort, a detached WebView finishing a build). Tearing
                // down on a transient zero is wrong: rebuild once, and
                // let the stage guard refuse (then wait, then tear
                // down honestly) if the stage is really gone.
                var emsg = String(e && e.message || e);
                if ((emsg === 'page height collapse' || emsg === 'zero-size stage') && !buildRetried) {
                    buildRetried = true;
                    buildPages(onBuilt, false);
                    return;
                }
                teardown(e);
                return;
            }
                building = false;
                window.__rdrPagerBuilding = false;
                ready = true;
                window.__rdrPagerReady = true;
                if (earlyRestored) {
                    // The restore already landed on its final page
                    // during the build; just refresh the transform for
                    // the final page count, never jump back to page 0.
                    show(cur, 0);
                } else if (pendingAnchor) {
                    var pa = pendingAnchor;
                    pendingAnchor = null;
                    pendingLast = false;
                    if (!goToAnchorNow(pa)) show(pageForAnchor(anchor), 0);
                } else if (pendingLast) {
                    pendingAnchor = null;
                    pendingLast = false;
                    show(pages.length - 1, 0);
                } else if (pendingFrag) {
                    // Queued text-point restore (native, e.g. reopen or a
                    // settings reload): an explicit link/last-page jump above
                    // wins over it, and it is consumed here so no later
                    // repagination re-applies it.
                    var pf = pendingFrag;
                    pendingFrag = null;
                    var pp = String(pf).split(':');
                    var pli = parseInt(pp[0], 10), ptok = parseInt(pp[1], 10);
                    if (!isNaN(pli) && !isNaN(ptok)) show(pageForAnchor({ li: pli, tok: ptok }), 0);
                    else show(pageForAnchor(anchor), 0);
                } else {
                    show(pageForAnchor(anchor), 0);
                }
            watchLateImages();
            // After the watch: backdrops must never be watched as late
            // images (they load from cache and would only cause extra
            // repagination cycles), so marking runs last — and
            // centering runs right after it, so image pages (already
            // centered by CSS) are skipped via their fresh class.
            markImagePages();
            centerShortPages();
            // Re-apply search/highlight marks (rebuilds drop them).
            try{if(window.__rdrAfterBuild)window.__rdrAfterBuild();}catch(e){}
            if (Math.abs(stageW() - buildW) >= 2 || Math.abs(stageH() - buildH) >= 2) {
                scheduleRepaginate();
            }
        }
        try {
            if (window.__rdrPagerTestFail) throw new Error('test-forced failure');
            buildPages(onBuilt, progressive);
        } catch (e) {
            teardown(e);
            return;
        }
        // NOTE: building stays true until the sliced build completes
        // (the callback above); the old code set building=false here,
        // which was only correct because buildPages was synchronous.
    }

    // Full-bleed image pages: a page whose only visual content is one
    // image (possibly wrapped once in a div/figure/p, or an SVG) gets
    // .rdr-imgpage (see pagedCss): padding drops, the image fills the
    // content box, and a blurred cover copy of the same image is laid
    // behind it so the aspect-mismatch remainder is ambience, not
    // black bars. Book-markup vertical centering (flex wrappers,
    // full-height SVGs) is neutralized by the CSS forcing the wrapper
    // to full height with no margins. Tall (scrolling) pages are left
    // alone, and text pages with inline pictures are never marked:
    // the rule requires exactly one visual element. Runs after every
    // build (including repaginations); the next rebuild wipes the
    // strip, so backdrops can never be measured as content.
    function singleVisual(el) {
        var n = el, depth = 0;
        while (n && depth < 4) {
            if (n.nodeType === 1 && (n.tagName === 'IMG' || n.tagName === 'SVG')) return n;
            var kids = [], i, c;
            for (i = 0; i < n.childNodes.length; i++) {
                c = n.childNodes[i];
                if (c.nodeType === 1) kids.push(c);
                else if (c.nodeType === 3 && /\S/.test(c.nodeValue)) return null;
            }
            if (kids.length !== 1) return null;
            n = kids[0];
            depth++;
        }
        return null;
    }
    function markImagePages() {
        var i, pg, vis, bg, clone, j, ch, kids;
        for (i = 0; i < pages.length; i++) {
            pg = pages[i].el;
            if (pg.className.indexOf('rdr-tall') >= 0) continue;
            kids = [];
            for (j = 0; j < pg.childNodes.length; j++) {
                ch = pg.childNodes[j];
                if (ch.nodeType === 1) kids.push(ch);
            }
            if (kids.length !== 1) continue;
            vis = singleVisual(kids[0]);
            if (!vis) continue;
            pg.classList.add('rdr-imgpage');
            bg = document.createElement('div');
            bg.className = 'rdr-imgbg';
            clone = vis.cloneNode(true);
            if (clone.tagName === 'SVG') {
                try { clone.setAttribute('preserveAspectRatio', 'xMidYMid slice'); } catch (e) { }
            }
            bg.appendChild(clone);
            pg.insertBefore(bg, pg.firstChild);
        }
    }

    // Vertical centering for SHORT text pages, paged mode only
    // (this script ships only in paged documents, so vertical
    // mode is untouched). Pagination packs blocks from the top,
    // so a short page hugs the top with the remainder empty
    // below; this pass shifts its content down by half the
    // empty space, so top/bottom gaps are equal. Full pages
    // are untouched (empty space ~0, shift ~0). The shift is
    // extra padding-top, NOT flex: flex would re-lay blocks
    // out and change the measured geometry, while padding only
    // translates it down — nothing can overflow. Tall pages
    // (content exceeds the page) and image pages (CSS already
    // centers them) are skipped. Runs once per build on fresh
    // page elements, so a stale shift never accumulates.
    function centerShortPages() {
        var i, pg, el, first, last, pr, fr, lr, visH, shift, padT;
        for (i = 0; i < pages.length; i++) {
            pg = pages[i];
            if (!pg || !pg.el) continue;
            el = pg.el;
            if (el.className.indexOf('rdr-tall') >= 0) continue;
            if (el.className.indexOf('rdr-imgpage') >= 0) continue;
            first = el.firstElementChild;
            last = el.lastElementChild;
            if (!first || !last) continue;
            pr = el.getBoundingClientRect();
            fr = first.getBoundingClientRect();
            lr = last.getBoundingClientRect();
            if (!pr || !fr || !lr || pr.height <= 0) continue;
            visH = lr.bottom - fr.top;
            if (visH <= 0 || visH >= pr.height) continue;
            shift = (pr.height - visH) / 2 - (fr.top - pr.top);
            if (shift <= 1) continue;
            try { padT = parseFloat(window.getComputedStyle(el).paddingTop) || 0; } catch (e) { padT = 16; }
            el.style.paddingTop = (padT + shift) + 'px';
        }
    }

    function scheduleRepaginate() {
        if (!ready || building) return;
        if (repagTimer) clearTimeout(repagTimer);
        repagTimer = setTimeout(function () {
            repagTimer = 0;
            paginate();
        }, 120);
    }

    // Images cloned into pages load independently of the (already loaded)
    // source images; if one arrives late and changes a page's layout, the
    // heights measured earlier may be stale — rebuild (bounded).
    function watchLateImages() {
        if (autoRepag >= MAX_AUTO_REPAGINATE) return;
        var imgs = strip.querySelectorAll('img'), i, pending = false;
        for (i = 0; i < imgs.length; i++) {
            if (!imgs[i].complete) {
                pending = true;
                imgs[i].addEventListener('load', onLateSettle);
                imgs[i].addEventListener('error', onLateSettle);
            }
        }
        function onLateSettle() {
            if (autoRepag >= MAX_AUTO_REPAGINATE) return;
            autoRepag++;
            scheduleRepaginate();
        }
        return pending;
    }

    // ------------------------------------------------------------------
    // Public API (same names/contract as the multicol version).
    // ------------------------------------------------------------------
    window.rdrTurn = function (d) {
        try {
            // Torn down beats busy: a torn pager is NEVER going to
            // become ready, and answering 'busy' made native code
            // retry it, reload it, and then go silent (the "no turn
            // at all" symptom). 'torn' lets native fall back to
            // scrolling the restored flow document instead.
            if (tornDown) return 'torn';
            if (building) {
                // Progressive build: pages already built are real and
                // turnable; only a turn past the built frontier waits
                // (native retries it while building, as before). A
                // hidden-strip (repagination) build is not turnable:
                // its pages are not on screen, and a turn there would
                // just be overridden by the completion restore.
                if (!pages.length) return 'busy';
                if (strip && strip.style.visibility === 'hidden') return 'busy';
                var nb = cur + d;
                if (nb < 0) return 'start';
                if (nb >= pages.length) return 'busy';
                show(nb, 1);
                return 'page';
            }
            if (!ready) return 'busy';
            var n = cur + d;
            if (n < 0) return 'start';
            if (n >= pages.length) return 'end';
            show(n, 1);
            return 'page';
        } catch (e) { return 'page'; }
    };
    window.rdrLast = function () {
        try {
            if (!ready) { pendingLast = true; return 'ok'; }
            show(pages.length - 1, 0);
            return 'ok';
        } catch (e) { return 'no'; }
    };
    window.rdrGoToPage = function (i) {
        if (building) {
            if (i < 0 || i >= pages.length) return -1;
            show(i, 2);
            return cur;
        }
        if (!ready) return -1;
        show(i, 2);
        return cur;
    };
    // Bookmark landing: turn to the page the fraction names
    // (0-based, of the FINAL page total). While the pager is
    // still building, pages.length is partial — resolving the
    // fraction against it now would land on the wrong page —
    // so the request is queued in __rdrPendingBookmark and
    // __rdrAfterBuild runs it once the build finishes (the
    // same pattern as rdrGoToQuote's __rdrPendingQuote).
    window.rdrGoToBookmark = function (f) {
        try {
            if (!ready || building) { window.__rdrPendingBookmark = f; return 'queued'; }
            var c = pages.length;
            if (c <= 0) { window.__rdrPendingBookmark = f; return 'queued'; }
            var i = Math.min(c - 1, Math.floor(f * c));
            if (i < 0) i = 0;
            show(i, 2);
            return cur;
        } catch (e) { return 'no'; }
    };
    // In-book link navigation: jump to the page containing the element
    // with the given id (or <a name>). Pre-ready calls are queued and
    // applied when the build finishes (cross-chapter link landings).
    function findAnchor(id) {
        var i, j, all, el;
        for (i = 0; i < pages.length; i++) {
            all = pages[i].el.getElementsByTagName('*');
            for (j = 0; j < all.length; j++) {
                el = all[j];
                if (el.id === id) return { page: i, el: el };
                if (el.tagName === 'A' && el.getAttribute('name') === id) return { page: i, el: el };
            }
        }
        return null;
    }
    function goToAnchorNow(id) {
        var hit = findAnchor(id);
        if (!hit) return false;
        show(hit.page, 2);
        // Target inside an internally-scrolling tall page: scroll the
        // wrap so the target is visible.
        var n = hit.el, wrap = null;
        while (n && n !== strip) {
            if (n.className && (' ' + n.className + ' ').indexOf(' rdr-tallwrap ') >= 0) { wrap = n; break; }
            n = n.parentNode;
        }
        if (wrap) {
            try {
                var dy = hit.el.getBoundingClientRect().top - wrap.getBoundingClientRect().top;
                wrap.scrollTop += dy - 8;
            } catch (e) { }
        }
        return true;
    }
    window.rdrGoToAnchor = function (id) {
        try {
            if (!id) return false;
            if (!ready || building) { pendingAnchor = String(id); return false; }
            return goToAnchorNow(String(id));
        } catch (e) { return false; }
    };
    window.rdrPageCount = function () { return pages.length; };
    window.rdrCurrentPage = function () { return cur; };
    // Readiness, distinct from rdrTurn's 'busy': native code must NOT
    // reload a chapter that is merely still building (a slow chapter
    // with late images can stay building past the turn-retry window),
    // and the UI wants a "preparing" state instead of a blank pill.
    // 'ready' | 'building' | 'torn' — never 'busy' (that conflates
    // building with the short animation lock).
    window.rdrPagerState = function () {
        try {
            if (tornDown) return 'torn';
            if (!ready || building) return 'building';
            return 'ready';
        } catch (e) { return 'building'; }
    };
    // Text-point anchor of the current page, in the same li:tok units
    // repagination already restores within a session (currentAnchor /
    // pageForAnchor): the first fragment of the current page. Native
    // code persists it per chapter, so reopening a book (or reloading
    // the same chapter after a settings change) lands on the same
    // text point instead of the chapter start — the ReadEra XPath
    // idea, in the pager's own coordinates. Stable across
    // repagination because tokenization does not depend on layout.
    window.rdrCurrentAnchor = function () {
        try {
            if (!ready || !pages.length) return '';
            var a = currentAnchor();
            return a.li + ':' + a.tok;
        } catch (e) { return ''; }
    };
    window.rdrGoToAnchorFrag = function (s) {
        try {
            if (!s) return false;
            var parts = String(s).split(':');
            var li = parseInt(parts[0], 10), tok = parseInt(parts[1], 10);
            if (isNaN(li) || isNaN(tok)) return false;
            // Not ready yet (the usual case at onPageFinished, when
            // the pager is still waiting for fonts/images): queue it
            // for paginate() instead of dropping it or jumping to a
            // half-built strip.
            if (!ready || building) { pendingFrag = String(s); return true; }
            show(pageForAnchor({ li: li, tok: tok }), 0);
            return true;
        } catch (e) { return false; }
    };
    window.rdrPaginate = function () { scheduleRepaginate(); };

    // Tap zones (paged mode): tapping the outer quarters of the page
    // turns it — the bottom-bar chapter buttons are hidden in paged
    // mode, so this (plus swipe/drag) is how pages turn. The middle
    // half does nothing, so ordinary text taps never turn a page.
    // Links are excluded: LINK_JS (capture phase) owns them, and this
    // bubble-phase handler returns early for any tap inside an <a>.
    // At a chapter edge rdrTurn answers 'end'/'start'; those go to
    // native code via Android.onPageEdge so the chapter advances
    // exactly like a swipe turn does. A 'busy' answer (pagination
    // still building, or mid-animation) is retried like native
    // turnPage does instead of being dropped.
    var suppressClickUntil = 0;
    document.addEventListener('click', function (e) {
        if (Date.now() < suppressClickUntil) return;
        var t = e.target;
        if (t && t.nodeType !== 1) t = t.parentElement;
        if (t && t.closest && t.closest('a[href]')) return;
        var w = window.innerWidth || 0;
        if (!w) return;
        var x = e.clientX || 0;
        var fw = rtl ? (x < w * 0.25) : (x > w * 0.75);
        var bk = rtl ? (x > w * 0.75) : (x < w * 0.25);
        if (!fw && !bk) return;
        var d = fw ? 1 : -1;
        (function tryTurn(n) {
            var r = null;
            try { r = window.rdrTurn(d); } catch (err) {
                // rdrTurn missing: the live page was built without the
                // pager. Same native recovery as a stuck pager below.
                try { if (window.Android && Android.onPagerStuck) Android.onPagerStuck(); } catch (e2) { }
                return;
            }
            if (r === 'busy' && (n < 10 || (window.__rdrPagerBuilding && n < 30))) {
                setTimeout(function () { tryTurn(n + 1); }, 300);
            } else if (r === 'busy' && window.__rdrPagerBuilding) {
                // Still building after ~9s: drop this tap, never reload
                // a building pager — it may still become ready, and the
                // user can tap again. Only a non-building 'busy' goes
                // to native recovery.
            } else if (r === 'busy') {
                // Pagination never became ready (torn down): retries
                // alone can never turn it — hand it to native recovery.
                try { if (window.Android && Android.onPagerStuck) Android.onPagerStuck(); } catch (err) { }
            } else if (r === 'end') {
                try { if (window.Android && Android.onPageEdge) Android.onPageEdge(1); } catch (err) { }
            } else if (r === 'start') {
                try { if (window.Android && Android.onPageEdge) Android.onPageEdge(-1); } catch (err) { }
            }
        })(0);
    });

    // Finger-follow drag (Aster 2026-12-16: horizontal slide delay).
    // The page used to stay frozen during the whole gesture — native
    // fling fired only on release, drag-turn only past 140px — then
    // animated the full width from zero. Now the strip tracks the
    // finger 1:1 once the gesture locks horizontal, and release
    // animates only the remaining distance (show() starts from
    // curTx). Vertical-first gestures never lock, so tall-page
    // scrolling and text selection are untouched.
    var drag = null;
    document.addEventListener('touchstart', function (e) {
        if (!ready || building || !pages.length || e.touches.length !== 1) { drag = null; return; }
        var t = e.touches[0];
        drag = { x0: t.clientX, y0: t.clientY, baseTx: curTx, locked: false,
                 lastX: t.clientX, lastT: performance.now(), vx: 0 };
    }, { passive: true });
    document.addEventListener('touchmove', function (e) {
        if (!drag || e.touches.length !== 1) return;
        var t = e.touches[0];
        var dx = t.clientX - drag.x0, dy = t.clientY - drag.y0;
        if (!drag.locked) {
            if (Math.abs(dy) > Math.abs(dx) * 1.5 && Math.abs(dy) > 10) { drag = null; return; }
            if (Math.abs(dx) <= 10 || Math.abs(dx) <= Math.abs(dy) * 1.5) return;
            drag.locked = true;
            if (turnAnim) { cancelAnimationFrame(turnAnim); turnAnim = 0; }
            drag.baseTx = curTx;
            strip.classList.add('rdr-notrans');
            // Neighbours must be painted while dragging.
            for (var wi = 0; wi < pages.length; wi++) {
                var wv = Math.abs(wi - cur) <= 1 ? '' : 'hidden';
                if (pages[wi].el.style.visibility !== wv) pages[wi].el.style.visibility = wv;
            }
        }
        e.preventDefault();
        var now = performance.now();
        if (now > drag.lastT) drag.vx = (t.clientX - drag.lastX) / (now - drag.lastT);
        drag.lastX = t.clientX; drag.lastT = now;
        var w = stageW();
        var lo = -physLeft(pages.length - 1, pages.length, w);
        var hi = -physLeft(0, pages.length, w);
        if (lo > hi) { var tmp = lo; lo = hi; hi = tmp; }
        // Subtract the 10px lock threshold (clamped at 0 in the
        // dead zone): applying the raw dx on the lock frame
        // jumped the strip ~10px in one frame.
        var adx = (dx > 0 ? 1 : -1) * Math.max(0, Math.abs(dx) - 10);
        var tx = drag.baseTx + adx;
        // Rubber-band past the chapter edges.
        if (tx < lo) tx = lo + (tx - lo) * 0.35;
        if (tx > hi) tx = hi + (tx - hi) * 0.35;
        // curTx updates synchronously (dragEnd/show() start from
        // it); only the DOM write is coalesced to one per frame —
        // touchmove can fire faster than the refresh rate.
        curTx = tx;
        if (!dragRaf) {
            dragRaf = requestAnimationFrame(function () {
                dragRaf = 0;
                strip.style.transform =
                    'translate3d(' + curTx + 'px,0,0)';
            });
        }
    }, { passive: false });
    function dragEnd(e) {
        if (!drag) return;
        var wasLocked = drag.locked;
        var dx = drag.lastX - drag.x0;
        var vx = drag.vx;
        drag = null;
        if (!wasLocked) return;
        if (dragRaf) { cancelAnimationFrame(dragRaf); dragRaf = 0; }
        suppressClickUntil = Date.now() + 350;
        var w = stageW();
        var d = rtl ? (dx > 0 ? 1 : -1) : (dx < 0 ? 1 : -1);
        var commit = Math.abs(dx) > w * 0.18 ||
            (Math.abs(vx) > 0.35 && ((vx > 0) === (dx > 0)));
        if (!commit) { show(cur, 1); return; }
        var n = cur + d;
        if (n < 0) {
            show(cur, 1);
            try { if (window.Android && Android.onPageEdge) Android.onPageEdge(-1); } catch (err) { }
        } else if (n >= pages.length) {
            show(cur, 1);
            try { if (window.Android && Android.onPageEdge) Android.onPageEdge(1); } catch (err) { }
        } else {
            show(n, 1);
        }
    }
    document.addEventListener('touchend', dragEnd, { passive: true });
    document.addEventListener('touchcancel', dragEnd, { passive: true });

    // ------------------------------------------------------------------
    // Boot: park the original chapter content in .rdr-source, create the
    // strip, wait for fonts + images to settle, then paginate.
    // ------------------------------------------------------------------
    function boot() {
        chap = document.querySelector('.rdr-chap');
        if (!chap) return;
        source = document.createElement('div');
        source.className = 'rdr-source';
        source.style.display = 'none';
        while (chap.firstChild) source.appendChild(chap.firstChild);
        chap.appendChild(source);
        strip = document.createElement('div');
        strip.className = 'rdr-strip';
        chap.appendChild(strip);

        var done = false;
        function finish() {
            if (done) return;
            done = true;
            paginate();
        }
        var imgs = source.querySelectorAll('img'), i, waiting = 0;
        for (i = 0; i < imgs.length; i++) {
            if (!imgs[i].complete) {
                waiting++;
                imgs[i].addEventListener('load', one);
                imgs[i].addEventListener('error', one);
            }
        }
        function one() { if (--waiting <= 0 && fontsDone) finish(); }
        var fontsDone = false;
        if (document.fonts && document.fonts.ready) {
            document.fonts.ready.then(function () {
                fontsDone = true;
                if (waiting <= 0) finish();
            });
        } else {
            fontsDone = true;
        }
        if (waiting <= 0 && fontsDone) finish();
        setTimeout(finish, SETTLE_TIMEOUT);
        if (document.fonts && document.fonts.addEventListener) {
            document.fonts.addEventListener('loadingdone', function () {
                if (ready && autoRepag < MAX_AUTO_REPAGINATE) {
                    autoRepag++;
                    scheduleRepaginate();
                }
            });
        }
    }

    var lastW = 0, lastH = 0, resizeTimer = 0;
    window.addEventListener('resize', function () {
        if (tornDown) return;
        if (resizeTimer) clearTimeout(resizeTimer);
        resizeTimer = setTimeout(function () {
            resizeTimer = 0;
            if (!chap || tornDown) return;
            stageResizes++;
            stageNote();
            if (Math.abs(stageW() - lastW) >= 2 || Math.abs(stageH() - lastH) >= 2) {
                lastW = stageW(); lastH = stageH();
                if (building) {
                    // The stage moved mid-build (the classic reader-open
                    // case: the WebView grows while the first build is
                    // still slicing). The old code ignored resizes
                    // until ready, so the build ground on with stale
                    // geometry and its garbage pages stuck. Abort it
                    // and restart for the new size instead.
                    buildSeq++;
                    building = false;
                    window.__rdrPagerBuilding = false;
                    clearStageWait();
                }
                paginate();
            }
        }, 180);
    });

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', function () {
            lastW = 0; boot();
            lastW = stageW(); lastH = stageH();
        });
    } else {
        boot();
        lastW = stageW(); lastH = stageH();
    }
})();"""
    /**
     * In-book link interception (ALL builds) — GENERATED, DO NOT REINDENT.
     * Byte-identical to the links.js verified in headless Chromium
     * (68 link checks together with the pager suite). Intercepts clicks
     * on <a href>: '#frag' jumps via the pager in paged mode (native
     * fragment scroll in vertical mode), relative file hrefs are handed
     * to Android.onLink for chapter resolution, external schemes are
     * swallowed (the reader is offline; the WebView must never navigate
     * itself out of the reader shell).
     */
    private const val LINK_JS = """// Novelfa in-book link interception — injected into EVERY reader document
// (paged and vertical). EPUB chapters link to footnotes/endnotes and to
// other chapter files; the WebView must never navigate itself (it would
// leave the reader shell and load a raw XHTML file). Instead:
//   - footnote link  -> when window.__rdrFootnotePopup is on, a link
//                       carrying data-novelfa-footnote goes to
//                       Android.onFootnoteLink instead of navigating:
//                       the app shows the note in a popup on this page.
//   - "#frag"        -> preventDefault ALWAYS, then paged:
//                       rdrGoToAnchor jumps to the target's page;
//                       vertical: Android.onLink hands it to the app,
//                       which scrolls the target into view
//                       (scrollToAnchor) in the same chapter, or
//                       opens the target chapter first. Without the
//                       preventDefault a vertical-mode tap navigates
//                       the WebView itself to the chapter-folder URL
//                       and out of the reader shell.
//   - "file.xhtml#f" -> Android.onLink(rawHref); the app resolves it
//                       against the current chapter folder, opens that
//                       chapter, then lands on the fragment.
//   - http/mailto/…  -> swallowed (the reader is fully offline).
(function () {
    var suppressClickUntil = 0;
    document.addEventListener('click', function (e) {
        if (Date.now() < suppressClickUntil) return;
        var t = e.target;
        if (t && t.nodeType !== 1) t = t.parentElement;
        if (!t || !t.closest) return;
        // Images own their tap: a tapped image opens the save dialog
        // (see IMAGE_JS), it never follows a surrounding link. Text
        // inside the same link still navigates normally, because its
        // target is not an image and has no <img> ancestor.
        if (t.tagName === 'IMG' || t.closest('img')) return;
        var a = t.closest('a[href]');
        if (!a && window.__rdrFootnotePopup) {
            // A footnote reference is one superscript digit: the
            // tap usually lands a few px beside it, on the running
            // text, and the popup then "never works" (phone report
            // 2026-12-14). Accept the nearest marked reference
            // within 30 CSS px of the tap point instead.
            var bx = e.clientX || window.__rdrLastTapX || 0;
            var by = e.clientY || window.__rdrLastTapY || 0;
            if (bx || by) {
                var refs = document.querySelectorAll('a[data-novelfa-footnote]');
                var best = null, bestD = 30;
                for (var ri = 0; ri < refs.length; ri++) {
                    var rr = refs[ri].getBoundingClientRect();
                    if (!rr.width && !rr.height) continue;
                    var dx = Math.max(rr.left - bx, 0, bx - rr.right);
                    var dy = Math.max(rr.top - by, 0, by - rr.bottom);
                    var dd = Math.sqrt(dx * dx + dy * dy);
                    if (dd < bestD) { bestD = dd; best = refs[ri]; }
                }
                if (best) a = best;
            }
        }
        if (!a) return;
        var raw = a.getAttribute('href');
        if (raw == null) return;
        var h = raw.trim();
        if (!h) { e.preventDefault(); return; }
        // Footnote popup mode: a link the app marked as a footnote
        // reference (data-novelfa-footnote — written by the DOCX
        // parser, or by prepareChapterBody's EPUB heuristic) opens
        // the note in a popup on this page instead of navigating.
        // The app resolves the note and shows it; when it cannot
        // find the note it navigates exactly as before. This check
        // runs before the '#frag' branch: most footnote links are
        // fragment-only hrefs. The tap point (CSS px, WebView
        // viewport) rides along so the popup can anchor to it like
        // Moon+ Reader's: a real tap carries clientX/clientY, but
        // the paged mode's synthetic el.click() has none (0,0), so
        // it falls back to window.__rdrLastTapX/Y, which the native
        // tap handler sets before dispatching the synthetic click.
        if (window.__rdrFootnotePopup && a.getAttribute('data-novelfa-footnote') !== null) {
            e.preventDefault();
            var fci = -1;
            var fcd = a.closest ? a.closest('.rdr-chap') : null;
            if (fcd) {
                var fdv = parseInt(fcd.getAttribute('data-idx'), 10);
                if (!isNaN(fdv)) fci = fdv;
            }
            var label = '';
            try { label = a.textContent || ''; } catch (err) { }
            var ftx = 0, fty = 0;
            try {
                ftx = e.clientX || window.__rdrLastTapX || 0;
                fty = e.clientY || window.__rdrLastTapY || 0;
            } catch (err) { }
            try { if (window.Android && Android.onFootnoteLink) Android.onFootnoteLink(h, fci, label, ftx, fty); } catch (err) { }
            return;
        }
        // The href is relative to the chapter CONTAINING the link —
        // in continuous mode several chapters share one document, so
        // tell the app exactly which chapter this link lives in.
        var ci = -1;
        var cd = a.closest ? a.closest('.rdr-chap') : null;
        if (cd) {
            var dv = parseInt(cd.getAttribute('data-idx'), 10);
            if (!isNaN(dv)) ci = dv;
        }
        if (h.charAt(0) === '#') {
            // Always preventDefault: in vertical mode there is no
            // rdrGoToAnchor, and an un-prevented tap navigates the
            // WebView itself out of the reader (see the header).
            e.preventDefault();
            var id = h.substring(1);
            try { id = decodeURIComponent(id); } catch (err) { }
            if (!id) return;
            if (window.rdrGoToAnchor) {
                window.rdrGoToAnchor(id);
            } else {
                try { if (window.Android && Android.onLink) Android.onLink(h, ci); } catch (err) { }
            }
            return;
        }
        var low = h.toLowerCase();
        if (low.indexOf('http:') === 0 || low.indexOf('https:') === 0 ||
            low.indexOf('mailto:') === 0 || low.indexOf('tel:') === 0 ||
            low.indexOf('javascript:') === 0 || low.indexOf('data:') === 0) {
            e.preventDefault();
            return;
        }
        e.preventDefault();
        try { if (window.Android && Android.onLink) Android.onLink(h, ci); } catch (err) { }
    }, true);
})();"""

    /**
     * Image taps (every reader document, paged and vertical): a tap on
     * an <img> opens the image-save dialog instead of doing anything
     * else. Capture phase, like LINK_JS, and it stops propagation so
     * the paged tap zones (bubble phase) never also turn the page.
     * LINK_JS already skips image taps (see above), so a linked image
     * saves instead of navigating. The src is the absolute file URL
     * HtmlText.makeImageSourcesAbsolute wrote into the chapter HTML
     * (or a data: URL for an inline image); the app resolves it and
     * decides whether it can be saved. SVG wrapper <image> elements
     * were already converted to <img> by prepareChapterBody, so they
     * arrive here too; standalone vector <svg> art is not an <img>
     * and has no save tap. On device in paged mode this listener
     * never fires (native taps own ACTION_UP) — the native hit test
     * in ReaderWebView covers that path and calls the same bridge.
     */
    private const val IMAGE_JS = """// Novelfa image-save tap — injected into EVERY reader document
(function () {
    var suppressClickUntil = 0;
    document.addEventListener('click', function (e) {
        if (Date.now() < suppressClickUntil) return;
        var t = e.target;
        if (t && t.nodeType !== 1) t = t.parentElement;
        if (!t || !t.closest) return;
        var img = (t.tagName === 'IMG') ? t : t.closest('img');
        if (!img) return;
        var src = img.getAttribute('src') || img.src || '';
        if (!src) return;
        var ci = -1;
        var cd = img.closest ? img.closest('.rdr-chap') : null;
        if (cd) {
            var dv = parseInt(cd.getAttribute('data-idx'), 10);
            if (!isNaN(dv)) ci = dv;
        }
        e.preventDefault();
        e.stopPropagation();
        try { if (window.Android && Android.onImageClick) Android.onImageClick(src, ci); } catch (err) { }
    }, true);
})();"""

    /**
     * In-chapter search + text highlights, injected into EVERY reader
     * document. Roots are scoped to one chapter div (.rdr-chap
     * [data-idx]): paged docs hold a single chapter whose pages live
     * in .rdr-strip (the hidden source would double-count), vertical
     * docs hold a window of chapters. Highlight offsets are character
     * offsets in that chapter's plain text (text nodes concatenated
     * in order) — pagination re-slices the same text without loss,
     * so offsets survive rebuilds. Search marks (.rdr-find) and
     * highlight marks (.rdr-hl) nest safely: clearing one kind
     * unwraps only its own marks. Kotlin stores the active query /
     * highlight JSON in window vars so __rdrAfterBuild (called by
     * PAGER_JS after every build) can replay them after a rebuild.
     */
    private const val SEARCH_JS = """// Novelfa in-chapter search + highlights — injected into EVERY reader document
(function () {
    function chapDiv(chap) {
        if (chap === undefined || chap === null || chap < 0) return document.body;
        var divs = document.querySelectorAll('.rdr-chap');
        for (var i = 0; i < divs.length; i++) {
            if (parseInt(divs[i].getAttribute('data-idx'), 10) === chap) return divs[i];
        }
        return document.body;
    }
    function searchRoot(chap) {
        var div = chapDiv(chap);
        var strip = div.querySelector ? div.querySelector('.rdr-strip') : null;
        return strip ? strip : div;
    }
    function textNodes(root) {
        var out = [], w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null), n;
        while ((n = w.nextNode())) out.push(n);
        return out;
    }
    // Persian/Arabic-insensitive matching (upstream ReaderFind parity):
    // Arabic ي/ك fold to Persian ی/ک, diacritics/tatweel/half-space
    // vanish, Persian + Arabic-Indic digits fold to ASCII, and
    // whitespace runs collapse to one space. rdrNorm returns the
    // normalized text plus a map from each normalized index back
    // to its original index, so marks wrap the ORIGINAL text.
    var RDR_NORM_MAP = {'ي':'ی','ى':'ی','ے':'ی','ك':'ک','أ':'ا','إ':'ا','آ':'ا','ٱ':'ا','ؤ':'و','ة':'ه','ۀ':'ه','ہ':'ه','ھ':'ه'};
    function rdrNormChar(ch) {
        var c = ch.charCodeAt(0);
        if ((c >= 0x064B && c <= 0x065F) || c === 0x0670 || c === 0x0640 || c === 0x200C || c === 0x200D || c === 0x00AD || c === 0x200E || c === 0x200F || c === 0x061C) return '';
        if (c >= 0x06F0 && c <= 0x06F9) return String.fromCharCode(c - 0x06F0 + 48);
        if (c >= 0x0660 && c <= 0x0669) return String.fromCharCode(c - 0x0660 + 48);
        if (c === 0x00A0 || c === 0x2009 || c === 0x202F) return ' ';
        if (RDR_NORM_MAP[ch]) return RDR_NORM_MAP[ch];
        return ch.toLowerCase();
    }
    function rdrNorm(s) {
        var t = '', m = [], pendingSpace = -1;
        function flushSpace() {
            if (pendingSpace >= 0) { t += ' '; m.push(pendingSpace); pendingSpace = -1; }
        }
        for (var i = 0; i < s.length; i++) {
            var c = rdrNormChar(s.charAt(i));
            for (var z = 0; z < c.length; z++) {
                var ch2 = c.charAt(z);
                if (ch2 === ' ' || ch2 === '\t' || ch2 === '\n' || ch2 === '\r') {
                    if (pendingSpace < 0) pendingSpace = i;
                } else {
                    flushSpace();
                    t += ch2; m.push(i);
                }
            }
        }
        flushSpace();
        if (t.charAt(0) === ' ') { t = t.slice(1); m = m.slice(1); }
        if (t.length && t.charAt(t.length - 1) === ' ') { t = t.slice(0, -1); m = m.slice(0, -1); }
        return { t: t, m: m };
    }
    function clearMarks(cls, root) {
        var scope = root || document;
        var marks = scope.querySelectorAll('mark.' + cls);
        for (var i = marks.length - 1; i >= 0; i--) {
            var m = marks[i], p = m.parentNode;
            if (!p) continue;
            while (m.firstChild) p.insertBefore(m.firstChild, m);
            p.removeChild(m);
            if (p.normalize) p.normalize();
        }
    }
    window.rdrSearchClear = function () {
        clearMarks('rdr-find', document);
        window.__rdrFind = '';
        window.__rdrFindCur = -1;
    };
    window.rdrSearchAll = function (q, chap) {
        clearMarks('rdr-find', document);
        window.__rdrFind = q || '';
        window.__rdrFindChap = chap;
        window.__rdrFindCur = -1;
        if (!q) return 0;
        var needle = rdrNorm(q).t;
        if (!needle) return 0;
        var nodes = textNodes(searchRoot(chap));
        var count = 0;
        for (var ni = 0; ni < nodes.length; ni++) {
            var node = nodes[ni], text = node.nodeValue, nt = rdrNorm(text);
            var hits = [], at = 0, k;
            while ((k = nt.t.indexOf(needle, at)) >= 0) {
                hits.push([nt.m[k], nt.m[k + needle.length - 1] + 1]);
                at = k + needle.length;
            }
            if (!hits.length) continue;
            var parent = node.parentNode;
            if (!parent) continue;
            var frag = document.createDocumentFragment(), last = 0;
            for (var h = 0; h < hits.length; h++) {
                var s = hits[h][0], e = hits[h][1];
                if (s > last) frag.appendChild(document.createTextNode(text.slice(last, s)));
                var mark = document.createElement('mark');
                mark.className = 'rdr-find';
                mark.setAttribute('data-find', String(count++));
                mark.appendChild(document.createTextNode(text.slice(s, e)));
                frag.appendChild(mark);
                last = e;
            }
            if (last < text.length) frag.appendChild(document.createTextNode(text.slice(last)));
            parent.replaceChild(frag, node);
        }
        return count;
    };
    window.rdrSearchGo = function (i, chap) {
        var root = searchRoot(chap);
        var marks = root.querySelectorAll('mark.rdr-find');
        if (!marks.length) return 'miss';
        var idx = Math.max(0, Math.min(i, marks.length - 1));
        var prev = document.querySelector('mark.rdr-find-cur');
        if (prev) prev.classList.remove('rdr-find-cur');
        var m = marks[idx];
        m.classList.add('rdr-find-cur');
        window.__rdrFindCur = idx;
        var page = m.closest ? m.closest('.rdr-page') : null;
        if (page && window.rdrGoToPage) {
            // The pages are descendants of the search root itself
            // (the .rdr-strip, or the chapter div before pagination):
            // root.querySelector('.rdr-strip') would look for a
            // strip INSIDE the strip and always miss, so the loop
            // below used to run over zero pages and the strip
            // never turned to the match's page.
            var pages = root.querySelectorAll('.rdr-page');
            for (var p = 0; p < pages.length; p++) {
                if (pages[p] === page) { window.rdrGoToPage(p); break; }
            }
        } else {
            try { m.scrollIntoView({ block: 'center' }); } catch (e) { m.scrollIntoView(); }
        }
        return 'ok';
    };
    // Quote landing (quotes list tap): wrap the quote's first words
    // in a search-hit mark and turn/scroll to it — the same landing
    // rdrSearchGo does, but WITHOUT touching search state: it must
    // not set __rdrFind (a stale re-apply would re-mark the quote's
    // words on every later chapter load) and must not clear the
    // user's search marks. The mark is class rdr-find (same yellow)
    // with data-quote, so a later search clears it like any hit.
    // In paged mode the pages may not exist yet (the pager builds
    // after onPageFinished): then the request is queued in
    // __rdrPendingQuote and __rdrAfterBuild runs it once the build
    // finishes — the mark is NOT wrapped yet, a build would drop it.
    window.rdrGoToQuote = function (chap, text) {
        try {
            if (!text) return 'miss';
            // chapDiv falls back to document.body when the chapter
            // is not loaded: that fallback would search the whole
            // document and could land in the WRONG chapter, so a
            // missing chapter div is a miss, not a body search.
            var div = chapDiv(chap);
            if (div === document.body && document.querySelector('.rdr-chap')) return 'miss';
            var root = searchRoot(chap);
            if (!root) return 'miss';
            if (window.rdrGoToPage && root.querySelectorAll('.rdr-page').length === 0) {
                window.__rdrPendingQuote = { c: chap, t: text };
                return 'queued';
            }
            var nodes = textNodes(root), full = '', starts = [];
            for (var ni = 0; ni < nodes.length; ni++) {
                starts.push(full.length);
                full += nodes[ni].nodeValue;
            }
            var at = full.toLowerCase().indexOf(text.toLowerCase());
            if (at < 0) return 'miss';
            var node = null, off = 0;
            for (var si = 0; si < nodes.length; si++) {
                if (starts[si] + nodes[si].nodeValue.length > at) {
                    node = nodes[si]; off = at - starts[si]; break;
                }
            }
            if (!node) return 'miss';
            var prev = root.querySelectorAll('mark.rdr-find[data-quote]');
            for (var pi = 0; pi < prev.length; pi++) {
                var pm = prev[pi], pp = pm.parentNode;
                while (pm.firstChild) pp.insertBefore(pm.firstChild, pm);
                pp.removeChild(pm);
                if (pp.normalize) pp.normalize();
            }
            var range = document.createRange();
            range.setStart(node, off);
            range.setEnd(node, Math.min(node.nodeValue.length, off + text.length));
            var mark = document.createElement('mark');
            mark.className = 'rdr-find';
            mark.setAttribute('data-quote', '1');
            try { range.surroundContents(mark); }
            catch (e2) { var f = range.extractContents(); mark.appendChild(f); range.insertNode(mark); }
            var page = mark.closest ? mark.closest('.rdr-page') : null;
            if (page && window.rdrGoToPage) {
                var pages = root.querySelectorAll('.rdr-page');
                for (var p = 0; p < pages.length; p++) {
                    if (pages[p] === page) { window.rdrGoToPage(p); break; }
                }
            } else {
                try { mark.scrollIntoView({ block: 'center' }); } catch (e3) { mark.scrollIntoView(); }
            }
            return 'ok';
        } catch (e) { return 'err'; }
    };
    // Page of every in-chapter match (document order, same order as
    // rdrSearchAll's data-find numbering): 0-based page inside the
    // chapter, or -1 when the match is not inside a paginated page
    // (vertical mode has no .rdr-page elements, so every entry is
    // -1 there). Lets the whole-book results list show the exact
    // page of each hit in the loaded chapter.
    window.rdrSearchPages = function (chap) {
        var root = searchRoot(chap);
        var marks = root.querySelectorAll('mark.rdr-find');
        // Pages are descendants of the search root itself (see
        // rdrSearchGo: root IS the .rdr-strip in paged mode).
        var pageEls = root.querySelectorAll('.rdr-page');
        var out = [];
        for (var i = 0; i < marks.length; i++) {
            var page = marks[i].closest ? marks[i].closest('.rdr-page') : null;
            var p = -1;
            if (page) {
                for (var k = 0; k < pageEls.length; k++) {
                    if (pageEls[k] === page) { p = k; break; }
                }
            }
            out.push(p);
        }
        return JSON.stringify(out);
    };
    function offsetsForRange(range) {
        var node = range.startContainer;
        var div = node.nodeType === 1 ? node : node.parentElement;
        div = div && div.closest ? div.closest('.rdr-chap') : null;
        if (!div) return null;
        var chap = parseInt(div.getAttribute('data-idx'), 10);
        if (isNaN(chap)) return null;
        var strip = div.querySelector('.rdr-strip');
        var root = strip ? strip : div;
        var nodes = textNodes(root), pos = 0, s = -1, e = -1;
        for (var ni = 0; ni < nodes.length; ni++) {
            if (nodes[ni] === range.startContainer) s = pos + range.startOffset;
            if (nodes[ni] === range.endContainer) e = pos + range.endOffset;
            pos += nodes[ni].nodeValue.length;
        }
        if (s < 0 || e < 0 || e <= s) return null;
        return { chap: chap, s: s, e: e };
    }
    window.rdrSelectionRange = function () {
        try {
            var sel = window.getSelection();
            if (!sel || sel.isCollapsed || sel.rangeCount === 0) return '';
            var o = offsetsForRange(sel.getRangeAt(0));
            return o ? (o.chap + ':' + o.s + '-' + o.e) : '';
        } catch (e) { return ''; }
    };
    // Wrap [s,e) char offsets of root in highlight marks, ONE mark
    // per text-node segment. A single mark around a multi-paragraph
    // range cannot use surroundContents (partially selected nodes
    // throw), and the old extractContents fallback stuffed block
    // elements inside an inline <mark>: Chromium then paints the
    // inline background only on inline fragments, so the fill
    // vanished while mark.rdr-hl{color:#000} stayed — highlighted
    // text turned near-black on the dark theme (user video
    // 2026-12-15). Segment marks share one data-hl id.
    function wrapOffsets(root, s, e, color, id) {
        var nodes = textNodes(root), pos = 0, segs = [];
        for (var ni = 0; ni < nodes.length; ni++) {
            var len = nodes[ni].nodeValue.length;
            var a = Math.max(s, pos), b = Math.min(e, pos + len);
            if (b > a) segs.push([nodes[ni], a - pos, b - pos]);
            pos += len;
            if (pos >= e) break;
        }
        // Reverse order: splitting a later node never shifts the
        // node references/offsets of earlier segments.
        for (var i = segs.length - 1; i >= 0; i--) {
            var node = segs[i][0], so = segs[i][1], eo = segs[i][2];
            if (!node.parentNode) continue;
            var target = node;
            if (so > 0) target = node.splitText(so);
            if (eo - so < target.nodeValue.length) target.splitText(eo - so);
            var mark = document.createElement('mark');
            mark.className = 'rdr-hl';
            mark.setAttribute('data-hl', id);
            mark.style.backgroundColor = color;
            target.parentNode.replaceChild(mark, target);
            mark.appendChild(target);
        }
        return segs.length;
    }
    window.rdrHighlightSelection = function (color) {
        try {
            var sel = window.getSelection();
            if (!sel || sel.isCollapsed || sel.rangeCount === 0) return '';
            var range = sel.getRangeAt(0);
            var o = offsetsForRange(range);
            if (!o) return '';
            var div = chapDiv(o.chap);
            var strip = div.querySelector ? div.querySelector('.rdr-strip') : null;
            var id = o.chap + ':' + o.s + '-' + o.e;
            if (!wrapOffsets(strip ? strip : div, o.s, o.e, color, id)) return '';
            sel.removeAllRanges();
            return id;
        } catch (e) { return ''; }
    };
    window.rdrApplyHighlights = function (json) {
        clearMarks('rdr-hl', document);
        var list;
        try { list = JSON.parse(json); } catch (e) { return 'err'; }
        if (!list || !list.length) return 'ok';
        for (var li = 0; li < list.length; li++) {
            var hl = list[li];
            // BUG FIX (highlights turning black on reopen): chapDiv() falls back to
            // document.body when the requested chapter isn't currently mounted in the
            // DOM (the continuous-scroll reader only keeps a sliding window of chapters
            // appended/prepended around the current position — see appendNext/prependPrev
            // in ReaderViewModel). Right after reopening a book, only the chapter the
            // reader lands on (plus whatever has been scrolled to since) is in the DOM;
            // a saved highlight from any other chapter used to silently resolve against
            // document.body instead. textNodes() then walked the WRONG chapter's text
            // (or the whole body) using offsets captured from the RIGHT chapter, so the
            // <mark> ended up wrapping unrelated text elsewhere while the actually
            // highlighted passage never got wrapped at all — it rendered as plain text,
            // i.e. in the dark theme: black. We now verify the returned div really is
            // the requested chapter (matching data-idx) before using it, and skip the
            // highlight entirely when that chapter isn't mounted yet. __rdrAfterBuild
            // re-invokes rdrApplyHighlights on every pager rebuild and the continuous
            // reader re-renders this effect as the user scrolls new chapters in
            // (see the LaunchedEffect keyed on vm?.index in ReaderScreen.kt), so a
            // skipped highlight is simply retried — and correctly applied — once its
            // chapter is actually mounted, instead of being miswrapped right away.
            var div = chapDiv(hl.ch);
            if (hl.ch !== undefined && hl.ch !== null && hl.ch >= 0) {
                var gotIdx = div && div.getAttribute ? parseInt(div.getAttribute('data-idx'), 10) : NaN;
                if (gotIdx !== hl.ch) continue;
            }
            var strip = div.querySelector ? div.querySelector('.rdr-strip') : null;
            var root = strip ? strip : div;
            try {
                wrapOffsets(root, hl.s, hl.e, hl.c, hl.ch + ':' + hl.s + '-' + hl.e);
            } catch (e3) { }
        }
        return 'ok';
    };
    window.rdrSetHighlightColor = function (id, color) {
        // One highlight = many segment marks sharing the id.
        var ms = document.querySelectorAll('mark.rdr-hl[data-hl="' + id + '"]');
        if (!ms.length) return 'miss';
        for (var i = 0; i < ms.length; i++) ms[i].style.backgroundColor = color;
        return 'ok';
    };
    window.rdrRemoveHighlight = function (id) {
        var ms = document.querySelectorAll('mark.rdr-hl[data-hl="' + id + '"]');
        if (!ms.length) return 'miss';
        for (var i = ms.length - 1; i >= 0; i--) {
            var m = ms[i], p = m.parentNode;
            if (!p) continue;
            while (m.firstChild) p.insertBefore(m.firstChild, m);
            p.removeChild(m);
            if (p.normalize) p.normalize();
        }
        return 'ok';
    };
    window.__rdrAfterBuild = function () {
        try {
            if (window.__rdrHL) window.rdrApplyHighlights(window.__rdrHL);
            if (window.__rdrFind) {
                window.rdrSearchAll(window.__rdrFind, window.__rdrFindChap);
                if (window.__rdrFindCur >= 0) window.rdrSearchGo(window.__rdrFindCur, window.__rdrFindChap);
            }
            // A quote landing requested before the pager finished
            // building: the pages exist now, so run it once. The
            // chapter check drops a stale pending (a load that
            // raced a newer one) instead of jumping a wrong chapter.
            var pq = window.__rdrPendingQuote;
            if (pq) {
                window.__rdrPendingQuote = null;
                if (document.querySelector('.rdr-chap[data-idx="' + pq.c + '"]')) window.rdrGoToQuote(pq.c, pq.t);
            }
            // A bookmark landing requested before the pager
            // finished building: the total is final now, so turn
            // to the page the fraction names — once. The null
            // check (not truthiness) so a 0 fraction still turns.
            var pb = window.__rdrPendingBookmark;
            if (pb != null) {
                window.__rdrPendingBookmark = null;
                window.rdrGoToBookmark(pb);
            }
        } catch (e) { }
    };
})();"""

    /** Selection reporting + highlight taps, injected into EVERY reader document. */
    private const val SELECT_JS = """// Novelfa selection + highlight-tap reporting — injected into EVERY reader document
(function () {
    function markOf(node) {
        try {
            var n = node;
            while (n) {
                if (n.nodeType === 1 && n.closest) {
                    var m = n.closest('mark.rdr-hl');
                    if (m) return m;
                }
                n = n.parentNode || n.parentElement;
            }
        } catch (e) { }
        return null;
    }
    // The highlight the live selection overlaps, if any: the
    // mark under the selection's anchor, then its focus, then
    // the range's common ancestor. A long-press on highlighted
    // text selects inside the mark instead of clicking it, so
    // without this the app could never tell WHICH highlight
    // the selection bar should offer to delete.
    function selectionHighlightId() {
        try {
            var sel = window.getSelection();
            if (!sel || sel.rangeCount === 0) return '';
            var m = markOf(sel.anchorNode) || markOf(sel.focusNode);
            if (!m) m = markOf(sel.getRangeAt(0).commonAncestorContainer);
            if (!m) {
                // Selection spanning INTO a mark from outside:
                // neither endpoint is inside it, but the range
                // intersects it — that still counts as selecting
                // highlighted text.
                var range = sel.getRangeAt(0);
                var marks = document.querySelectorAll('mark.rdr-hl');
                for (var i = 0; i < marks.length; i++) {
                    try {
                        if (range.intersectsNode(marks[i])) { m = marks[i]; break; }
                    } catch (e) { }
                }
            }
            return m ? (m.getAttribute('data-hl') || '') : '';
        } catch (e) { return ''; }
    }
    function reportSel() {
        try {
            var sel = window.getSelection();
            var active = !!(sel && !sel.isCollapsed && sel.toString().length > 0);
            if (active !== window.__rdrSelActive) {
                window.__rdrSelActive = active;
                if (window.Android && Android.onSelection) Android.onSelection(active ? 1 : 0);
            }
            var hl = active ? selectionHighlightId() : '';
            if (hl !== window.__rdrSelHl) {
                window.__rdrSelHl = hl;
                if (window.Android && Android.onSelectionHighlight) Android.onSelectionHighlight(hl);
            }
        } catch (e) { }
    }
    // Native delete button queries this at tap time instead of
    // trusting the last selectionchange report.
    window.rdrSelectionHighlightId = selectionHighlightId;
    document.addEventListener('selectionchange', reportSel);
    document.addEventListener('click', function (ev) {
        var t = ev.target;
        if (t && t.nodeType !== 1) t = t.parentElement;
        if (!t || !t.closest) return;
        var m = t.closest('mark.rdr-hl');
        if (m) {
            try { if (window.Android && Android.onHighlightTap) Android.onHighlightTap(m.getAttribute('data-hl') || ''); } catch (e) { }
        }
    }, true);
})();"""
}
