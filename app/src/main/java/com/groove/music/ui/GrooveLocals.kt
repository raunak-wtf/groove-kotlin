package com.groove.music.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.groove.music.AppContainer

val LocalOffline = staticCompositionLocalOf { false }

val LocalGrooveContainer = staticCompositionLocalOf<AppContainer> {
    error("Groove container unavailable")
}
