package com.novelfa.reader.domain

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/** True when the current UI locale is Persian. */
@Composable
fun rememberPersianUi(): Boolean =
    LocalConfiguration.current.locales[0]?.language == "fa"
