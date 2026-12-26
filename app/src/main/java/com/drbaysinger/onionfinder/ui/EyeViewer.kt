package com.drbaysinger.onionfinder.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.drbaysinger.onionfinder.scan.AndroidPictures
import com.drbaysinger.onionfinder.views.EyeView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [bitmap] is null while it is being made. [reduced] is how many times smaller than the image it is. */
class EyeState(val view: EyeView, val bitmap: Bitmap?, val reduced: Int, val failed: Boolean = false)

/** The views of one image, the same in "Image" and in "Link". */
class EyeViewer(private val scope: CoroutineScope) {
    /** Null when the views are closed. */
    var eye by mutableStateOf<EyeState?>(null)
        private set
    private var data: ByteArray? = null
    private var job: Job? = null

    fun open(image: ByteArray) {
        data = image
        show(EyeView.Dark)
    }

    fun show(view: EyeView) {
        val image = data ?: return
        // The old picture stays until the new one is ready.
        eye = EyeState(view, eye?.bitmap, eye?.reduced ?: 1)
        val before = job
        job = scope.launch {
            before?.cancelAndJoin() // two large pictures at once may not fit in memory
            val made = withContext(Dispatchers.Default) { AndroidPictures.eyeView(image, view) { ensureActive() } }
            eye = if (made == null) EyeState(view, null, 1, failed = true) else EyeState(view, made.first, made.second)
        }
    }

    fun close() {
        job?.cancel()
        data = null
        eye = null
    }
}
