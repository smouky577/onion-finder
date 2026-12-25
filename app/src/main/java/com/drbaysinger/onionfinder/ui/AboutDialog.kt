package com.drbaysinger.onionfinder.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

private const val REVOLUT = "revolut.me/georgi09qc"
private const val BTC_SHORT = "bc1qr84akpfry7sjs6759wwq722fyert9apcarpst6"
private const val BTC_LONG = "bc1p6hp5q20u9t9upsjt7425wgqdrs0cr8wnnlf9atu24z92pzsnq85q62uc8e"

/** The donation text follows the language flag; the payment details are the same in both. */
@Composable
fun AboutDialog(bulgarian: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current

    // The column is as wide as the short BTC address. On a narrow screen the address font shrinks to fit.
    val available = LocalConfiguration.current.screenWidthDp.dp - 80.dp // dialog padding 2x24 + margin 2x16
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, letterSpacing = 0.sp)
    val natural = with(density) { measurer.measure(BTC_SHORT, base, softWrap = false).size.width.toDp() }
    val scale = (available / natural).coerceAtMost(1f)
    val addressStyle = base.copy(fontSize = base.fontSize * scale)
    val columnWidth = natural * scale + 1.dp

    // Low screen (landscape): smaller gaps and the window at the bottom, so nothing needs scrolling.
    val low = LocalConfiguration.current.screenHeightDp < 480

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // РЕШЕНИЕ (2026-12-20): в landscape прозорецът е долу, вместо центриран. Причина: да не закрива името в горната лента.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val margin = with(density) { 8.dp.roundToPx() }
        SideEffect {
            window?.setGravity(if (low) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.CENTER)
            window?.attributes = window?.attributes?.apply { y = if (low) margin else 0 }
        }
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = HeaderColors.surface,
            contentColor = HeaderColors.text,
        ) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = if (low) 10.dp else 20.dp, bottom = if (low) 6.dp else 12.dp).width(columnWidth)) {
                Text(if (bulgarian) "За приложението" else "About", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Spacer(Modifier.height(if (low) 6.dp else 12.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(
                        if (bulgarian) "Дарете на Dr. Baysinger." else "Donate to Dr. Baysinger.",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (bulgarian) "Той обещава да ги изхарчи за курви и бело." else "He promises to spend it on hookers and beer.",
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text("Revolut", fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    CopyLine(REVOLUT, addressStyle, context, bulgarian)
                    Text(
                        if (bulgarian) "BTC адрес" else "BTC address",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    CopyLine(BTC_SHORT, addressStyle, context, bulgarian)
                    CopyLine(BTC_LONG, addressStyle, context, bulgarian)
                }
                // ОТХВЪРЛЕНО (2026-12-20): „ОК“ горе вдясно до заглавието в landscape. Причина: не изглежда добре; стои долу, а празното е свито.
                Text(
                    "OK",
                    color = HeaderColors.accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(role = Role.Button, onClick = onClose)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
    }
}

// РЕШЕНИЕ (2026-12-20): избрано дългият BTC адрес на два реда, първият колкото късия адрес, вместо широк прозорец (90 %) в landscape.
// Причина: двата реда не пречат, стига при клик адресът да се копира правилно.
/** The line break is only on screen; a click on either line copies the whole [value] without it. */
@Composable
private fun CopyLine(value: String, style: TextStyle, context: Context, bulgarian: Boolean) {
    Text(
        value.chunked(BTC_SHORT.length).joinToString("\n"),
        color = HeaderColors.accent,
        style = style,
        softWrap = false,
        modifier = Modifier
            .clickable {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("address", value))
                Toast.makeText(context, if (bulgarian) "Копирано" else "Copied", Toast.LENGTH_SHORT).show()
            }
            .padding(vertical = 3.dp),
    )
}
