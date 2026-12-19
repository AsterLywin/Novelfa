# Modular architecture refactor

Branch: `refactor/modular-architecture` (master untouched until merge review).

Goal: move Novelfa infrastructure toward large-project standards (e.g. Mihon):
independent modules with clear boundaries, smaller files, per-module tests,
stable CI. No behavior change during structural phases; every phase compiles
and passes targeted tests before pushing to this branch.

## Phase 1 — split giant reader files (done)
Same package, pure moves (private -> internal where cross-file):
- NativeImageBookViewer.kt 7470 -> 6846 lines; extracted NativeViewerHelpers,
  PdfSearchOverlay, ComicTapAction, ZoomPercentBadge, EndOfSectionCard.
- ReaderScreen.kt 5827 -> 5541 lines; extracted ReaderScreenState,
  ReaderFootnote.
The remaining bulk is one giant composable per file; extracting its UI
sections as parameterized composables is Phase 2.

## Phase 2 — extract composable sections (done)
Dialog sections extracted with explicit parameters/callbacks, guards and
state ownership stay at call sites, UI moved verbatim:
- NativeImageBookViewer.kt 6846 -> 6577; NativeViewerDialogs.kt (444):
  chapters, page-jump, bookmarks, overview, password, crop-save, crop-editor.
- ReaderScreen.kt 5541 -> 5283; ReaderScreenDialogs.kt (384):
  highlight, bookmarks, quotes, archive-choice, font.
Chrome/settings extraction (done):
- NativeImageBookViewer.kt 6577 -> 6125; NativeViewerChrome.kt (656):
  top chrome (overflow menu, Koma panel) + bottom chrome (slider/thumbs,
  buttons, auto-scroll).
- ReaderScreen.kt 5283 -> 4469; ReaderScreenChrome.kt (535): top/bottom
  chrome; ReaderScreenSettingsSheet.kt (578): gear settings panel.
Settings sheet + content extraction (done):
- NativeImageBookViewer.kt 6125 -> 4048; NativeViewerSettingsSheet.kt (546)
  + NativeViewerSettingsSections.kt (1488): native settings sheet in pieces;
  NativeViewerContent.kt (739): strip/paged/horizontal content + thumbs strip.
- ReaderScreen.kt 4469 -> 4011; ReaderScreenContent.kt (632): WebView content,
  page pills, footnote overlay, search/highlight bars, load states;
  ReaderScreenLists.kt (176): chapter list + search-results list.
Phase 2 complete. Remaining bulk in both reader files is the state/logic core
of the giant composables; Phase 3 moves code into Gradle modules.

## Phase 3 — Gradle modules
`:core:domain`, `:core:data`, `:feature:reader`, `:feature:library`,
`:feature:settings`, parsers; app module becomes composition root.

## Rules
- Behavior-preserving moves only; behavior fixes go to master first.
- Compile + targeted tests green per phase; CI green on branch before merge.
- No version bump / APK from this branch until merge decision.
