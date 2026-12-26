package com.drbaysinger.onionfinder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drbaysinger.onionfinder.views.EyeView

private const val MAX_ZOOM = 40f

@Composable
fun EyeButton(bulgarian: Boolean, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, enabled = enabled) { Text(if (bulgarian) "Изгледи за окото" else "Views for the eye") }

/** Low screens get the choices on the left, so that the picture stays large. */
@Composable
fun EyeScreen(eye: EyeState, bulgarian: Boolean, onView: (EyeView) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) Row {
            Column(Modifier.width(250.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) { Choices(eye, bulgarian, onView, onClose) }
            Picture(eye, bulgarian, Modifier.weight(1f).fillMaxHeight())
        } else Column {
            Column(Modifier.padding(horizontal = 12.dp)) { Choices(eye, bulgarian, onView, onClose) }
            Picture(eye, bulgarian, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun Choices(eye: EyeState, bulgarian: Boolean, onView: (EyeView) -> Unit, onClose: () -> Unit) {
    val current = eye.view as? EyeView.Channel
    TextButton(onClick = onClose) { Text(if (bulgarian) "← Към резултатите" else "← To the results") }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(if (bulgarian) "Тъмни места" else "Dark places", eye.view == EyeView.Dark) { onView(EyeView.Dark) }
        for ((name, shift) in listOf("R" to 16, "G" to 8, "B" to 0, "A" to 24)) Choice(name, current?.shift == shift) { onView(EyeView.Channel(shift, current?.bit)) }
    }
    if (current != null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(if (bulgarian) "Цял канал" else "Whole channel", current.bit == null) { onView(current.copy(bit = null)) }
        for (bit in 0..7) Choice(if (bulgarian) "Бит $bit" else "Bit $bit", current.bit == bit) { onView(current.copy(bit = bit)) }
    }
    val hint = when {
        current == null -> if (bulgarian) "Почти черните места са силно осветени." else "Nearly black places are made much brighter."
        current.bit == 0 -> if (bulgarian) "Най-младшият бит. При обикновена снимка прилича на шум." else "The lowest bit. In an ordinary photo it looks like noise."
        current.shift == 24 -> if (bulgarian) "Прозрачност. Бяло значи плътно." else "Transparency. White means solid."
        else -> ""
    }
    val reduced = if (eye.reduced <= 1) "" else if (bulgarian) "Картинката е голяма и е показана ${eye.reduced} пъти по-малка." else "The image is large and is shown ${eye.reduced} times smaller."
    val text = listOf(hint, reduced).filter { it.isNotEmpty() }.joinToString(" ")
    if (text.isNotEmpty()) Text(text, color = HeaderColors.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected = selected, onClick = onClick, label = { Text(text) })

/** Two fingers zoom and move, a double tap returns to the whole picture. The zoom stays when the view changes. */
@Composable
private fun Picture(eye: EyeState, bulgarian: Boolean, modifier: Modifier) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier.clipToBounds().background(HeaderColors.surface)
            .pointerInput(Unit) {
                detectTransformGestures { center, pan, change, _ ->
                    val next = (zoom * change).coerceIn(1f, MAX_ZOOM)
                    val fromMiddle = center - Offset(size.width / 2f, size.height / 2f)
                    val moved = (move - fromMiddle) * (next / zoom) + fromMiddle + pan
                    val limitX = size.width * (next - 1) / 2
                    val limitY = size.height * (next - 1) / 2
                    move = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
                    zoom = next
                }
            }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom = 1f; move = Offset.Zero }) },
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = eye.bitmap
        if (eye.failed) Text(if (bulgarian) "Изгледът не може да се направи." else "The view cannot be made.", color = StatusColors.wrong)
        else if (bitmap == null) CircularProgressIndicator()
        else Image(
            remember(bitmap) { bitmap.asImageBitmap() },
            contentDescription = if (bulgarian) "Изглед на картинката" else "View of the image",
            // Zoomed pixels stay sharp squares.
            filterQuality = if (zoom > 2f) FilterQuality.None else FilterQuality.Low,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = move.x; translationY = move.y },
        )
    }
}
