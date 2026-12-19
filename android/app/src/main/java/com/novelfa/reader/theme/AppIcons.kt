package com.novelfa.reader.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app icon set: the Windows client's drawn icons (App.xaml `Ico*`
 * PathGeometry resources + the inline toolbar paths in LibraryWindow /
 * MainWindow), geometry copied verbatim into a 16-unit box and rendered
 * with the Windows `Ico` style (stroke 1.6, round caps and joins).
 *
 * UI icons are drawn paths here — never font glyphs (★ ☰ ⚙ ⛶ …),
 * whose weight, size and baseline depend on the device font and never
 * matched the desktop app.
 */
enum class AppIconKind(val data: String, val duo: Boolean = false) {
    All("M2,2.5 H5 V13.5 H2 Z M2,5.2 H5 M6.5,2.5 H9.5 V13.5 H6.5 Z M6.5,5.2 H9.5 M11,3.2 L13.6,2.6 L15,13 L12.4,13.6 Z", duo = true),
    ArrowBack("M13,8 H3 M7,4 L3,8 L7,12"),
    ArrowForward("M3,8 H13 M9,4 L13,8 L9,12"),
    ChevronBack("M10.5,3 L5.5,8 L10.5,13"),
    ChevronForward("M5.5,3 L10.5,8 L5.5,13"),
    ChevronsBack("M8,3 L3.5,8 L8,13 M13,3 L8.5,8 L13,13"),
    ChevronsForward("M3,3 L7.5,8 L3,13 M8,3 L12.5,8 L8,13"),
    Check("M2.5,8.5 L6,12 L13.5,4"),
    CheckCircle("M8,1.5 A6.5,6.5 0 1 1 7.99,1.5 Z M5.2,8.2 L7.2,10.2 L10.8,6", duo = true),
    Clock("M8,1.5 A6.5,6.5 0 1 1 7.99,1.5 Z M8,4.5 V8 L10.5,9.5", duo = true),
    Close("M4,4 L12,12 M12,4 L4,12"),
    Dots("M3,6.8 A1.2,1.2 0 1 1 2.99,6.8 Z M8,6.8 A1.2,1.2 0 1 1 7.99,6.8 Z M13,6.8 A1.2,1.2 0 1 1 12.99,6.8 Z"),
    DotsVertical("M6.8,3 A1.2,1.2 0 1 1 6.79,3 Z M6.8,8 A1.2,1.2 0 1 1 6.79,8 Z M6.8,13 A1.2,1.2 0 1 1 6.79,13 Z"),
    ChevronDown("M3,5.5 L8,10.5 L13,5.5"),
    Sliders("M2.5,4.5 H9 M12.5,4.5 H13.5 M10.8,2.8 A1.7,1.7 0 1 1 10.79,2.8 Z M2.5,11.5 H5 M8.5,11.5 H13.5 M6.8,9.8 A1.7,1.7 0 1 1 6.79,9.8 Z"),
    Download("M8,2 V9 M5,6.5 L8,9.5 L11,6.5 M2.5,12.5 H13.5"),
    Drop("M8,1.8 C6.5,3.6 3.6,6.6 3.6,9.6 A4.4,4.4 0 0 0 12.4,9.6 C12.4,6.6 9.5,3.6 8,1.8 Z", duo = true),
    Edit("M10.5,2.5 L13.5,5.5 L5.5,13.5 H2.5 V10.5 Z M9,4 L12,7", duo = true),
    ExitFullscreen("M6,2 V6 H2 M14,6 H10 V2 M10,14 V10 H14 M2,10 H6 V14"),
    File("M4,1.5 H9.5 L13,5 V14.5 H4 Z M9.5,1.5 V5 H13 M6.5,10 H10.5 M8.5,8 V12", duo = true),
    Folder("M1.5,4.5 H6 L7.5,6.5 H14.5 V13.5 H1.5 Z M1.5,4.5 V13.5", duo = true),
    // Tabler file-typography (MIT), redrawn on the 16-unit grid.
    Font("M9.3,2 V4.7 A0.7,0.7 0 0 0 10,5.3 H12.7 M11.3,14 H4.7 A1.3,1.3 0 0 1 3.3,12.7 V3.3 A1.3,1.3 0 0 1 4.7,2 H9.3 L12.7,5.3 V12.7 A1.3,1.3 0 0 1 11.3,14 Z M7.3,12 H8.7 M8,12 V7.3 M6,8 V7.3 H10 V8"),
    Fullscreen("M2,6 V2 H6 M10,2 H14 V6 M14,10 V14 H10 M6,14 H2 V10"),
    Grid("M2.5,2.5 H7 V7 H2.5 Z M9,2.5 H13.5 V7 H9 Z M2.5,9 H7 V13.5 H2.5 Z M9,9 H13.5 V13.5 H9 Z", duo = true),
    // Lucide images (ISC), redrawn on the 16-unit grid.
    // Tabler layout (MIT), redrawn on the 16-unit grid.
    Layout("M2.7,4 L4,2.7 H5.3 L6.7,4 V4.7 L5.3,6 H4 L2.7,4.7 Z M2.7,10 L4,8.7 H5.3 L6.7,10 V12 L5.3,13.3 H4 L2.7,12 Z M9.3,4 L10.7,2.7 H12 L13.3,4 V12 L12,13.3 H10.7 L9.3,12 Z"),
    Images("M14.7,7.3 L13.8,6.4 L11.6,6.4 L7.3,10.7 M2.7,5.3 L1.3,6.7 V13.3 L2.7,14.7 H9.3 L10.7,13.3 M5.3,1.3 H14.7 V10.7 H5.3 Z M8.7,4.7 h.01"),
    Globe("M8,1.5 A6.5,6.5 0 1 1 7.99,1.5 Z M1.5,8 H14.5 M8,1.5 A2.6,6.5 0 0 1 8,14.5 A2.6,6.5 0 0 1 8,1.5 Z"),
    Heart("M8,13.8 C3.2,10.2 1.8,7.6 1.8,5.6 A3.2,3.2 0 0 1 8,4.3 A3.2,3.2 0 0 1 14.2,5.6 C14.2,7.6 12.8,10.2 8,13.8 Z", duo = true),
    Info("M8,1.5 A6.5,6.5 0 1 1 7.99,1.5 Z M8,7 V11.5 M8,4.7 V4.9", duo = true),
    Key("M5.5,3 A3.5,3.5 0 1 1 5.49,3 Z M8,9 L14,15 M11.5,12.5 L13,11 M13,14 L14.5,12.5", duo = true),
    List("M2.5,4 H13.5 M2.5,8 H13.5 M2.5,12 H13.5"),
    Lock("M3.5,7 H12.5 V14 H3.5 Z M5.5,7 V5 A2.5,2.5 0 0 1 10.5,5 V7 M8,9.4 A0.95,0.95 0 1 1 7.99,9.4 Z M8,10.3 V12", duo = true),
    Moon("M13.5,10 A6,6 0 1 1 6,2.5 A4.8,4.8 0 0 0 13.5,10 Z", duo = true),
    Play("M5,3 L13,8 L5,13 Z", duo = true),
    Pause("M5,3 V13 M11,3 V13"),
    Speaker("M2,6 H5 L10,2.5 V13.5 L5,10 H2 Z M12,5.5 A3.5,3.5 0 0 1 12,10.5 M13.5,3.8 A6,6 0 0 1 13.5,12.2"),
    Plus("M8,2.5 V13.5 M2.5,8 H13.5"),
    // Quotation marks (Material format_quote, 24-unit glyph scaled
    // to this set's 16-unit box): two comma-shaped marks, used for
    // the quotes list entry and dialog.
    Quote("M4,11.3 H6 L7.3,8.7 V4.7 H3.3 V8.7 H5.3 Z M9.3,11.3 H11.3 L12.7,8.7 V4.7 H8.7 V8.7 H10.7 Z", duo = true),
    Pages("M1.7,3.6 H7.15 V12.4 H1.7 Z M8.85,3.6 H14.3 V12.4 H8.85 Z M3.55,6.9 H5.3 M3.55,9.1 H5.3 M10.7,6.9 H12.45 M10.7,9.1 H12.45", duo = true),
    Reading("M8,4 C6,2.5 3,2.5 1.5,3 V13 C3,12.5 6,12.5 8,14 C10,12.5 13,12.5 14.5,13 V3 C13,2.5 10,2.5 8,4 Z M8,4 V14 M3.6,6.4 C4.8,5.9 6.2,5.9 7.3,6.3 M3.6,9.3 C4.8,8.8 6.2,8.8 7.3,9.2 M8.7,6.3 C9.8,5.9 11.2,5.9 12.4,6.4 M8.7,9.2 C9.8,8.8 11.2,8.8 12.4,9.3", duo = true),
    Scroll("M4,2 H12 V14 H4 Z M6,5 H10 M6,8 H10 M6,11 H9", duo = true),
    Search("M7,2 A5,5 0 1 1 6.99,2 Z M10.7,10.7 L14.5,14.5", duo = true),
    Spacing("M5,3 H14 M5,8 H14 M5,13 H14 M2.5,4.5 V11.5 M1,6 L2.5,4.5 L4,6 M1,10 L2.5,11.5 L4,10"),
    Sparkle("M8,1.5 L9.8,6.2 L14.5,8 L9.8,9.8 L8,14.5 L6.2,9.8 L1.5,8 L6.2,6.2 Z", duo = true),
    Stack("M2,5 L8,2 L14,5 L8,8 Z M2,8 L8,11 L14,8 M2,11 L8,14 L14,11", duo = true),
    Sun("M8,5 A3,3 0 1 1 7.99,5 Z M8,1 V2.5 M8,13.5 V15 M1,8 H2.5 M13.5,8 H15 M3,3 L4,4 M12,12 L13,13 M3,13 L4,12 M12,4 L13,3", duo = true),
    Trash("M2.5,4.5 H13.5 M6,4.5 V2.5 H10 V4.5 M4,4.5 L4.8,14 H11.2 L12,4.5 M6.5,7 V11.5 M9.5,7 V11.5", duo = true),

    // No WPF counterpart — drawn in the same 16-unit / 1.6-round style.
    // ComicScreen viewer set, metaphors learned from its icons
    // (crop corners, outward padding arrows, bookmark, camera,
    // expand corners, circular arrow) and redrawn here — never
    // its path data. Crop / Padding / Minus are wired into the
    // native comic viewer; Bookmark, BookmarkAdd, Capture,
    // PinchZoom and Rotate complete the set for features the
    // native viewer does not have yet (page bookmarks, page
    // capture, rotation lock, pinch-zoom toggle) and are
    // intentionally unwired until those features exist.
    // Crop frame, ComicScreen's ic_crop geometry redrawn as strokes
    // (comicscreen/apktool_out/res/drawable/ic_crop.xml, 960-unit
    // filled crop icon, two subpaths): the first subpath is ONE
    // continuous zigzag — top arm (y 240) + vertical bar (x 240)
    // + bottom arm (y 720) + down stub (x 720); the second is the
    // separate top-right corner bracket (x 720, y 240-600 + y 240,
    // x 400-720). The two leave the same gaps as the original
    // (top side x 240-400, right side y 600-720). The previous
    // version stretched both bars full-span and dropped the
    // top-right bracket entirely, so it read as one giant corner.
    // The filled 960 path is NOT pasted here: this set is
    // stroke-only (16-unit box, 1.6 stroke), so the shape is
    // re-drawn from its geometry (÷60), not copied.
    // Lucide crop (ISC), redrawn on the 16-unit grid: two
    // offset corner brackets.
    Crop("M4,1.5 V11 L5.5,12.5 H14.5 M12,14.5 V5 L10.5,3.5 H1.5"),
    // Kept margin after auto-crop (the two crop-pad sliders):
    // the page frame with the kept bands marked — side bands
    // for the horizontal pad, top/bottom bands for the
    // vertical pad. Same 16-unit / 1.6-round line style as
    // Crop; the two are 90-degree rotations of each other,
    // so the axis is visible at a glance.
    MarginH("M3,2.5 H13 V13.5 H3 Z M5.5,2.5 V13.5 M10.5,2.5 V13.5"),
    MarginV("M3,2.5 H13 V13.5 H3 Z M3,5.5 H13 M3,10.5 H13"),
    // Brackets + gap double-arrow (chosen 2026-12-15): two
    // edge lines with the kept distance measured between them.
    // Tabler layout-distribute-vertical (MIT), redrawn on the
    // 16-unit grid: edge lines with the page box between them.
    Padding("M2.7,2.7 V13.3 M13.3,2.7 V13.3 M6,5.3 L7.3,4 H8.7 L10,5.3 V10.7 L8.7,12 H7.3 L6,10.7 Z"),
    Minus("M2.5,8 H13.5"),
    // Lucide pin (ISC), redrawn on the 16-unit grid: pin head,
    // shoulders and needle — book pin-to-top.
    Pin("M5.3,2 H10.7 L10,7.3 L13.3,10.7 H2.7 L6,7.3 Z M8,10.7 V14.7", duo = true),
    // Lucide bookmark (ISC), redrawn on the 16-unit grid.
    Bookmark("M3.3,3.3 L4.7,2 H11.3 L12.7,3.3 V13.3 L11.7,13.9 L8.7,12.2 L7.3,12.2 L4.3,13.9 L3.3,13.3 Z"),
    // Lucide bookmark-check (ISC).
    BookmarkCheck("M3.3,3.3 L4.7,2 H11.3 L12.7,3.3 V13.3 L11.7,13.9 L8.7,12.2 L7.3,12.2 L4.3,13.9 L3.3,13.3 Z M6,6.7 L7.3,8 L10,5.3"),
    // Material bookmarks (Apache-2.0): stacked bookmarks.
    Bookmarks("M5.3,2 H12.7 V13.3 L9,10.7 L5.3,13.3 Z M3.3,4 V14.7 L6,12.7"),
    // Lucide book-open (ISC), redrawn on the 16-unit grid:
    // dual-page toggle (Koma's single-page icon, Aster's pick).
    DualPage("M8,3.3 V14 M13.3,12.7 A1.3,1.3 0 0 0 14.7,11.3 V3.3 A1.3,1.3 0 0 0 13.3,2 L10.7,2 A3.3,3.3 0 0 0 8,3.3 A3.3,3.3 0 0 0 5.3,2 H2.7 A1.3,1.3 0 0 0 1.3,3.3 V11.3 A1.3,1.3 0 0 0 2.7,12.7 H5.3 A3.3,3.3 0 0 1 8,14 A3.3,3.3 0 0 1 10.7,12.7 Z"),
    // Lucide scroll-text (ISC), redrawn on the 16-unit grid:
    // fit-mode row (Koma's webtoon icon, Aster's pick).
    FitPage("M10,8 H6.7 M10,5.3 H6.7 M12.7,11.3 V3.3 A1.3,1.3 0 0 0 11.3,2 H2.7 M5.3,14 H13.3 A1.3,1.3 0 0 0 14.7,12.7 V12 A0.7,0.7 0 0 0 14,11.3 H7.3 A0.7,0.7 0 0 0 6.7,12 V12.7 A1.3,1.3 0 0 1 4,12.7 V3.3 A1.3,1.3 0 0 0 1.3,3.3 V4.7 A0.7,0.7 0 0 0 2,5.3 H4"),
    // Plus centred on the bookmark (x = 7.5, the bookmark's own
    // centre): the old plus sat at x = 9.5, hard against the
    // right edge, so it read as a corner mark, not a centred +.
    BookmarkAdd(
        "M3.5,2 H11.5 V14 L7.5,11 L3.5,14 Z M7.5,4.5 V7.5 M6,6 H9"
    , duo = true),
    Capture(
        "M2,6 H4 L5.5,4 H10.5 L12,6 H14 V13 H2 Z " +
            "M8,7.5 A2,2 0 1 1 7.99,7.5 Z"
    , duo = true),
    PinchZoom(
        "M6,6 L2.5,2.5 M2.5,2.5 H5.5 M2.5,2.5 V5.5 " +
            "M10,10 L13.5,13.5 M13.5,13.5 H10.5 M13.5,13.5 V10.5 " +
            "M10,6 L13.5,2.5 M13.5,2.5 H10.5 M13.5,2.5 V5.5 " +
            "M6,10 L2.5,13.5 M2.5,13.5 H5.5 M2.5,13.5 V10.5"
    ),
    // Refresh arrow, fixed: the arc runs 270 degrees clockwise
    // from east to north, so at its end (8, 2.8) it travels
    // EAST — the arrowhead must point east, with its wings
    // WEST of the tip. The old wings sat east of the tip
    // (10.2, 1.2 / 10.2, 4.6), a west-pointing chevron floating
    // outside the arc, which is why the icon rendered as a
    // bare C with a detached tick at its top right.
    // Material screen_rotation (Apache-2.0), redrawn as strokes
    // on the 16-unit grid: tilted screen outline + rotation arc.
    Rotate("M8,2.2 L13.8,8 L8,13.8 L2.2,8 Z M11.5,1.8 A6.5,6.5 0 0 1 14.2,4.5 M14.2,2.2 L14.2,4.5 L11.9,4.5"),
    Gear(
        "M6.34,3.98 L6.98,2.19 L9.02,2.19 L9.66,3.98 L11.38,3.17 L12.83,4.62 " +
            "L12.02,6.34 L13.81,6.98 L13.81,9.02 L12.02,9.66 L12.83,11.38 L11.38,12.83 " +
            "L9.66,12.02 L9.02,13.81 L6.98,13.81 L6.34,12.02 L4.62,12.83 L3.17,11.38 " +
            "L3.98,9.66 L2.19,9.02 L2.19,6.98 L3.98,6.34 L3.17,4.62 L4.62,3.17 Z " +
            "M8,5.9 A2.1,2.1 0 1 1 7.99,5.9 Z"
    , duo = true),
    Warning("M8,2.8 L14.5,13.5 H1.5 Z M8,6.2 V9.4 M8,11.35 A0.75,0.75 0 1 1 7.99,11.35 Z", duo = true)
}

private fun parseIconPath(data: String): Path =
    runCatching { IconPathParser.parse(data) }
        .getOrElse { Path() }

/**
 * Draws one of the [AppIconKind] paths. [filled] fills instead of
 * stroking (the Windows `IcoFill` style, e.g. the favorite heart).
 */
@Composable
fun AppIcon(
    kind: AppIconKind,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    filled: Boolean = false,
    strokeWidth: Float = 1.6f
) {
    val path = remember(kind) { parseIconPath(kind.data) }
    Canvas(modifier.size(size)) {
        val scale = this.size.width / 16f
        // Pivot must be explicit: DrawTransform.scale defaults to the
        // canvas CENTER, which flings the 16-unit glyph off the top-left
        // (small icons shift and clip, large ones vanish entirely).
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            if (filled) {
                drawPath(path, color = tint)
            } else {
                // Duotone: a soft wash of the tint inside closed shapes
                // keeps the line icons from looking bare.
                if (kind.duo) {
                    drawPath(path, color = tint.copy(alpha = 0.20f))
                }
                drawPath(
                    path,
                    color = tint,
                    style = Stroke(
                        width = strokeWidth,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

/**
 * The reader-theme (contrast) icon: a stroked circle with a filled
 * half — the drawn form of the ◑ glyph the theme button used before.
 */
@Composable
fun ContrastIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    val circle = remember { parseIconPath("M8,1.5 A6.5,6.5 0 1 1 7.99,1.5 Z") }
    val half = remember { parseIconPath("M8,1.5 A6.5,6.5 0 0 1 8,14.5 Z") }
    Canvas(modifier.size(size)) {
        val scale = this.size.width / 16f
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            drawPath(half, color = tint)
            drawPath(
                circle,
                color = tint,
                style = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
