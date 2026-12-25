package com.drbaysinger.onionfinder.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * App name on the left; language flag and "by Dr. Baysinger" on the right. No other buttons here.
 *
 * The same in every app: bar 48 dp, 16 dp from both edges, credit 11 sp, flag 30 x 18 dp, name up to 24 sp.
 * Only the name and its colour differ. All text styles are written out, so the theme of the app cannot change them.
 * [side] is what is missing to 16 dp when the parent already has padding.
 */
@Composable
fun BrandHeader(
    title: String,
    titleColor: Color,
    bulgarian: Boolean,
    onToggleLanguage: () -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
    side: Dp = 16.dp,
    icon: (@Composable () -> Unit)? = null,
) {
    // The font size of the phone, even if the app sets its own text scale.
    val density = Density(LocalDensity.current.density, LocalConfiguration.current.fontScale)
    CompositionLocalProvider(LocalDensity provides density) {
        Row(modifier.fillMaxWidth().height(48.dp).padding(horizontal = side), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Box(Modifier.padding(end = 8.dp)) { icon() }
            BoxWithConstraints(Modifier.weight(1f).padding(end = 8.dp), contentAlignment = Alignment.CenterStart) {
                val measurer = rememberTextMeasurer()
                fun style(size: Float) = TextStyle(color = titleColor, fontSize = size.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                var size = 24f // long names shrink
                while (size > 12f && measurer.measure(title, style(size), softWrap = false, maxLines = 1).size.width > constraints.maxWidth) size -= 0.5f
                BasicText(title, style = style(size), maxLines = 1, softWrap = false)
            }
            BrandFlag(bulgarian, onToggleLanguage)
            Box(Modifier.fillMaxHeight().clickable(role = Role.Button, onClick = onAbout).padding(start = 8.dp), contentAlignment = Alignment.Center) {
                BasicText(
                    "by Dr. Baysinger",
                    style = TextStyle(color = Color(0xFF9AA3B0), fontSize = 11.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.5.sp),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun BrandFlag(bulgarian: Boolean, onClick: () -> Unit) {
    Canvas(
        modifier = Modifier
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (bulgarian) "Език: български" else "Language: English" }
            .padding(vertical = 8.dp)
            .size(width = 30.dp, height = 18.dp)
            .clipToBounds(), // the diagonals of the British flag must not stick out
    ) {
        if (bulgarian) {
            val band = size.height / 3f
            drawRect(Color.White, size = Size(size.width, band))
            drawRect(Color(0xFF00966E), topLeft = Offset(0f, band), size = Size(size.width, band))
            drawRect(Color(0xFFD62612), topLeft = Offset(0f, band * 2f), size = Size(size.width, band))
        } else {
            drawBrandUnionJack()
        }
        drawRect(Color(0xFF3A4250), style = Stroke(width = 1.dp.toPx()))
    }
}

private fun DrawScope.drawBrandUnionJack() {
    val width = size.width
    val height = size.height
    drawRect(Color(0xFF012169))
    val white = Color.White
    val red = Color(0xFFC8102E)
    val whiteSaltire = height * 0.22f
    val redSaltire = height * 0.09f
    drawLine(white, Offset(0f, 0f), Offset(width, height), whiteSaltire, StrokeCap.Butt)
    drawLine(white, Offset(width, 0f), Offset(0f, height), whiteSaltire, StrokeCap.Butt)
    drawLine(red, Offset(0f, 0f), Offset(width, height), redSaltire, StrokeCap.Butt)
    drawLine(red, Offset(width, 0f), Offset(0f, height), redSaltire, StrokeCap.Butt)
    val whiteBar = height * 0.34f
    val redBar = height * 0.18f
    drawRect(white, topLeft = Offset((width - whiteBar) / 2f, 0f), size = Size(whiteBar, height))
    drawRect(white, topLeft = Offset(0f, (height - whiteBar) / 2f), size = Size(width, whiteBar))
    drawRect(red, topLeft = Offset((width - redBar) / 2f, 0f), size = Size(redBar, height))
    drawRect(red, topLeft = Offset(0f, (height - redBar) / 2f), size = Size(width, redBar))
}
