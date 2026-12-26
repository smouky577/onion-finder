package com.drbaysinger.onionfinder.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drbaysinger.onionfinder.R
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.scan.Certainty
import com.drbaysinger.onionfinder.scan.FileType
import com.drbaysinger.onionfinder.scan.Finding
import com.drbaysinger.onionfinder.scan.FoundBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_ON_SCREEN = 600
private const val MAX_POSSIBLE = 200

@Composable
fun Hint(text: String) = Text(text, color = HeaderColors.muted, fontSize = 14.sp)

/** The same list in "Image" and "Link": first the sure and the probable, the rest is folded. */
fun LazyListScope.findings(all: List<Finding>, bulgarian: Boolean, showPossible: Boolean, onToggle: () -> Unit, onSave: (Finding) -> Unit, onSearch: (String) -> Unit) {
    val (possible, clear) = all.partition { it.certainty == Certainty.POSSIBLE }
    items(clear) { FindingCard(it, bulgarian, onSave, onSearch) }
    if (possible.isEmpty()) return
    item { FoldButton(if (bulgarian) "Възможно" else "Possible", possible.size, showPossible, bulgarian, onToggle) }
    if (showPossible) {
        items(possible.take(MAX_POSSIBLE)) { FindingCard(it, bulgarian, onSave, onSearch) }
        if (possible.size > MAX_POSSIBLE) item { Hint(if (bulgarian) "Показани са първите $MAX_POSSIBLE." else "The first $MAX_POSSIBLE are shown.") }
    }
}

fun LazyListScope.ordinaryLinks(links: List<String>, bulgarian: Boolean, show: Boolean, onToggle: () -> Unit, onSearch: (String) -> Unit) {
    if (links.isEmpty()) return
    item { FoldButton(if (bulgarian) "Обикновени линкове" else "Ordinary links", links.size, show, bulgarian, onToggle) }
    if (show) items(links) { link ->
        Card {
            Text(link.take(MAX_ON_SCREEN), color = HeaderColors.text, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
            Buttons(link, link, bulgarian, onSearch)
        }
    }
}

@Composable
private fun FoldButton(title: String, count: Int, open: Boolean, bulgarian: Boolean, onToggle: () -> Unit) = TextButton(onClick = onToggle) {
    val action = if (open) (if (bulgarian) "скрий" else "hide") else (if (bulgarian) "покажи" else "show")
    Text("$title ($count): $action")
}

@Composable
private fun Card(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth().background(HeaderColors.surface, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
) { content() }

/** Everything found is plain text: links do not open by a tap on them, files can only be saved. */
@Composable
private fun FindingCard(finding: Finding, bulgarian: Boolean, onSave: (Finding) -> Unit, onSearch: (String) -> Unit) = Card {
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
    if (bytes != null) Row(Modifier.fillMaxWidth(), Arrangement.End) { TextButton(onClick = { onSave(finding) }) { Text(if (bulgarian) "Запази" else "Save") } }
    else Buttons(finding.value, finding.value.takeIf { (finding.isLink || finding.onion == OnionCheck.Valid) && Fetcher.parse(it) != null }, bulgarian, onSearch)
}

@Composable
private fun Buttons(text: String, link: String?, bulgarian: Boolean, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
        if (link != null) TextButton(onClick = { onSearch(link) }) { Text(if (bulgarian) "Търси и в него" else "Search in it too") }
        TextButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
            Toast.makeText(context, if (bulgarian) "Копирано" else "Copied", Toast.LENGTH_SHORT).show()
        }) { Text(if (bulgarian) "Копирай" else "Copy") }
    }
}

/** Saves a found file where the user chooses. The second argument is the name of the file in which it was found. */
@Composable
fun rememberFoundSaver(bulgarian: Boolean): (Finding, String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(bg: String, en: String) = Toast.makeText(context, if (bulgarian) bg else en, Toast.LENGTH_SHORT).show()
    var saving by remember { mutableStateOf<FoundBytes?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val found = saving
        saving = null
        if (uri != null && found != null) scope.launch { if (write(context, found, uri)) toast("Записано", "Saved") else toast("Не се записа", "Not saved") }
        else if (uri != null) toast("Не се записа, опитай пак", "Not saved, try again")
    }
    return { finding, name ->
        finding.bytes?.let { found ->
            saving = found
            val extension = found.type?.extensions?.first() ?: "bin"
            try { saver.launch("${name.substringBeforeLast('.').ifEmpty { "image" }}-found.$extension") }
            catch (_: ActivityNotFoundException) { toast("Няма приложение за запис на файл", "There is no app for saving a file") }
        }
    }
}

private suspend fun write(context: Context, found: FoundBytes, uri: Uri) = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(uri)!!.use { it.write(found.source, found.start, found.size) }
        true
    } catch (_: Exception) {
        false
    }
}
