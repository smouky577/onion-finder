package com.drbaysinger.onionfinder.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drbaysinger.onionfinder.scan.AndroidPictures
import com.drbaysinger.onionfinder.scan.FileScanner
import com.drbaysinger.onionfinder.scan.FoundBytes
import com.drbaysinger.onionfinder.scan.ScanReport
import com.drbaysinger.onionfinder.views.EyeView
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ImageError { TOO_BIG, EMPTY, UNREADABLE, NO_MEMORY }

sealed interface ImageState {
    data object Idle : ImageState
    data class Running(val name: String, val percent: Int) : ImageState
    class Done(val name: String, val data: ByteArray, val report: ScanReport) : ImageState
    data class Failed(val error: ImageError) : ImageState
}

/** [bitmap] is null while it is being made. [reduced] is how many times smaller than the image it is. */
class EyeState(val view: EyeView, val bitmap: Bitmap?, val reduced: Int, val failed: Boolean = false)

/** The search goes on when the phone is turned. The file stays only in memory; nothing is copied to disk. */
class ImageViewModel(application: Application) : AndroidViewModel(application) {
    var state by mutableStateOf<ImageState>(ImageState.Idle)
        private set
    private var job: Job? = null

    /** Null when the views are closed. */
    var eye by mutableStateOf<EyeState?>(null)
        private set
    private var eyeJob: Job? = null

    fun open(uri: Uri) {
        job?.cancel()
        closeEye()
        state = ImageState.Running("", 0)
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    val name = nameOf(uri)
                    val data = read(uri) { coroutineContext.ensureActive() }
                    when {
                        data == null -> ImageState.Failed(ImageError.TOO_BIG)
                        data.isEmpty() -> ImageState.Failed(ImageError.EMPTY)
                        else -> {
                            var shown = -1
                            val report = FileScanner.scan(data, name, AndroidPictures) { percent ->
                                coroutineContext.ensureActive()
                                if (percent != shown) {
                                    shown = percent
                                    launch(Dispatchers.Main) { if (state is ImageState.Running) state = ImageState.Running(name, percent) }
                                }
                            }
                            ImageState.Done(name, data, report)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: OutOfMemoryError) {
                    ImageState.Failed(ImageError.NO_MEMORY)
                } catch (_: Exception) {
                    // Other apps give the file, so they may fail in any way.
                    ImageState.Failed(ImageError.UNREADABLE)
                }
            }
            state = result
        }
    }

    fun stop() {
        job?.cancel()
        state = ImageState.Idle
    }

    fun showEye(view: EyeView) {
        val data = (state as? ImageState.Done)?.data ?: return
        // The old picture stays until the new one is ready.
        eye = EyeState(view, eye?.bitmap, eye?.reduced ?: 1)
        val before = eyeJob
        eyeJob = viewModelScope.launch {
            before?.cancelAndJoin() // two large pictures at once may not fit in memory
            val made = withContext(Dispatchers.Default) { AndroidPictures.eyeView(data, view) { ensureActive() } }
            eye = if (made == null) EyeState(view, null, 1, failed = true) else EyeState(view, made.first, made.second)
        }
    }

    fun closeEye() {
        eyeJob?.cancel()
        eye = null
    }

    fun save(found: FoundBytes, uri: Uri, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                try {
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri) ?: throw IOException()
                    out.use { it.write(found.source, found.start, found.size) }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            onResult(saved)
        }
    }

    private fun nameOf(uri: Uri): String =
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
        }.orEmpty()

    /** Returns null when the file is over the limit. The size that the other app reports is not trusted. */
    private fun read(uri: Uri, check: () -> Unit): ByteArray? {
        val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: throw IOException()
        input.use {
            val out = ByteArrayOutputStream(1 shl 20)
            val buffer = ByteArray(1 shl 16)
            while (true) {
                check()
                val count = it.read(buffer)
                if (count < 0) return out.toByteArray()
                if (out.size() + count > FileScanner.MAX_FILE) return null
                out.write(buffer, 0, count)
            }
        }
    }
}
