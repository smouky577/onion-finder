package com.drbaysinger.onionfinder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val colors = darkColorScheme(
    primary = HeaderColors.accent,
    onPrimary = HeaderColors.background,
    background = HeaderColors.background,
    onBackground = HeaderColors.text,
    surface = HeaderColors.background,
    onSurface = HeaderColors.text,
    onSurfaceVariant = HeaderColors.muted,
)

@Composable
fun OnionFinderApp(bulgarian: Boolean, onToggleLanguage: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var about by rememberSaveable { mutableStateOf(false) }

    MaterialTheme(colorScheme = colors) {
        Column(Modifier.fillMaxSize().background(HeaderColors.background).safeDrawingPadding()) {
            TopBar("Onion Finder", bulgarian, onToggleLanguage) { about = true }
            PrimaryTabRow(selectedTabIndex = tab) {
                val titles = if (bulgarian) listOf("Адрес", "Картинка") else listOf("Address", "Image")
                titles.forEachIndexed { index, title ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        unselectedContentColor = HeaderColors.muted,
                        text = { Text(title, fontSize = 15.sp) },
                    )
                }
            }
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (tab == 0) AddressScreen(bulgarian) else ImageScreen(bulgarian)
            }
        }
    }
    // Outside the theme on purpose: its taller lines make the window cover the app name in landscape.
    if (about) AboutDialog(bulgarian) { about = false }
}

// Phase 1 of PLAN.md goes here.
@Composable
private fun AddressScreen(bulgarian: Boolean) {
    Text(
        if (bulgarian) "Тук ще се проверява дали един .onion адрес е цял и без грешка."
        else "This is where a .onion address will be checked for being complete and free of mistakes.",
        color = HeaderColors.muted,
        fontSize = 15.sp,
    )
}

// Phases 2 and 3 of PLAN.md go here.
@Composable
private fun ImageScreen(bulgarian: Boolean) {
    Text(
        if (bulgarian) "Тук ще се търсят скрити адреси, линкове и текст в картинка."
        else "This is where an image will be searched for hidden addresses, links and text.",
        color = HeaderColors.muted,
        fontSize = 15.sp,
    )
}
