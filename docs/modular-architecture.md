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

## Phase 2 — extract composable sections
Top/bottom chrome, settings sheets, dialogs, strip/paged content from the
two giant composables, each with explicit parameters and no captured state.

## Phase 3 — Gradle modules
`:core:domain`, `:core:data`, `:feature:reader`, `:feature:library`,
`:feature:settings`, parsers; app module becomes composition root.

## Rules
- Behavior-preserving moves only; behavior fixes go to master first.
- Compile + targeted tests green per phase; CI green on branch before merge.
- No version bump / APK from this branch until merge decision.
