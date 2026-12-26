package com.drbaysinger.onionfinder.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.page.EmbeddedImage
import com.drbaysinger.onionfinder.page.LinkSearch
import com.drbaysinger.onionfinder.page.Stage

private const val MAX_INPUT = 4000

@Composable
fun LinkScreen(bulgarian: Boolean, model: LinkViewModel) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val save = rememberFoundSaver(bulgarian)
    var showPossible by rememberSaveable { mutableStateOf(false) }
    var showLinks by rememberSaveable { mutableStateOf(false) }
    val open = { link: String, viaTor: Boolean ->
        focus.clearFocus()
        showPossible = false
        showLinks = false
        model.open(link, viaTor)
    }
    // Outside the list, so that closing the views returns to the same image.
    val list = rememberLazyListState()
    model.eyes.eye?.let { eye ->
        EyeScreen(eye, bulgarian, model.eyes::show, model.eyes::close)
        return
    }
    val result = model.result
    val progress = model.progress

    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = model.input,
                    onValueChange = { model.input = it.replace("\n", "").take(MAX_INPUT) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = progress == null,
                    label = { Text(if (bulgarian) "Линк към страница, текст или картинка" else "Link to a page, text or image") },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (model.input.isNotBlank()) open(model.input, false) }),
                )
                if (progress != null) {
                    Text(describe(progress, bulgarian), color = HeaderColors.text, fontSize = 15.sp)
                    if (progress.stage == Stage.SEARCHING) LinearProgressIndicator(progress = { progress.number / 100f }, modifier = Modifier.fillMaxWidth(), trackColor = HeaderColors.surface)
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), trackColor = HeaderColors.surface)
                    OutlinedButton(onClick = model::stop) { Text(if (bulgarian) "Спри" else "Stop") }
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { open(model.input, false) }, enabled = model.input.isNotBlank()) { Text(if (bulgarian) "Търси" else "Search") }
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.let { model.input = it.toString().trim().take(MAX_INPUT) }
                    }) { Text(if (bulgarian) "Постави" else "Paste") }
                    TextButton(onClick = { model.input = "" }, enabled = model.input.isNotEmpty()) { Text(if (bulgarian) "Изчисти" else "Clear") }
                }
                Hint(
                    if (bulgarian) "Обикновеният сайт ще види IP адреса на телефона. .onion се сваля само през Orbot. JavaScript не се изпълнява."
                    else "An ordinary site will see the IP address of the phone. .onion is downloaded only through Orbot. JavaScript is not run.",
                )
            }
        }
        model.failure?.let { failure ->
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(describe(failure, bulgarian), color = StatusColors.wrong, fontSize = 16.sp)
                    if (failure.url.isNotEmpty() && failure.url != model.input) Hint(failure.url.take(300))
                }
            }
        }
        if (result == null) return@LazyColumn
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val kind = result.page?.let { kindOf(it, bulgarian) } ?: result.file?.type?.title.orEmpty()
                Hint(listOf(result.url.take(300), kind, formatSize(result.size, bulgarian), if (result.viaTor) (if (bulgarian) "през Tor" else "through Tor") else "").filter { it.isNotEmpty() }.joinToString(" · "))
                notes(result, bulgarian).forEach { Text(it, color = StatusColors.warning, fontSize = 14.sp) }
                if (progress == null) summary(model.findings, bulgarian)?.let { Text(it, color = HeaderColors.text, fontSize = 16.sp) }
                result.file?.let { file -> notChecked(file, bulgarian)?.let { Hint(it) } }
                drawnText(result, bulgarian)?.let { Text(it, color = StatusColors.warning, fontSize = 14.sp) }
                result.image?.let { EyeButton(bulgarian, progress == null) { model.eyes.open(it) } }
            }
        }
        // Links from a page that came through Tor are also opened through Tor.
        val search = { link: String -> open(link, result.viaTor) }
        findings(model.findings, bulgarian, showPossible, { showPossible = !showPossible }, { save(it, it.place.file.ifEmpty { LinkSearch.nameOf(result.url) }) }, search)
        val images = result.page?.images.orEmpty()
        val embedded = result.page?.embedded.orEmpty()
        if (images.isNotEmpty() || embedded.isNotEmpty()) {
            item {
                Column {
                    Text(if (bulgarian) "Картинки в страницата (${images.size + embedded.size})" else "Images in the page (${images.size + embedded.size})", color = HeaderColors.text, fontSize = 16.sp)
                    if (images.isEmpty()) return@Column
                    Hint(if (bulgarian) "Свалят се само избраните, най-много ${LinkSearch.MAX_IMAGES} наведнъж." else "Only the chosen ones are downloaded, at most ${LinkSearch.MAX_IMAGES} at a time.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { model.searchImages() }, enabled = progress == null && model.chosen.isNotEmpty()) {
                            Text(if (bulgarian) "Търси в избраните (${model.chosen.size})" else "Search the chosen (${model.chosen.size})")
                        }
                        TextButton(onClick = model::chooseAll, enabled = progress == null) { Text(if (bulgarian) "Всички" else "All") }
                    }
                }
            }
            items(embedded) { image -> EmbeddedRow(image, model, bulgarian) }
            items(images) { url -> ImageRow(url, model, bulgarian) }
        }
        ordinaryLinks(result.page?.links.orEmpty(), bulgarian, showLinks, { showLinks = !showLinks }, search)
    }

    model.question?.let { question ->
        AlertDialog(
            onDismissRequest = { model.answer(false) },
            title = { Text(if (bulgarian) "Линк без криптиране" else "Link without encryption") },
            text = {
                Text(
                    (if (bulgarian) "Връзката е http://. Други в мрежата могат да видят или променят съдържанието. Да го сваля ли?"
                    else "The connection is http://. Others in the network can see or change the content. Download it?") + "\n\n" + question.url.take(300),
                )
            },
            confirmButton = { TextButton(onClick = { model.answer(true) }) { Text(if (bulgarian) "Свали" else "Download") } },
            dismissButton = { TextButton(onClick = { model.answer(false) }) { Text(if (bulgarian) "Откажи" else "Cancel") } },
        )
    }
}

/** Came with the page, so there is nothing to choose or download. */
@Composable
private fun EmbeddedRow(image: EmbeddedImage, model: LinkViewModel, bulgarian: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Text(image.name, color = HeaderColors.text, fontSize = 15.sp)
        Hint((if (bulgarian) "Вградена в страницата · " else "Inside the page · ") + formatSize(image.data.size, bulgarian))
        Text(checked(model.findings.count { it.place.file == image.name }, bulgarian), color = StatusColors.good, fontSize = 14.sp)
        if (image.opens) EyeButton(bulgarian, model.progress == null) { model.eyes.open(image.data) }
    }
}

/** Only the name and the site: a small picture would have to be downloaded. */
@Composable
private fun ImageRow(url: String, model: LinkViewModel, bulgarian: Boolean) {
    val done = model.images[url]
    val enabled = model.progress == null
    Row(Modifier.fillMaxWidth().clickable(enabled) { model.choose(url) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = url in model.chosen, onCheckedChange = { model.choose(url) }, enabled = enabled)
        Column {
            Text(LinkSearch.nameOf(url).take(100), color = HeaderColors.text, fontSize = 15.sp)
            Hint(Fetcher.parse(url)?.host.orEmpty())
            if (done != null) {
                val text = if (done.error != null) describe(done.error, bulgarian) else checked(done.findings.size, bulgarian)
                Text(text, color = if (done.error != null) StatusColors.wrong else StatusColors.good, fontSize = 14.sp)
                if (done.data != null) EyeButton(bulgarian, enabled) { model.eyes.open(done.data) }
                else if (url in model.notKept) Hint(if (bulgarian) "Паметта не стига за изгледи на толкова картинки. Свали я и я избери в „Картинка“." else "There is not enough memory for views of so many images. Download it and choose it in \"Image\".")
            }
        }
    }
}
