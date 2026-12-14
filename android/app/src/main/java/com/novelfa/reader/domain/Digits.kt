package com.novelfa.reader.domain

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/**
 * Language-matched digits (upstream 1.3.6 parity): in the Persian
 * UI every number shows Persian digits (۱۲۳), in English Latin
 * (123) — including the PDF/comic/text page indicators. Version
 * strings, names like EPUB3 and file paths are never passed
 * through here, so they stay untouched.
 */
fun String.localizedDigits(persian: Boolean): String {
    if (!persian) return this
    val sb = StringBuilder(length)
    for (c in this) {
        sb.append(if (c in '0'..'9') '۰' + (c - '0') else c)
    }
    return sb.toString()
}

fun Int.localizedDigits(persian: Boolean): String =
    toString().localizedDigits(persian)

/** True when the current UI locale is Persian. */
@Composable
fun rememberPersianUi(): Boolean =
    LocalConfiguration.current.locales[0]?.language == "fa"
