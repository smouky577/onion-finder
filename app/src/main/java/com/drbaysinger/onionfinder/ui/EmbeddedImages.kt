package com.drbaysinger.onionfinder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.drbaysinger.onionfinder.page.EmbeddedImage
import com.drbaysinger.onionfinder.scan.Finding

@Composable
fun ImagesTitle(count: Int, bulgarian: Boolean) =
    Text(if (bulgarian) "Картинки в страницата ($count)" else "Images in the page ($count)", color = HeaderColors.text, fontSize = 16.sp)

/** Faint letters in a picture are found only by a person. */
@Composable
fun DrawnTextNote(bulgarian: Boolean) = Text(
    if (bulgarian) "Приложението не чете текст, нарисуван в картинка. Погледни я с „Изгледи за окото“."
    else "The app does not read text drawn in an image. Look at it with \"Views for the eye\".",
    color = StatusColors.warning,
    fontSize = 14.sp,
)

/** They came with the page and are already searched, so there is nothing to choose or download. The same in "Image" and in "Link". */
fun LazyListScope.embeddedImages(images: List<EmbeddedImage>, findings: List<Finding>, bulgarian: Boolean, enabled: Boolean, eyes: EyeViewer) = items(images) { image ->
    Column(Modifier.fillMaxWidth()) {
        Text(image.name, color = HeaderColors.text, fontSize = 15.sp)
        Hint((if (bulgarian) "Вградена в страницата · " else "Inside the page · ") + formatSize(image.data.size, bulgarian))
        Text(checked(findings.count { it.place.file == image.name }, bulgarian), color = StatusColors.good, fontSize = 14.sp)
        if (image.opens) EyeButton(bulgarian, enabled) { eyes.open(image.data) }
    }
}
