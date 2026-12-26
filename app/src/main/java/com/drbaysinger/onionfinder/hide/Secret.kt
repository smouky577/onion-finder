package com.drbaysinger.onionfinder.hide

import com.drbaysinger.onionfinder.decode.Links
import com.drbaysinger.onionfinder.net.Fetcher
import com.drbaysinger.onionfinder.onion.BadCharacter
import com.drbaysinger.onionfinder.onion.OnionAddress
import com.drbaysinger.onionfinder.onion.OnionCheck

/**
 * What will be hidden. [link] is not null when the whole [text] is an address that can be opened.
 * [wrong] is not null when there is a wrong .onion address: such a text must not be hidden.
 */
class Secret private constructor(val text: String, val link: String?, val wrong: OnionCheck?, val hasOnion: Boolean) {
    companion object {
        /** A shorter text may not be found again by the search. */
        const val SHORT = 6
        private val webScheme = Regex("^https?://", RegexOption.IGNORE_CASE)

        /** An address broken by a space before or after the dot, as some keyboards do by themselves. */
        private val split = Regex("[a-z0-9]{16,}(\\s+\\.\\s*|\\.\\s+)onion\\b", RegexOption.IGNORE_CASE)

        fun of(input: String): Secret {
            val text = input.trim()
            if (text.isNotEmpty() && text.none { it.isWhitespace() }) {
                val host = text.replace(webScheme, "").takeWhile { it != '/' && it != '?' && it != '#' }.substringBefore(':')
                val bare = text.length == OnionAddress.V3_LENGTH && text.all { it in 'a'..'z' || it in 'A'..'Z' || it in '2'..'7' }
                if (bare || Fetcher.isOnionHost(host)) {
                    val check = OnionAddress.check(text)!!.check
                    if (check != OnionCheck.Valid) return Secret(text, null, check, true)
                    val whole = if (bare) "$text.onion" else text
                    return Secret(whole, Fetcher.parse(whole)?.toString(), null, true)
                }
            }
            val addresses = Links.addresses(text)
            val space = split.find(text)?.let { found ->
                val at = found.value.indexOfFirst { it.isWhitespace() }
                OnionCheck.BadCharacters(listOf(BadCharacter(found.value[at].toString(), at + 1)))
            }
            val wrong = space ?: addresses.firstOrNull { it.check != OnionCheck.Valid }?.check
            val link = if (wrong == null && webScheme.containsMatchIn(text) && text.none { it.isWhitespace() }) Fetcher.parse(text)?.toString() else null
            return Secret(text, link, wrong, addresses.isNotEmpty())
        }
    }
}
