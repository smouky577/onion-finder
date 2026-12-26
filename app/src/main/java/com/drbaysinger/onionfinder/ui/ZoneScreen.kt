package com.drbaysinger.onionfinder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.drbaysinger.onionfinder.hide.Zone
import com.drbaysinger.onionfinder.hide.zoneBetween

/** The zone is drawn with a finger. The image fills the screen, but the zone is in the pixels of the page. */
@Composable
fun ZoneScreen(shown: ZoneImage, zone: Zone?, bulgarian: Boolean, onSize: (Int, Int) -> Unit, onZone: (Zone) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) Row {
            Column(Modifier.width(250.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) { Controls(shown, zone, bulgarian, onSize, onClose) }
            Drawing(shown, zone, onZone, Modifier.weight(1f).fillMaxHeight())
        } else Column {
            Column(Modifier.padding(horizontal = 12.dp)) { Controls(shown, zone, bulgarian, onSize, onClose) }
            Drawing(shown, zone, onZone, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun Controls(shown: ZoneImage, zone: Zone?, bulgarian: Boolean, onSize: (Int, Int) -> Unit, onClose: () -> Unit) {
    TextButton(onClick = onClose) { Text(if (bulgarian) "← Назад" else "← Back") }
    val known = shown.width > 0 && shown.height > 0
    if (shown.bitmap == null) Hint(if (bulgarian) "Картинката липсва. Показана е само рамка с нейния размер." else "The image is missing. Only a frame with its size is shown.")
    if (!known) {
        var width by rememberSaveable { mutableStateOf(if (shown.width > 0) shown.width.toString() else "") }
        var height by rememberSaveable { mutableStateOf(if (shown.height > 0) shown.height.toString() else "") }
        val w = width.toIntOrNull() ?: 0
        val h = height.toIntOrNull() ?: 0
        Hint(if (bulgarian) "Размерът не е записан в страницата. Въведи го в пиксели." else "The size is not written in the page. Enter it in pixels.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val digits = KeyboardOptions(keyboardType = KeyboardType.Number)
            OutlinedTextField(width, { width = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f), label = { Text(if (bulgarian) "Ширина" else "Width") }, singleLine = true, keyboardOptions = digits)
            OutlinedTextField(height, { height = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f), label = { Text(if (bulgarian) "Височина" else "Height") }, singleLine = true, keyboardOptions = digits)
        }
        Button(onClick = { onSize(w, h) }, enabled = w > 0 && h > 0) { Text(if (bulgarian) "Покажи рамката" else "Show the frame") }
        return
    }
    Hint(
        if (zone == null) (if (bulgarian) "Начертай зоната с пръст." else "Draw the zone with a finger.")
        else (if (bulgarian) "Зона: " else "Zone: ") + "${zone.left}, ${zone.top} – ${zone.right}, ${zone.bottom} (${shown.width}×${shown.height})",
    )
    Button(onClick = onClose, enabled = zone != null, modifier = Modifier.padding(bottom = 8.dp)) { Text(if (bulgarian) "Готово" else "Done") }
}

@Composable
private fun Drawing(shown: ZoneImage, zone: Zone?, onZone: (Zone) -> Unit, modifier: Modifier) {
    if (shown.width <= 0 || shown.height <= 0) return
    val use by rememberUpdatedState(onZone)
    BoxWithConstraints(modifier.padding(12.dp), contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth / shown.width, maxHeight / shown.height)
        Box(
            Modifier.size(scale * shown.width, scale * shown.height).background(HeaderColors.surface).border(1.dp, HeaderColors.muted)
                .pointerInput(shown) {
                    awaitEachGesture {
                        val down = awaitFirstDown().also { it.consume() }
                        val start = down.position
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            use(zoneBetween(start.x / size.width, start.y / size.height, change.position.x / size.width, change.position.y / size.height, shown.width, shown.height))
                            if (!change.pressed) break
                        }
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (zone != null) {
                        val x = size.width / shown.width
                        val y = size.height / shown.height
                        val corner = Offset(zone.left * x, zone.top * y)
                        val area = Size((zone.right - zone.left) * x, (zone.bottom - zone.top) * y)
                        drawRect(HeaderColors.accent.copy(alpha = 0.35f), corner, area)
                        drawRect(HeaderColors.accent, corner, area, style = Stroke(2.dp.toPx()))
                    }
                },
        ) {
            // The page may show the image in other proportions, so it is stretched in the same way.
            shown.bitmap?.let { bitmap -> Image(remember(bitmap) { bitmap.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        }
    }
}
