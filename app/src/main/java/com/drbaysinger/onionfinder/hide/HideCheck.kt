package com.drbaysinger.onionfinder.hide

import com.drbaysinger.onionfinder.decode.Links
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.onion.OnionCheck
import com.drbaysinger.onionfinder.page.Page
import com.drbaysinger.onionfinder.scan.PictureReader

enum class Verdict {
    SAME,

    /** The addresses in the text are found, but not the whole text. */
    ONLY_ADDRESS,
    NOT_FOUND,
}

/** Searches the saved file like any other one. */
object HideCheck {
    fun check(data: ByteArray, payload: String, reader: PictureReader, progress: (Int) -> Unit): Verdict {
        val report = Page.open(data)?.scan(emptyList(), reader, progress) ?: return Verdict.NOT_FOUND
        if (report.findings.any { it.value == payload }) return Verdict.SAME
        // An ordinary link in the code is not a finding but one of the ordinary links, where it stands without "#...".
        val link = if (payload.none { it.isWhitespace() }) Fetcher.parse(payload)?.newBuilder()?.fragment(null)?.build()?.toString() else null
        if (link != null && link in report.links) return Verdict.SAME
        val addresses = Links.addresses(payload)
        val found = addresses.isNotEmpty() && addresses.all { a -> report.findings.any { it.onion == OnionCheck.Valid && a.address in it.value.lowercase() } }
        return if (found) Verdict.ONLY_ADDRESS else Verdict.NOT_FOUND
    }
}
