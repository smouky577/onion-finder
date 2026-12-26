package com.drbaysinger.onionfinder.page

import com.drbaysinger.onionfinder.net.Fetched
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.net.NetError
import com.drbaysinger.onionfinder.net.NetException
import com.drbaysinger.onionfinder.scan.FileScanner
import com.drbaysinger.onionfinder.scan.Finding
import com.drbaysinger.onionfinder.scan.FoundBytes
import com.drbaysinger.onionfinder.scan.PictureReader
import com.drbaysinger.onionfinder.scan.ScanReport

/** Exactly one of [page] and [file] is not null. */
class LinkResult(
    val url: String,
    val status: Int,
    val size: Int,
    val viaTor: Boolean,
    val page: PageReport?,
    val file: ScanReport?,
    /** How many .js and .css files were searched, and how many could not be downloaded or were over the limit. */
    val files: Int = 0,
    val missingFiles: Int = 0,
    /** The image itself, for the views, when the link leads to one that can be shown. */
    val image: ByteArray? = null,
)

/** [error] is not null when the image could not be downloaded. [data] is for the views and is null when the image cannot be shown. */
class ImageResult(val url: String, val findings: List<Finding>, val error: NetError?, val limited: Boolean = false, val data: ByteArray? = null)

enum class Stage { DOWNLOADING, FILES, SEARCHING }

/** Downloads a link and searches in it. Only the link itself and the .js and .css files of the same site are downloaded without asking. */
class LinkSearch(private val fetcher: Fetcher, private val reader: PictureReader) {
    fun open(link: String, viaTor: Boolean, allowHttp: Boolean, progress: (Stage, Int) -> Unit): LinkResult {
        val got = fetcher.fetch(link, viaTor, allowHttp) { progress(Stage.DOWNLOADING, it) }
        val page = Page.open(got.data, got.contentType, got.url)
        if (page == null) {
            val report = FileScanner.scan(got.data, nameOf(got.url), reader) { progress(Stage.SEARCHING, it) }
            return LinkResult(got.url, got.status, got.data.size, got.viaTor, null, report, image = got.data.takeIf { report.codesChecked })
        }
        val files = mutableListOf<PageFile>()
        var left = Fetcher.MAX_BYTES
        for ((index, url) in page.files.take(MAX_FILES).withIndex()) {
            progress(Stage.FILES, index + 1)
            val file = try { fetcher.fetch(url, got.viaTor, allowHttp, left) { progress(Stage.FILES, index + 1) } } catch (_: NetException) { continue }
            left -= file.data.size
            val text = if (file.status < 400) PageText.decode(file.data, file.contentType) else null
            if (text != null) files += PageFile(url, text, isStyle(file, url))
        }
        val report = page.scan(files, reader) { progress(Stage.SEARCHING, it) }
        return LinkResult(got.url, got.status, got.data.size, got.viaTor, report, null, files.size, page.files.size - files.size)
    }

    fun image(url: String, viaTor: Boolean, allowHttp: Boolean, progress: (Int) -> Unit): ImageResult {
        val got = try { fetcher.fetch(url, viaTor, allowHttp) { progress(0) } } catch (e: NetException) { return ImageResult(url, emptyList(), e.error) }
        if (got.status >= 400) return ImageResult(url, emptyList(), NetError.NOT_FOUND)
        val page = Page.open(got.data, got.contentType, got.url) // an SVG image is a text
        fun named(findings: List<Finding>) = findings.map { alone(it).inFile(nameOf(url)) }
        if (page != null) return page.scan(emptyList(), reader, progress).let { ImageResult(url, named(it.findings), null, it.limited) }
        return FileScanner.scan(got.data, nameOf(url), reader, progress).let { ImageResult(url, named(it.findings), null, it.limited, got.data.takeIf { _ -> it.codesChecked }) }
    }

    /** A found file must not keep the whole image in the memory. */
    private fun alone(finding: Finding): Finding {
        val bytes = finding.bytes ?: return finding
        val copy = FoundBytes(bytes.source.copyOfRange(bytes.start, bytes.end), 0, bytes.size, bytes.type)
        return Finding(finding.certainty, finding.value, finding.place, finding.steps, finding.onion, finding.isLink, copy)
    }

    private fun isStyle(file: Fetched, url: String) = "css" in file.contentType.lowercase() || url.substringBefore('?').endsWith(".css", true)

    companion object {
        const val MAX_FILES = 20
        const val MAX_IMAGES = 20

        /** The last part of the link, for example "photo.png". */
        fun nameOf(url: String): String = Fetcher.parse(url)?.let { link -> link.pathSegments.lastOrNull { it.isNotEmpty() } ?: link.host }.orEmpty()
    }
}
