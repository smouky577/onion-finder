package com.drbaysinger.onionfinder.ui

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.drbaysinger.onionfinder.hide.HideError
import com.drbaysinger.onionfinder.hide.HideMethod
import com.drbaysinger.onionfinder.hide.PageElement
import com.drbaysinger.onionfinder.hide.PageImage
import com.drbaysinger.onionfinder.hide.Secret
import com.drbaysinger.onionfinder.hide.Verdict
import com.drbaysinger.onionfinder.onion.OnionCheck

@Composable
fun HideScreen(bulgarian: Boolean, model: HideViewModel = viewModel()) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    fun toast(bg: String, en: String) = Toast.makeText(context, if (bulgarian) bg else en, Toast.LENGTH_SHORT).show()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.open(uri) }
    val newName = model.newName()
    val type = if (newName.endsWith(".html") || newName.endsWith(".htm")) "text/html" else if (newName.endsWith(".txt")) "text/plain" else "application/octet-stream"
    val saver = rememberLauncherForActivityResult(remember(type) { ActivityResultContracts.CreateDocument(type) }) { uri -> if (uri != null) model.save(uri) }

    // Outside the list, so that closing a choice returns to the same place.
    val list = rememberLazyListState()
    val page = model.page
    val zoneImage = model.zoneImage
    when (model.choosing) {
        Choosing.ELEMENT -> if (page != null) {
            ElementList(page.elements, bulgarian, { model.method == HideMethod.ONCLICK && it.hasClick }, model::take) { model.choose(null) }
            return
        }
        Choosing.IMAGE -> if (page != null) {
            ElementList(page.images, bulgarian, { it.hasZones || model.work != null }, { model.take(it) }) { model.stop(); model.choose(null) }
            return
        }
        Choosing.ZONE -> if (zoneImage != null) {
            ZoneScreen(zoneImage, model.zone, bulgarian, model::resize, model::mark) { model.choose(null) }
            return
        }
        null -> Unit
    }
    val idle = model.work == null

    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = model.input,
                    onValueChange = model::type,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = idle,
                    label = { Text(if (bulgarian) "Адрес или текст за скриване" else "Address or text to hide") },
                    maxLines = 5,
                    // Other keyboards correct words and put a space after a dot, which breaks an address.
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                )
                SecretStatus(model.secret, bulgarian)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = idle, onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.let { model.type(it.toString()) }
                    }) { Text(if (bulgarian) "Постави" else "Paste") }
                    TextButton(onClick = { model.type("") }, enabled = idle && model.input.isNotEmpty()) { Text(if (bulgarian) "Изчисти" else "Clear") }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Title(if (bulgarian) "Къде" else "Where")
                Button(enabled = idle, onClick = {
                    focus.clearFocus()
                    try { picker.launch(arrayOf("text/*", "application/xhtml+xml", "application/xml", "application/octet-stream")) }
                    catch (_: ActivityNotFoundException) { toast("Няма приложение за избор на файл", "There is no app for choosing a file") }
                }) { Text(if (bulgarian) "Избери HTML или текст" else "Choose HTML or text") }
                OutlinedTextField(
                    value = model.link,
                    onValueChange = { model.link = it.replace("\n", "").take(4000) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = idle,
                    label = { Text(if (bulgarian) "или https:// линк" else "or an https:// link") },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (model.link.isNotBlank()) { focus.clearFocus(); model.download() } }),
                )
                OutlinedButton(onClick = { focus.clearFocus(); model.download() }, enabled = idle && model.link.isNotBlank()) { Text(if (bulgarian) "Свали копие" else "Download a copy") }
                Hint(
                    if (bulgarian) "Оригиналът не се променя: записва се нов файл. Сайтът на линка ще види IP адреса на телефона."
                    else "The original does not change: a new file is saved. The site of the link will see the IP address of the phone.",
                )
                model.sourceError?.let { Text(describe(it, bulgarian), color = StatusColors.wrong, fontSize = 16.sp) }
                if (page != null) Text(
                    listOf(model.name, if (page.isHtml) "HTML" else if (bulgarian) "текст" else "text", formatSize(page.size, bulgarian)).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = StatusColors.good, fontSize = 15.sp,
                )
            }
        }
        if (page != null) {
            item {
                Column {
                    Title(if (bulgarian) "Как" else "How")
                    val methods = if (page.isHtml) HideMethod.entries else listOf(HideMethod.WHITESPACE)
                    for (method in methods) {
                        val address = method == HideMethod.ONCLICK || method == HideMethod.AREA
                        val possible = !address || model.secret.link != null
                        MethodRow(method, model.method == method, idle && possible, possible, bulgarian) { model.use(method) }
                    }
                }
            }
            if (model.method == HideMethod.DATA || model.method == HideMethod.ONCLICK) item {
                val taken = model.method == HideMethod.ONCLICK && model.element?.hasClick == true
                Choice(model.element, idle, if (bulgarian) "Избери елемент" else "Choose an element", bulgarian, if (taken) describe(HideError.TAKEN, bulgarian) else null) { model.choose(Choosing.ELEMENT) }
            }
            if (model.method == HideMethod.AREA) item {
                Column {
                    if (page.images.isEmpty()) Text(if (bulgarian) "В страницата няма картинки." else "There are no images in the page.", color = StatusColors.warning, fontSize = 15.sp)
                    else Choice(zoneImage?.image, idle, if (bulgarian) "Избери картинка" else "Choose an image", bulgarian, null) { model.choose(Choosing.IMAGE) }
                    if (zoneImage != null) {
                        model.zone?.let { Hint((if (bulgarian) "Зона: " else "Zone: ") + "${it.left}, ${it.top} – ${it.right}, ${it.bottom}") }
                        TextButton(onClick = { model.choose(Choosing.ZONE) }, enabled = idle) { Text(if (model.zone == null) (if (bulgarian) "Посочи зоната" else "Mark the zone") else if (bulgarian) "Промени зоната" else "Change the zone") }
                    }
                }
            }
            if (page.canAddBase) item {
                Row(Modifier.fillMaxWidth().clickable(idle) { model.useBase(!model.addBase) }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = model.addBase, onCheckedChange = model::useBase, enabled = idle)
                    Column {
                        Text(if (bulgarian) "Зареждай ги от оригиналния сайт" else "Load them from the original site", color = HeaderColors.text, fontSize = 15.sp)
                        Hint(
                            if (bulgarian) "Картинките и стиловете не са в копието. С отметката се добавя един ред <base> и сайтът вижда кой отваря копието."
                            else "The images and the styles are not in the copy. This adds one <base> line, and the site sees who opens the copy.",
                        )
                    }
                }
            }
            item {
                Button(onClick = { focus.clearFocus(); model.preview() }, enabled = idle && model.ready) { Text(if (bulgarian) "Покажи какво се добавя" else "Show what is added") }
            }
        }
        model.hideError?.let { item { Text(describe(it, bulgarian), color = StatusColors.wrong, fontSize = 16.sp) } }
        if (model.noMemory) item { Text(describe(ImageError.NO_MEMORY, bulgarian), color = StatusColors.wrong, fontSize = 16.sp) }
        val hidden = model.hidden
        if (hidden != null && page != null) {
            item {
                Column {
                    Title(if (bulgarian) "Добавя се" else "Added")
                    val size = formatSize(hidden.additions.sumOf { it.bytes.size }, bulgarian)
                    Hint((if (bulgarian) "Общо $size. Всичко останало е същото." else "$size in total. Everything else is the same.") + if (model.method == HideMethod.WHITESPACE) (if (bulgarian) " · е интервал, → е таб." else " · is a space, → is a tab.") else "")
                }
            }
            items(hidden.additions) { added ->
                Column(Modifier.fillMaxWidth()) {
                    Hint((if (bulgarian) "Ред " else "Line ") + added.line)
                    // The added <base> is code, also when the rest is spaces.
                    val shown = if (added.text.isBlank()) visible(added.text, HideMethod.WHITESPACE) else visible(added.text, HideMethod.COMMENT)
                    Text(shown, color = HeaderColors.text, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // РЕШЕНИЕ (2026-12-26): надписът е само на екрана, точно над „Запази“, а не в самия файл. Причина: да се прочете преди записа.
                    if (page.isHtml) Text(
                        if (bulgarian) "Това е скриване, не защита. Всеки, който погледне кода, може да го намери."
                        else "This is hiding, not protection. Anyone who looks at the code can find it.",
                        color = StatusColors.warning, fontSize = 15.sp,
                    )
                    Button(enabled = idle, onClick = {
                        try { saver.launch(newName) } catch (_: ActivityNotFoundException) { toast("Няма приложение за запис на файл", "There is no app for saving a file") }
                    }) { Text(if (bulgarian) "Запази" else "Save") }
                }
            }
        }
        model.saveError?.let { item { Text(describe(it, bulgarian), color = StatusColors.wrong, fontSize = 16.sp) } }
        model.verdict?.let { item { Text(describe(it, bulgarian), color = if (it == Verdict.SAME) StatusColors.good else StatusColors.warning, fontSize = 16.sp) } }
        model.work?.let { work ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(describe(work, model.percent, bulgarian), color = HeaderColors.text, fontSize = 15.sp)
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), trackColor = HeaderColors.surface)
                    if (work != HideWork.SAVING) OutlinedButton(onClick = model::stop) { Text(if (bulgarian) "Спри" else "Stop") }
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, color = HeaderColors.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)

@Composable
private fun SecretStatus(secret: Secret, bulgarian: Boolean) {
    val wrong = secret.wrong
    when {
        secret.text.isEmpty() -> Unit
        wrong != null -> Text(describe(wrong, bulgarian), color = StatusColors.wrong, fontSize = 15.sp)
        secret.hasOnion -> Text(describe(OnionCheck.Valid, bulgarian), color = StatusColors.good, fontSize = 15.sp)
        secret.text.length < Secret.SHORT -> Text(
            if (bulgarian) "Текст под ${Secret.SHORT} знака може да не се намери после." else "A text under ${Secret.SHORT} characters may not be found later.",
            color = StatusColors.warning, fontSize = 15.sp,
        )
    }
}

@Composable
private fun MethodRow(method: HideMethod, selected: Boolean, enabled: Boolean, possible: Boolean, bulgarian: Boolean, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(title(method, bulgarian), color = if (possible) HeaderColors.text else HeaderColors.muted, fontSize = 15.sp)
            Hint(if (possible) explain(method, bulgarian) else describe(HideError.NOT_ADDRESS, bulgarian))
        }
    }

@Composable
private fun Choice(chosen: PageElement?, enabled: Boolean, button: String, bulgarian: Boolean, problem: String?, onChoose: () -> Unit) = Column {
    if (chosen != null) Text((if (bulgarian) "Ред ${chosen.line}: " else "Line ${chosen.line}: ") + chosen.label, color = HeaderColors.text, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
    if (problem != null) Text(problem, color = StatusColors.wrong, fontSize = 15.sp)
    OutlinedButton(onClick = onChoose, enabled = enabled) { Text(button) }
}

/** What can be chosen in the page, as it is written in the code. */
@Composable
private fun <T : PageElement> ElementList(all: List<T>, bulgarian: Boolean, taken: (T) -> Boolean, onChoose: (T) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var filter by rememberSaveable { mutableStateOf("") }
    val shown = remember(all, filter) { if (filter.isBlank()) all else all.filter { it.label.contains(filter.trim(), ignoreCase = true) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        item {
            Column {
                TextButton(onClick = onClose) { Text(if (bulgarian) "← Назад" else "← Back") }
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it.take(200) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (bulgarian) "Търси по текст или таг" else "Search by text or tag") },
                )
                if (shown.isEmpty()) Hint(if (bulgarian) "Няма такъв елемент." else "There is no such element.")
            }
        }
        items(shown) { element ->
            val free = !taken(element)
            Column(Modifier.fillMaxWidth().clickable(free) { onChoose(element) }.padding(vertical = 10.dp)) {
                Hint((if (bulgarian) "Ред " else "Line ") + element.line + if (element is PageImage && element.width > 0 && element.height > 0) " · ${element.width}×${element.height}" else "")
                Text(element.label, color = if (free) HeaderColors.text else HeaderColors.muted, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}
