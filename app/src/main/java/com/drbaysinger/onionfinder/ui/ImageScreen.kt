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
import com.drbaysinger.onionfinder.views.EyeView

private const val MAX_ON_SCREEN = 600
private const val MAX_POSSIBLE = 200

@Composable
fun ImageScreen(bulgarian: Boolean, model: ImageViewModel = viewModel()) {
    val context = LocalContext.current
    fun toast(bg: String, en: String) = Toast.makeText(context, if (bulgarian) bg else en, Toast.LENGTH_SHORT).show()

    // OpenDocument gives the original bytes. The photo picker may remove data from the photo.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.open(uri) }
    var saving by remember { mutableStateOf<FoundBytes?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val found = saving
        saving = null
        if (uri != null && found != null) model.save(found, uri) { ok -> if (ok) toast("Записано", "Saved") else toast("Не се записа", "Not saved") }
        else if (uri != null) toast("Не се записа, опитай пак", "Not saved, try again")
    }
    val state = model.state
    model.eye?.let { eye ->
        EyeScreen(eye, bulgarian, model::showEye, model::closeEye)
        return
    }
    var showPossible by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state is ImageState.Running) {
                    Text(if (bulgarian) "Търся… ${state.percent} %" else "Searching… ${state.percent} %", color = HeaderColors.text, fontSize = 15.sp)
                    LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth(), trackColor = HeaderColors.surface)
                    OutlinedButton(onClick = model::stop) { Text(if (bulgarian) "Спри" else "Stop") }
                } else {
                    Button(onClick = {
                        showPossible = false
                        // Any file: an image may have a wrong name on purpose.
                        try { picker.launch(arrayOf("image/*", "application/octet-stream")) }
                        catch (_: ActivityNotFoundException) { toast("Няма приложение за избор на файл", "There is no app for choosing a file") }
                    }) { Text(if (bulgarian) "Избери картинка" else "Choose an image") }
                }
            }
        }
        when (state) {
            ImageState.Idle -> item {
                Hint(
                    if (bulgarian) "Търси адреси, линкове и текст във файла на картинката и в пикселите, QR и баркодове. Картинката не се качва никъде."
                    else "Searches the image file and the pixels for addresses, links and text, and for QR codes and barcodes. The image is not uploaded anywhere.",
                )
            }
            is ImageState.Running -> Unit
            is ImageState.Failed -> item { Text(describe(state.error, bulgarian), color = StatusColors.wrong, fontSize = 16.sp) }
            is ImageState.Done -> {
                val report = state.report
                val (possible, clear) = report.findings.partition { it.certainty == Certainty.POSSIBLE }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Hint(listOf(state.name, report.type?.title.orEmpty(), formatSize(state.data.size, bulgarian)).filter { it.isNotEmpty() }.joinToString(" · "))
                        warnings(report, bulgarian).forEach { Text(it, color = StatusColors.warning, fontSize = 14.sp) }
                        summary(report, bulgarian)?.let { Text(it, color = HeaderColors.text, fontSize = 16.sp) }
                        notChecked(report, bulgarian)?.let { Hint(it) }
                        if (report.codesChecked) {
                            OutlinedButton(onClick = { model.showEye(EyeView.Dark) }) { Text(if (bulgarian) "Изгледи за окото" else "Views for the eye") }
                        }
                    }
                }
                val save: (Finding) -> Unit = { finding ->
                    finding.bytes?.let { found ->
                        saving = found
                        val extension = found.type?.extensions?.first() ?: "bin"
                        try { saver.launch("${state.name.substringBeforeLast('.').ifEmpty { "image" }}-found.$extension") }
                        catch (_: ActivityNotFoundException) { toast("Няма приложение за запис на файл", "There is no app for saving a file") }
                    }
                }
                items(clear) { FindingCard(it, bulgarian, save) }
                if (possible.isNotEmpty()) {
                    item {
                        TextButton(onClick = { showPossible = !showPossible }) {
                            val action = if (showPossible) (if (bulgarian) "скрий" else "hide") else (if (bulgarian) "покажи" else "show")
                            Text(if (bulgarian) "Възможно (${possible.size}): $action" else "Possible (${possible.size}): $action")
                        }
                    }
                    if (showPossible) {
                        items(possible.take(MAX_POSSIBLE)) { FindingCard(it, bulgarian, save) }
                        if (possible.size > MAX_POSSIBLE) item { Hint(if (bulgarian) "Показани са първите $MAX_POSSIBLE." else "The first $MAX_POSSIBLE are shown.") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, color = HeaderColors.muted, fontSize = 14.sp)

/** Everything found is plain text: links do not open, files can only be saved. */
@Composable
private fun FindingCard(finding: Finding, bulgarian: Boolean, onSave: (Finding) -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().background(HeaderColors.surface, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val color = when (finding.certainty) {
            Certainty.SURE -> StatusColors.good
            Certainty.PROBABLE -> StatusColors.warning
            Certainty.POSSIBLE -> HeaderColors.muted
        }
        Text(describe(finding.certainty, bulgarian), color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        val bytes = finding.bytes
        val value = if (bytes != null) describe(bytes, bulgarian) else finding.value.take(MAX_ON_SCREEN) + if (finding.value.length > MAX_ON_SCREEN) "…" else ""
        Text(value, color = HeaderColors.text, fontSize = 15.sp, fontFamily = if (finding.onion != null || finding.isLink) FontFamily.Monospace else FontFamily.Default)
        if (finding.onion != null && finding.onion != OnionCheck.Valid) Text(describe(finding.onion, bulgarian), color = StatusColors.warning, fontSize = 14.sp)
        if ((bytes?.type == FileType.JPEG || bytes?.type == FileType.MP4) && finding.steps.isEmpty()) {
            Hint(if (bulgarian) "Някои телефони сами добавят такива данни, например видео към снимката." else "Some phones add such data by themselves, for example a video to the photo.")
        }
        Hint((if (bulgarian) "Къде: " else "Where: ") + describe(finding.place, bulgarian))
        Hint((if (bulgarian) "Как: " else "How: ") + describe(finding.steps, bulgarian))
        TextButton(modifier = Modifier.align(Alignment.End), onClick = {
            if (bytes != null) onSave(finding)
            else {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Onion Finder", finding.value))
                Toast.makeText(context, if (bulgarian) "Копирано" else "Copied", Toast.LENGTH_SHORT).show()
            }
        }) { Text(if (bytes != null) (if (bulgarian) "Запази" else "Save") else (if (bulgarian) "Копирай" else "Copy")) }
    }
}
