package com.drbaysinger.onionfinder.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Change these to the colours of the app. */
object HeaderColors {
    val background = Color(0xFF15111C)
    val surface = Color(0xFF231C2E)
    val text = Color(0xFFF3F0F7)
    val muted = Color(0xFFA9A0B8)
    val accent = Color(0xFFC39BF0)
}

/** App name on the left; language flag and "by Dr. Baysinger" on the right. Sizes are in BrandHeader.kt, the same in every app. */
@Composable
fun TopBar(title: String, bulgarian: Boolean, onToggleLanguage: () -> Unit, onAbout: () -> Unit) {
    BrandHeader(title, HeaderColors.accent, bulgarian, onToggleLanguage, onAbout)
}
