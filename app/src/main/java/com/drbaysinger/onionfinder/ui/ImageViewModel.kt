package com.drbaysinger.onionfinder.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drbaysinger.onionfinder.page.Page
import com.drbaysinger.onionfinder.page.PageReport
import com.drbaysinger.onionfinder.scan.AndroidPictures
import com.drbaysinger.onionfinder.scan.FileScanner
import com.drbaysinger.onionfinder.scan.FoundBytes
import com.drbaysinger.onionfinder.scan.ScanReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ImageError { TOO_BIG, EMPTY, UNREADABLE, NO_MEMORY }

sealed interface ImageState {
    data object Idle : ImageState
    data class Running(val name: String, val percent: Int) : ImageState
    class Done(val name: String, val data: ByteArray, val report: ScanReport) : ImageState
    class PageDone(val name: String, val size: Int, val report: PageReport) : ImageState
    data class Failed(val error: ImageError) : ImageState
}

/** The search goes on when the phone is turned. The file stays only in memory; nothing is copied to disk. */
class ImageViewModel(application: Application) : AndroidViewModel(application) {
    var state by mutableStateOf<ImageState>(ImageState.Idle)
        private set
    private var job: Job? = null

    val eyes = EyeViewer(viewModelScope)

    fun open(uri: Uri) {
        job?.cancel()
        eyes.close()
        state = ImageState.Running("", 0)
        job = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    val name = UriFile.nameOf(getApplication(), uri)
                    val data = UriFile.read(getApplication(), uri) { coroutineContext.ensureActive() }
                    when {
                        data == null -> ImageState.Failed(ImageError.TOO_BIG)
                        data.isEmpty() -> ImageState.Failed(ImageError.EMPTY)
                        else -> {
                            var shown = -1
                            val progress = { percent: Int ->
                                coroutineContext.ensureActive()
                                if (percent != shown) {
                                    shown = percent
                                    launch(Dispatchers.Main) { if (state is ImageState.Running) state = ImageState.Running(name, percent) }
                                }
                            }
                            // A page or a text, for example saved from Tor Browser.
                            val page = Page.open(data)
                            if (page != null) ImageState.PageDone(name, data.size, page.scan(emptyList(), AndroidPictures, progress))
                            else ImageState.Done(name, data, FileScanner.scan(data, name, AndroidPictures, progress))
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
}
