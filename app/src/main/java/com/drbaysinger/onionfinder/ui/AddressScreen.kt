package com.drbaysinger.onionfinder.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drbaysinger.onionfinder.onion.OnionAddress
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.onion.OnionResult

private const val MAX_INPUT = 2000 // a huge paste must not freeze the screen

/** The same colours in both tabs. */
object StatusColors {
    val good = Color(0xFF7FD1A0)
    val warning = Color(0xFFF0BE6A)
    val wrong = Color(0xFFFF8A80)
}

@Composable
fun AddressScreen(input: String, onInput: (String) -> Unit, bulgarian: Boolean) {
    val context = LocalContext.current
    val result = remember(input) { OnionAddress.check(input) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = input,
            onValueChange = { onInput(it.take(MAX_INPUT)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (bulgarian) ".onion адрес" else ".onion address") },
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 15.sp),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val pasted = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
                if (pasted != null) onInput(pasted.toString().take(MAX_INPUT))
            }) { Text(if (bulgarian) "Постави" else "Paste") }
            TextButton(onClick = { onInput("") }, enabled = input.isNotEmpty()) {
                Text(if (bulgarian) "Изчисти" else "Clear")
            }
        }
        if (result != null) ResultText(result, bulgarian)
    }
}

@Composable
private fun ResultText(result: OnionResult, bulgarian: Boolean) {
    val color = when (result.check) {
        OnionCheck.Valid -> StatusColors.good
        OnionCheck.OldV2, is OnionCheck.WrongLength -> StatusColors.warning
        else -> StatusColors.wrong
    }
    Text(describe(result.check, bulgarian), color = color, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    if (result.check == OnionCheck.NotOnion) return

    // What was checked, with the characters that are not allowed marked.
    val bad = (result.check as? OnionCheck.BadCharacters)?.characters?.map { it.position }?.toSet().orEmpty()
    Text(
        buildAnnotatedString {
            if (result.subdomain.isNotEmpty()) append(result.subdomain + ".")
            result.address.codePoints().toArray().forEachIndexed { index, code ->
                val style = if (index + 1 in bad) SpanStyle(color = HeaderColors.background, background = StatusColors.wrong) else SpanStyle(color = HeaderColors.text)
                withStyle(style) { append(String(Character.toChars(code))) }
            }
            append(".onion")
        },
        color = HeaderColors.muted,
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
    )
    if (result.check == OnionCheck.Valid && result.hasUncheckedPart) {
        Text(
            if (bulgarian) "Проверени са само 56-те знака. Грешка в поддомейна или в пътя след адреса не може да се познае."
            else "Only the 56 characters were checked. A mistake in the subdomain or in the path after the address cannot be detected.",
            color = HeaderColors.muted,
            fontSize = 14.sp,
        )
    }
}
