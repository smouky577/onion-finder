package com.drbaysinger.onionfinder.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drbaysinger.onionfinder.hide.Hidden
import com.drbaysinger.onionfinder.hide.HideCheck
import com.drbaysinger.onionfinder.hide.HideError
import com.drbaysinger.onionfinder.hide.HideException
import com.drbaysinger.onionfinder.hide.HideMethod
import com.drbaysinger.onionfinder.hide.HidePage
import com.drbaysinger.onionfinder.hide.PageElement
import com.drbaysinger.onionfinder.hide.PageImage
import com.drbaysinger.onionfinder.hide.Secret
import com.drbaysinger.onionfinder.hide.Verdict
import com.drbaysinger.onionfinder.hide.Zone
import com.drbaysinger.onionfinder.hide.shownSize
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.net.NetError
import com.drbaysinger.onionfinder.net.NetException
import com.drbaysinger.onionfinder.page.DataUrls
import com.drbaysinger.onionfinder.page.LinkSearch
import com.drbaysinger.onionfinder.scan.AndroidPictures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HideWork { READING, DOWNLOADING, HIDING, SAVING, CHECKING }

/** Why there is no page to hide in. */
sealed interface SourceError {
    data class File(val error: ImageError) : SourceError
    data class Net(val error: NetError) : SourceError
    data class Status(val code: Int) : SourceError
    data object OnlyHttps : SourceError
    data object NotText : SourceError
}

enum class SaveError {
    /** The chosen file is not new. Nothing was written in it. */
    EXISTS,
    FAILED,

    /** What was read back is not what was written. */
    DIFFERENT,
}

enum class Choosing { ELEMENT, IMAGE, ZONE }

/** [bitmap] is null when the image is missing: then only its frame is shown. The size is 0 when it is not known. */
class ZoneImage(val image: PageImage, val bitmap: Bitmap?, val width: Int, val height: Int)

/** The original stays only in memory and is never written. Every change of a choice removes the old preview. */
class HideViewModel(application: Application) : AndroidViewModel(application) {
    var input by mutableStateOf("")
        private set
    var secret by mutableStateOf(Secret.of(""))
        private set
    var link by mutableStateOf("")
    var page by mutableStateOf<HidePage?>(null)
        private set
    var name by mutableStateOf("")
        private set
    var sourceError by mutableStateOf<SourceError?>(null)
        private set
    var method by mutableStateOf(HideMethod.DATA)
        private set
    var element by mutableStateOf<PageElement?>(null)
        private set
    var zoneImage by mutableStateOf<ZoneImage?>(null)
        private set
    var zone by mutableStateOf<Zone?>(null)
        private set
    var addBase by mutableStateOf(false)
        private set
    var choosing by mutableStateOf<Choosing?>(null)
        private set
    var work by mutableStateOf<HideWork?>(null)
        private set
    var percent by mutableStateOf(0)
        private set
    var hidden by mutableStateOf<Hidden?>(null)
        private set
    var hideError by mutableStateOf<HideError?>(null)
        private set
    var noMemory by mutableStateOf(false)
        private set
    var saveError by mutableStateOf<SaveError?>(null)
        private set
    var verdict by mutableStateOf<Verdict?>(null)
        private set

    private var job: Job? = null
    private var fetcher: Fetcher? = null
    private var source: Uri? = null
    private var downloaded = false

    val ready get() = page != null && secret.text.isNotEmpty() && secret.wrong == null && when (method) {
        HideMethod.DATA -> element != null
        HideMethod.ONCLICK -> secret.link != null && element?.hasClick == false
        HideMethod.AREA -> secret.link != null && zone != null
        else -> true
    }

    private fun changed() {
        hidden = null
        hideError = null
        noMemory = false
        saveError = null
        verdict = null
    }

    fun type(text: String) {
        input = text.take(MAX_INPUT)
        secret = Secret.of(input)
        changed()
    }

    fun use(next: HideMethod) {
        method = next
        changed()
    }

    fun useBase(on: Boolean) {
        addBase = on
        changed()
    }

    fun choose(what: Choosing?) { choosing = what }

    fun take(chosen: PageElement) {
        element = chosen
        choosing = null
        changed()
    }

    fun open(uri: Uri) = start(HideWork.READING) {
        val next = withContext(Dispatchers.Default) {
            val name = UriFile.nameOf(getApplication(), uri)
            val data = UriFile.read(getApplication(), uri) { coroutineContext.ensureActive() }
            when {
                data == null -> SourceError.File(ImageError.TOO_BIG)
                data.isEmpty() -> SourceError.File(ImageError.EMPTY)
                else -> HidePage.open(data)?.also { it.elements }?.let { name to it } ?: SourceError.NotText
            }
        }
        show(next, uri)
    }

    /** Only https: a .onion or an http page is not copied. */
    fun download() {
        val url = Fetcher.parse(link)
        if (url == null || !url.isHttps || Fetcher.isOnionHost(url.host)) {
            stop()
            clearPage()
            sourceError = if (url == null) SourceError.Net(NetError.BAD_LINK) else SourceError.OnlyHttps
            return
        }
        start(HideWork.DOWNLOADING) {
            val mine = Fetcher().also { fetcher = it }
            val next = withContext(Dispatchers.IO) {
                try {
                    val got = mine.fetch(url.toString(), viaTor = false, allowHttp = false)
                    if (got.viaTor) SourceError.OnlyHttps
                    else if (got.status >= 400) SourceError.Status(got.status)
                    else HidePage.open(got.data, got.contentType, got.url)?.also { it.elements }?.let { LinkSearch.nameOf(got.url) to it } ?: SourceError.NotText
                } catch (e: NetException) {
                    if (e.error == NetError.ASK_HTTP || e.error == NetError.NO_TOR) SourceError.OnlyHttps else SourceError.Net(e.error)
                }
            }
            show(next, null)
        }
    }

    private fun clearPage() {
        page = null
        name = ""
        source = null
        element = null
        zoneImage = null
        zone = null
        addBase = false
        sourceError = null
        changed()
    }

    private fun show(next: Any, uri: Uri?) {
        clearPage()
        if (next is SourceError) { sourceError = next; return }
        val (title, found) = next as Pair<*, *>
        name = title as String
        page = found as HidePage
        source = uri
        downloaded = uri == null
        if (!found.isHtml) method = HideMethod.WHITESPACE
    }

    /** The image itself is downloaded only now, and only when the page is a downloaded copy. */
    fun take(image: PageImage) = start(HideWork.DOWNLOADING) {
        val mine = Fetcher().also { fetcher = it }
        val shown = withContext(Dispatchers.IO) {
            var data: ByteArray? = null
            if (image.source.startsWith("data:", true)) DataUrls.extract(image.source) { data = data ?: it.data }
            else if (downloaded) data = try { mine.fetch(image.source, viaTor = false, allowHttp = false).takeIf { it.status < 400 }?.data } catch (_: NetException) { null }
            val picture = data?.let { AndroidPictures.asInBrowser(it) }
            val (width, height) = shownSize(image.width, image.height, picture?.second ?: 0, picture?.third ?: 0)
            ZoneImage(image, picture?.first, width, height)
        }
        changed()
        zone = null
        zoneImage = shown
        choosing = Choosing.ZONE
    }

    /** For a missing image without a written size. */
    fun resize(width: Int, height: Int) {
        val old = zoneImage ?: return
        zoneImage = ZoneImage(old.image, old.bitmap, width, height)
        zone = null
        changed()
    }

    fun mark(next: Zone) {
        zone = next
        changed()
    }

    fun preview() {
        val page = page ?: return
        val secret = secret
        val method = method
        val target = if (method == HideMethod.AREA) zoneImage?.image else element
        val zone = zone
        val base = addBase
        changed()
        start(HideWork.HIDING) {
            try { hidden = withContext(Dispatchers.Default) { page.hide(secret, method, target, zone, base) } } catch (e: HideException) { hideError = e.error }
        }
    }

    /** A copy with the same ending. */
    fun newName(): String {
        val html = page?.isHtml == true
        val clean = name.map { if (it.isLetterOrDigit() || it in "._- ()") it else '_' }.joinToString("").trim('.', ' ')
        val extension = clean.substringAfterLast('.', "").lowercase()
        val keep = if (html) extension in setOf("html", "htm", "xhtml") else extension.length in 1..5
        val base = (if (extension.isNotEmpty()) clean.substringBeforeLast('.') else clean).take(80).ifEmpty { if (html) "page" else "text" }
        return "$base-copy.${if (keep) extension else if (html) "html" else "txt"}"
    }

    fun save(uri: Uri) {
        val result = hidden
        saveError = null
        verdict = null
        if (result == null) { saveError = SaveError.FAILED; return }
        val original = source
        start(HideWork.SAVING) {
            val context = getApplication<Application>()
            val error = withContext(Dispatchers.IO) {
                try {
                    if (uri == original || !UriFile.isEmpty(context, uri)) SaveError.EXISTS
                    else {
                        UriFile.write(context, uri, result.data)
                        if (UriFile.read(context, uri) {}?.contentEquals(result.data) == true) null else SaveError.DIFFERENT
                    }
                } catch (_: Exception) {
                    SaveError.FAILED
                }
            }
            saveError = error
            if (error != null) return@start
            work = HideWork.CHECKING
            verdict = withContext(Dispatchers.Default) {
                var last = -1
                HideCheck.check(result.data, result.payload, AndroidPictures) { now ->
                    coroutineContext.ensureActive()
                    if (now != last) { last = now; launch(Dispatchers.Main) { percent = now } }
                }
            }
        }
    }

    fun stop() {
        fetcher?.stop()
        job?.cancel()
        work = null
    }

    private fun start(kind: HideWork, action: suspend () -> Unit) {
        stop()
        work = kind
        percent = 0
        noMemory = false
        job = viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: OutOfMemoryError) {
                noMemory = true
            } catch (_: Exception) {
                // Other apps give the file, so they may fail in any way.
                if (kind == HideWork.READING) { clearPage(); sourceError = SourceError.File(ImageError.UNREADABLE) }
                else if (kind == HideWork.DOWNLOADING) sourceError = SourceError.Net(NetError.FAILED)
                else if (kind == HideWork.HIDING) hideError = HideError.NO_PLACE
                else saveError = SaveError.FAILED
            }
            work = null
        }
    }

    override fun onCleared() { fetcher?.stop() }

    private companion object { const val MAX_INPUT = 2000 }
}
