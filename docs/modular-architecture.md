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

## Phase 3 — Gradle modules (done locally, push pending binary route)
Module graph (packages unchanged; only file placement moved):
- `:core:domain` (pure Kotlin/JVM): domain + model + SectionPosition + PinGate.
- `:core:common` (Android, namespace com.novelfa.reader): resources, assets,
  DiagLog, findActivity, generated ui-fonts task.
- `:core:parser`: parser engine + jniLibs + PdfiumLock; depends domain+common.
- `:core:data`: Room/DataStore/backup/import + Collection/Pin/RankHook/
  SupportTracker + AppDb; depends domain+common+parser.
- `:core:ui`: theme/particles/celebrations + PinDialog + SupportDialog +
  BundleScreen; depends domain+common+data+parser.
- `:feature:reader` / `:feature:library` (+widget) / `:feature:settings`:
  depend on core modules only, never on each other.
- `:app`: composition root (MainActivity, NavGraph, Application, routes).
Cross-module `internal` declarations became public (same behavior, wider API).
Verified: :app:compileBetaDebugKotlin + compileBetaReleaseKotlin green;
targeted unit tests green (PrefsRankBridgeTest, XpRankTest).
Push note: ~161 moved .kt files plus binary res/assets/jniLibs cannot go
through the text push-files tool (no deletions, no binaries); needs a real
git push or browser upload so old paths are deleted, not duplicated.

## Rules
- Behavior-preserving moves only; behavior fixes go to master first.
- Compile + targeted tests green per phase; CI green on branch before merge.
- No version bump / APK from this branch until merge decision.

## Post-phase-3 audit fixes (2026-12-19)
- README logo paths + project tree updated to module layout;
  docs/theme-category-order.md path updated to :core:domain.
- Temporary apply-phase3 workflow removed from the tree.
- Dependency hygiene: unused deps dropped (common->domain, coil in
  data/ui, parser in feature:library/settings, zip4j in parser);
  direct deps added where use was transitive-only (pdfium in
  data/reader, zip4j + core-ktx + coroutines in reader, coroutines
  in ui/library/settings, core-ktx in ui); project deps and most
  external libs are `implementation`. Remaining `api`: Compose
  ui/material3 + BOM (types in public signatures) and Room runtime
  (annotations/entities read by consumers).
- R8 keeps extended to split facades: NativeViewer*Kt,
  ReaderScreen*Kt, PdfNativeReaderKt (incl. lambda classes).
- Stale jniLibs comments now point at core/parser/src/main/jniLibs
  (native C sources remain in app/src/main/cpp).
- CI now runs unit tests + lint for every module, not only :app
  (workflow files cannot be pushed by the GitHub App tool; the
  updated ci.yml must land via browser/archive route).
- Known deliberate widening: ~107 `internal` + 15 `private`
  declarations became public across module boundaries during
  phase 3; re-internalizing is optional future work, behavior is
  unchanged.

## Test modularization + re-internalization (2026-12-20)
- Unit tests moved from `:app` to owning modules by subject:
  `:core:domain` 9, `:core:common` 1 (StringsTest),
  `:core:parser` 26, `:core:data` 24, `:core:ui` 3,
  `:feature:reader` 25 (+ShadowPdfiumText helper),
  `:feature:library` 6, `:feature:settings` 0 (its subjects live
  in `:core:data`; SettingsViewModel/Route are covered by the
  app smoke UI test). Test resources `book1` moved to
  `:core:parser`. Three cross-module test methods were split to
  their owning module (ReaderThemeResolveTest, BundleFormatFilterTest,
  RarBook in-place sniff -> InPlaceTest); total `@Test` count
  unchanged. `InMemoryRankPrefs` is shared via `:core:domain`
  java-test-fixtures; `SettingsTestFakes` lives in `:core:data`
  tests (all consumers are there).
- `:app` keeps 15 composition-root / cross-module tests:
  ModularSmoke(+Ui), NavGraph/MainActivity e2e
  (ImportNavigation, ImportSendMultiple, InstantReadNavigation,
  OpenExternal, LibrarySearchKeyboard, ReaderAudit),
  NovelfaApplication-bound (BackupRoundTrip, BundleRepository,
  PdfSearchOverlay, Celebration, RankIconAlignment),
  Scaffold (Routes), Upstream136Port (spans data/domain/library/reader).
- CI already enumerated every module's test + lint tasks; no
  workflow change was needed for the move.
- Re-internalization: audited 586 top-level + nested-type
  declarations in non-app modules. 256 are now `internal` and
  28 `private` (only used within their module/file; compile of
  main + tests + beta debug/release is the proof). 302 remain
  public: 272 named-used from another module or referenced from
  XML/ProGuard (JNI/JS-bridge keeps), 29 compile-proven exposed
  in a public API signature / interface member, 1 local class
  (visibility inapplicable). Members of remaining public types
  stay public (override/API surface); members of internalized
  types are effectively module-hidden.
