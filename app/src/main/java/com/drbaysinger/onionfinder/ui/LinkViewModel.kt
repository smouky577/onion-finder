package com.drbaysinger.onionfinder.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.net.NetError
import com.drbaysinger.onionfinder.net.NetException
import com.drbaysinger.onionfinder.page.ImageResult
import com.drbaysinger.onionfinder.page.LinkResult
import com.drbaysinger.onionfinder.page.LinkSearch
import com.drbaysinger.onionfinder.page.Stage
import com.drbaysinger.onionfinder.scan.AndroidPictures
import com.drbaysinger.onionfinder.scan.Finding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [number] is the downloaded bytes, the number of the file or the percent. [image] is 1.. when images are searched. */
data class LinkProgress(val stage: Stage, val number: Int, val image: Int = 0, val images: Int = 0)

/** [error] is null when the memory was not enough. */
class LinkFailure(val error: NetError?, val url: String)

/** The question before an http link. */
class HttpQuestion(val url: String, val onYes: () -> Unit)

/** Nothing is downloaded without a tap. Everything stays only in memory. */
class LinkViewModel : ViewModel() {
    var input by mutableStateOf("")
    var progress by mutableStateOf<LinkProgress?>(null)
        private set
    var failure by mutableStateOf<LinkFailure?>(null)
        private set
    var question by mutableStateOf<HttpQuestion?>(null)
        private set
    var result by mutableStateOf<LinkResult?>(null)
        private set
    var images by mutableStateOf<Map<String, ImageResult>>(emptyMap())
        private set
    var chosen by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Searched, but without views, because the memory is for the others. */
    var notKept by mutableStateOf<Set<String>>(emptySet())
        private set

    /** From the page and from the images, the best first. */
    var findings by mutableStateOf<List<Finding>>(emptyList())
        private set

    val eyes = EyeViewer(viewModelScope)

    private var job: Job? = null
    private var fetcher: Fetcher? = null

    /** [viaTor] is for links found in a page that came through Tor. */
    fun open(link: String, viaTor: Boolean = false, allowHttp: Boolean = false) {
        input = link
        eyes.close()
        start { search, show ->
            val found = try {
                search.open(link, viaTor, allowHttp) { stage, number -> show(LinkProgress(stage, number)) }
            } catch (e: NetException) {
                // The same link again and not the one after the redirect, so that Tor stays on.
                if (e.error == NetError.ASK_HTTP) withContext(Dispatchers.Main) { question = HttpQuestion(e.url) { open(link, viaTor, allowHttp = true) } }
                else withContext(Dispatchers.Main) { failure = LinkFailure(e.error, e.url) }
                return@start
            }
            withContext(Dispatchers.Main) {
                result = found
                findings = found.page?.findings ?: found.file!!.findings
            }
        }
        result = null
        images = emptyMap()
        chosen = emptySet()
        notKept = emptySet()
        findings = emptyList()
    }

    fun choose(url: String) {
        chosen = if (url in chosen) chosen - url else if (chosen.size < LinkSearch.MAX_IMAGES) chosen + url else chosen
    }

    /** All that were not searched yet, up to the limit; or none when they are already chosen. */
    fun chooseAll() {
        val all = result?.page?.images.orEmpty().filter { it !in images }.take(LinkSearch.MAX_IMAGES).toSet()
        chosen = if (chosen == all) emptySet() else all
    }

    fun searchImages(allowHttp: Boolean = false) {
        val page = result ?: return
        val urls = page.page?.images.orEmpty().filter { it in chosen }
        val open = urls.firstOrNull { it.startsWith("http://") && !Fetcher.isOnionHost(Fetcher.parse(it)!!.host) }
        if (open != null && !allowHttp) {
            question = HttpQuestion(open) { searchImages(allowHttp = true) }
            return
        }
        start { search, show ->
            for ((index, url) in urls.withIndex()) {
                show(LinkProgress(Stage.DOWNLOADING, 0, index + 1, urls.size))
                val found = search.image(url, page.viaTor, allowHttp) { show(LinkProgress(Stage.SEARCHING, it, index + 1, urls.size)) }
                withContext(Dispatchers.Main) {
                    // Twenty large images would fill the memory, so only the first ones stay for the views.
                    val kept = images.values.sumOf { it.data?.size ?: 0 }
                    val fits = found.data == null || kept + found.data.size <= MAX_KEPT
                    images = images + (url to if (fits) found else ImageResult(url, found.findings, null, found.limited))
                    if (!fits) notKept = notKept + url
                    chosen = chosen - url
                    findings = (findings + found.findings).sortedWith(Finding.order)
                }
            }
        }
    }

    fun answer(yes: Boolean) {
        val asked = question
        question = null
        if (yes) asked?.onYes?.invoke()
    }

    fun stop() {
        fetcher?.stop()
        job?.cancel()
        progress = null
    }

    private fun start(work: suspend (LinkSearch, (LinkProgress) -> Unit) -> Unit) {
        stop()
        failure = null
        question = null
        val mine = Fetcher()
        fetcher = mine
        progress = LinkProgress(Stage.DOWNLOADING, 0)
        job = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    var shown: LinkProgress? = null
                    work(LinkSearch(mine, AndroidPictures)) { next ->
                        coroutineContext.ensureActive()
                        // Bytes come in small pieces; the screen needs only every 100 KB.
                        val rounded = if (next.stage == Stage.DOWNLOADING) next.copy(number = next.number / 100_000 * 100_000) else next
                        if (rounded != shown) {
                            shown = rounded
                            launch(Dispatchers.Main) { if (fetcher === mine && progress != null) progress = rounded }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: OutOfMemoryError) {
                failure = LinkFailure(null, "")
            } catch (_: Exception) {
                failure = LinkFailure(NetError.FAILED, "")
            }
            progress = null
        }
    }

    override fun onCleared() { fetcher?.stop() }

    private companion object { const val MAX_KEPT = 60 * 1024 * 1024 }
}
