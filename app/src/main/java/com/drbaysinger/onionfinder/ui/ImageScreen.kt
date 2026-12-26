package com.drbaysinger.onionfinder.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.scan.Certainty
import com.drbaysinger.onionfinder.scan.FileType
import com.drbaysinger.onionfinder.scan.Finding
import com.drbaysinger.onionfinder.scan.FoundBytes

private const val MAX_ON_SCREEN = 600
private const val MAX_POSSIBLE = 200

/** [onSearch] opens a found link in the "Link" tab. */
@Composable
fun ImageScreen(bulgarian: Boolean, onSearch: (String) -> Unit, model: ImageViewModel = viewModel()) {
    val context = LocalContext.current
    fun toast(bg: String, en: String) = Toast.makeText(context, if (bulgarian) bg else en, Toast.LENGTH_SHORT).show()

    // OpenDocument gives the original bytes. The photo picker may remove data from the photo.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.open(uri) }
    val save = rememberFoundSaver(bulgarian)
    val state = model.state
    var showPossible by rememberSaveable { mutableStateOf(false) }
    var showLinks by rememberSaveable { mutableStateOf(false) }
    // Outside the list, so that closing the views returns to the same image.
    val list = rememberLazyListState()
    model.eyes.eye?.let { eye ->
        EyeScreen(eye, bulgarian, model.eyes::show, model.eyes::close)
        return
    }

    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state is ImageState.Running) {
                    Text(if (bulgarian) "Търся… ${state.percent} %" else "Searching… ${state.percent} %", color = HeaderColors.text, fontSize = 15.sp)
                    LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth(), trackColor = HeaderColors.surface)
                    OutlinedButton(onClick = model::stop) { Text(if (bulgarian) "Спри" else "Stop") }
                } else {
                    Button(onClick = {
                        showPossible = false
                        showLinks = false
                        // Any file: an image may have a wrong name on purpose.
                        try { picker.launch(arrayOf("image/*", "application/octet-stream", "text/*", "application/xhtml+xml", "application/xml", "application/javascript")) }
                        catch (_: ActivityNotFoundException) { toast("Няма приложение за избор на файл", "There is no app for choosing a file") }
                    }) { Text(if (bulgarian) "Избери картинка или текст" else "Choose an image or a text") }
                }
            }
        }
        when (state) {
            ImageState.Idle -> item {
                Hint(
                    if (bulgarian) "Търси адреси, линкове и текст във файла на картинката и в пикселите, QR и баркодове. Може и в запазена HTML страница или текстов файл. Файлът не се качва никъде."
                    else "Searches the image file and the pixels for addresses, links and text, and for QR codes and barcodes. Also searches a saved HTML page or a text file. The file is not uploaded anywhere.",
                )
            }
            is ImageState.Running -> Unit
            is ImageState.Failed -> item { Text(describe(state.error, bulgarian), color = StatusColors.wrong, fontSize = 16.sp) }
            is ImageState.PageDone -> {
                val report = state.report
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Hint(listOf(state.name, kindOf(report, bulgarian), formatSize(state.size, bulgarian)).filter { it.isNotEmpty() }.joinToString(" · "))
                        if (report.limited) Text(tooMuch(bulgarian), color = StatusColors.warning, fontSize = 14.sp)
                        summary(report.findings, bulgarian)?.let { Text(it, color = HeaderColors.text, fontSize = 16.sp) }
                        if (report.embedded.isNotEmpty()) DrawnTextNote(bulgarian)
                    }
                }
                findings(report.findings, bulgarian, showPossible, { showPossible = !showPossible }, { save(it, state.name) }, onSearch)
                if (report.embedded.isNotEmpty()) {
                    item { ImagesTitle(report.embedded.size, bulgarian) }
                    embeddedImages(report.embedded, report.findings, bulgarian, true, model.eyes)
                }
                ordinaryLinks(report.links, bulgarian, showLinks, { showLinks = !showLinks }, onSearch)
            }
            is ImageState.Done -> {
                val report = state.report
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Hint(listOf(state.name, report.type?.title.orEmpty(), formatSize(state.data.size, bulgarian)).filter { it.isNotEmpty() }.joinToString(" · "))
                        warnings(report, bulgarian).forEach { Text(it, color = StatusColors.warning, fontSize = 14.sp) }
                        summary(report.findings, bulgarian)?.let { Text(it, color = HeaderColors.text, fontSize = 16.sp) }
                        notChecked(report, bulgarian)?.let { Hint(it) }
                        if (report.codesChecked) {
                            EyeButton(bulgarian) { model.eyes.open(state.data) }
                        }
                    }
                }
                findings(report.findings, bulgarian, showPossible, { showPossible = !showPossible }, { save(it, state.name) }, onSearch)
            }
        }
    }
}
