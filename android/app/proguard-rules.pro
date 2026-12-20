# Task 9 — R8/ProGuard keep rules for the Novelfa release build.
# The release block in app/build.gradle.kts enables minification with
# proguard-android-optimize.txt plus this file; verify with :app:assembleRelease.

# --- Room (entities + DAO + generated impl) ---
-keep class com.novelfa.reader.data.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *

# --- WebView JS bridge: methods called by name from JavaScript ---
-keepclasseswithmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.novelfa.reader.reader.ScrollBridge { *; }

# --- App entry points referenced from AndroidManifest.xml ---
-keep public class com.novelfa.reader.MainActivity
-keep public class com.novelfa.reader.NovelfaApplication
-keep public class com.novelfa.reader.BuildConfig { *; }

# --- Native JNI classes & callbacks (RAR, AVIF, PDFium) ---
-keep class com.novelfa.reader.parser.RarEntry { *; }
-keep class com.novelfa.reader.parser.RarNative { *; }
-keep class com.novelfa.reader.reader.AvifDecoder { *; }
-keep class com.novelfa.reader.reader.PdfiumText { *; }

# vc12 crash: R8 optimization of the giant viewer composition
# read a null State delegate on comic open; keep it unoptimized.
-keep class com.novelfa.reader.reader.NativeImageBookViewerKt { *; }

# vc26 crash (Mahdi, 2026-12-17): opening CBZ/CBR/ZIP/PDF exits
# the app in the minified beta — same shape as the vc12 R8
# giant-viewer-method crash. Keep the whole viewer family
# (incl. lambda classes) and disable R8 optimization, which is
# what miscompiles the ~6k-line composition; shrinking and
# obfuscation stay on.
-dontoptimize
-keep class com.novelfa.reader.reader.NativeImageBookViewerKt$** { *; }
-keep class com.novelfa.reader.reader.NativePageItemKt { *; }
-keep class com.novelfa.reader.reader.NativePageItemKt$** { *; }
-keep class com.novelfa.reader.reader.ZoomableImageKt { *; }
-keep class com.novelfa.reader.reader.ZoomableImageKt$** { *; }
-keep class com.novelfa.reader.reader.PdfReaderRouteKt { *; }
-keep class com.novelfa.reader.reader.PdfReaderRouteKt$** { *; }

# Modular refactor (phase 1/2 file splits): the giant viewer/reader
# compositions now span split facade files (NativeViewerChromeKt,
# NativeViewerContentKt, NativeViewerDialogsKt,
# NativeViewerSettingsSheetKt/SectionsKt, ReaderScreenChromeKt,
# ReaderScreenContentKt, ReaderScreenDialogsKt,
# ReaderScreenSettingsSheetKt, ...). Same vc12/vc26 R8 shape as
# NativeImageBookViewerKt above, so keep the whole split families
# (incl. lambda classes) unobfuscated; -dontoptimize already set.
-keep class com.novelfa.reader.reader.NativeViewer*Kt { *; }
-keep class com.novelfa.reader.reader.NativeViewer*Kt$** { *; }
-keep class com.novelfa.reader.reader.ReaderScreen*Kt { *; }
-keep class com.novelfa.reader.reader.ReaderScreen*Kt$** { *; }
-keep class com.novelfa.reader.reader.PdfNativeReaderKt { *; }
-keep class com.novelfa.reader.reader.PdfNativeReaderKt$** { *; }
-keep class com.novelfa.reader.reader.ComposableSingletons$NativeViewer* { *; }
-keep class com.novelfa.reader.reader.ComposableSingletons$ReaderScreen* { *; }
-keep class com.novelfa.reader.reader.ComposableSingletons$NativeImageBookViewer* { *; }
