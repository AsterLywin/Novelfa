package com.novelfa.reader.domain

/**
 * Smart performance profile + UI modes (upstream SmartEngine
 * parity): turbo = maximum smoothness (particles off), rich =
 * maximum effects, auto = by device capability (low-RAM devices
 * get the turbo treatment). Library/reader UI modes pick the
 * starting layout: compact = list, focus/smart = fullscreen
 * reader.
 */
enum class PerfProfile { AUTO, TURBO, RICH }

enum class LibraryUiMode { STANDARD, COMPACT, SMART }

enum class ReaderUiMode { STANDARD, FOCUS, SMART }

fun perfProfileOf(raw: String?): PerfProfile = when (raw) {
    "turbo" -> PerfProfile.TURBO
    "rich" -> PerfProfile.RICH
    else -> PerfProfile.AUTO
}

fun libraryUiModeOf(raw: String?): LibraryUiMode = when (raw) {
    "compact" -> LibraryUiMode.COMPACT
    "smart" -> LibraryUiMode.SMART
    else -> LibraryUiMode.STANDARD
}

fun readerUiModeOf(raw: String?): ReaderUiMode = when (raw) {
    "focus" -> ReaderUiMode.FOCUS
    "smart" -> ReaderUiMode.SMART
    else -> ReaderUiMode.STANDARD
}

/** Whether theme particles may run under [profile] on this device. */
fun particlesAllowed(profile: PerfProfile, lowRamDevice: Boolean): Boolean =
    when (profile) {
        PerfProfile.TURBO -> false
        PerfProfile.RICH -> true
        PerfProfile.AUTO -> !lowRamDevice
    }
