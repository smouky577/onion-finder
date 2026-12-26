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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.drbaysinger.onionfinder.R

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
    val links: LinkViewModel = viewModel()
    var address by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf(false) }

    MaterialTheme(colorScheme = colors) {
        Column(Modifier.fillMaxSize().background(HeaderColors.background).safeDrawingPadding()) {
            TopBar(stringResource(R.string.app_name), bulgarian, onToggleLanguage) { about = true }
            PrimaryTabRow(selectedTabIndex = tab) {
                val titles = if (bulgarian) listOf("Провери", "Картинка", "Линк", "Скрий") else listOf("Check", "Image", "Link", "Hide")
                titles.forEachIndexed { index, title ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        unselectedContentColor = HeaderColors.muted,
                        // Without the wide margins of the ordinary tab, so that four titles fit on one line.
                    ) { Text(title, Modifier.padding(vertical = 14.dp), fontSize = 15.sp, maxLines = 1, softWrap = false) }
                }
            }
            Box(Modifier.weight(1f)) {
                val search = { link: String -> links.open(link); tab = 2 }
                if (tab == 0) {
                    Box(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { AddressScreen(address, { address = it }, bulgarian) }
                } else if (tab == 1) ImageScreen(bulgarian, search)
                else if (tab == 2) LinkScreen(bulgarian, links)
                else HideScreen(bulgarian)
            }
        }
    }
    // Outside the theme on purpose: its taller lines make the window cover the app name in landscape.
    if (about) AboutDialog(bulgarian) { about = false }
}
