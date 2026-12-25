package com.drbaysinger.onionfinder.scan

import com.drbaysinger.onionfinder.decode.Decoders
import com.drbaysinger.onionfinder.decode.Language
import com.drbaysinger.onionfinder.decode.Links
import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.onion.OnionCheck

enum class Trust {
    /** A text with its own field: always shown. */
    FIELD,

    /** A field with ordinary camera or program data: shown, but never above "possible". */
    TECHNICAL_FIELD,

    /** Hidden in a page: always shown, but menus and buttons are hidden too, so only a clear text is "probable". */
    HIDDEN,

    /** Cut out of binary data: shown when it looks like text. */
    RAW,

    /** The beginning of the hidden bits in the pixels: shown even when the words are not known. */
    START,

    /** Read from a QR code or a barcode. */
    CODE,

    /** From the picture data: shown only when it is a clear text. */
    PICTURE,

    /** Tables and profiles: only addresses, links and decoded text count. */
    NONE,

    /** The result of a decoding. */
    DECODED,
}

/** Looks for addresses, links and text, and decodes up to [MAX_DEPTH] levels. The first place where something is found is kept. */
class TextSearch(private val tick: () -> Unit) {
    private val found = LinkedHashMap<String, Finding>()
    private val counts = HashMap<Certainty, Int>()
    private val visited = HashSet<String>()
    var limited = false
        private set

    val findings: List<Finding> get() = found.values.toList()

    fun add(key: String, finding: Finding) {
        val old = found[key]
        if (old != null && finding.certainty >= old.certainty) return
        // Each kind has its own limit, so that many "possible" ones cannot push out a better one.
        val count = counts[finding.certainty] ?: 0
        if (count >= MAX_FINDINGS && finding.certainty != Certainty.SURE) {
            // Only the first "possible" ones are shown anyway.
            if (finding.certainty == Certainty.PROBABLE) limited = true
            return
        }
        counts[finding.certainty] = count + 1
        found[key] = finding
    }

    /**
     * [steps] is how [text] was already decoded.
     * Without [transforms] the whole [text] is not turned with Caesar and backwards; what is decoded from it still is.
     */
    fun search(text: String, place: Place, trust: Trust, steps: List<Step> = emptyList(), transforms: Boolean = true) {
        explore(text, place, steps, trust, transforms)
    }

    /** Returns true when something better than "possible" was found in [text] or inside it. */
    private fun explore(text: String, place: Place, steps: List<Step>, trust: Trust, transforms: Boolean = true): Boolean {
        tick()
        if (text.isEmpty() || !visited.add(text)) return false
        var strong = addressesAndLinks(text, place, steps, trust == Trust.CODE)

        if (steps.size < MAX_DEPTH) {
            strong = decodeBytes(text, place, steps) or strong
            if (!transforms) Unit
            else if (text.length > MAX_TRANSFORMED) limited = true
            else {
                strong = transform(text, place, steps) or strong
            }
        }

        val shown = text.trim()
        if (shown.length < (if (trust == Trust.FIELD || trust == Trust.TECHNICAL_FIELD || trust == Trust.HIDDEN || trust == Trust.CODE) 1 else TextBytes.MIN_LENGTH)) return strong
        if (trust == Trust.CODE) {
            if (!isOnlyLink(shown)) addText(shown, Certainty.SURE, place, steps)
            return true
        }
        val meaningful = trust != Trust.NONE && trust != Trust.TECHNICAL_FIELD && !isProgramText(shown) &&
            Language.isMeaningful(shown, if (trust == Trust.RAW || trust == Trust.PICTURE || trust == Trust.START || trust == Trust.HIDDEN) Language.STRICT else Language.NORMAL)
        if (meaningful && !isOnlyLink(shown)) {
            addText(shown, Certainty.PROBABLE, place, steps)
            return true
        }
        val visible = when (trust) {
            Trust.NONE, Trust.PICTURE -> false
            Trust.RAW -> looksReadable(shown)
            else -> true
        }
        if (visible && !strong && !isOnlyLink(shown)) addText(shown, Certainty.POSSIBLE, place, steps)
        return strong
    }

    /** Reversed text and all 25 Caesar shifts. Almost any text can be turned like this, so only clear results count. */
    private fun transform(text: String, place: Place, steps: List<Step>): Boolean {
        var strong = false
        val last = steps.lastOrNull()
        if (last !is Step.Caesar && last != Step.Reverse) strong = transformed(Decoders.reverse(text), place, steps + Step.Reverse) or strong
        if (last !is Step.Caesar && text.any { it in 'a'..'z' || it in 'A'..'Z' }) strong = allShifts(text, place, steps) or strong
        return strong
    }

    private fun transformed(text: String, place: Place, steps: List<Step>): Boolean {
        var strong = addressesAndLinks(text, place, steps)
        if (steps.size < MAX_DEPTH) {
            strong = decodeBytes(text, place, steps) or strong
            if (steps.last() == Step.Reverse) strong = allShifts(text, place, steps) or strong
        }
        // A palindrome or a text that is already clear is not "decoded".
        if (Language.isMeaningful(text, Language.STRICT)) {
            addText(text.trim(), Certainty.PROBABLE, place, steps)
            strong = true
        }
        return strong
    }

    private fun allShifts(text: String, place: Place, steps: List<Step>): Boolean {
        if (steps.size >= MAX_DEPTH) return false
        var strong = false
        var best = 0
        var bestScore = maxOf(Language.STRICT, Language.score(text) + 0.01)
        for (shift in 1..25) {
            tick()
            val moved = Decoders.caesar(text, shift)
            val next = steps + Step.Caesar(shift)
            strong = addressesAndLinks(moved, place, next) or strong
            if (next.size < MAX_DEPTH) strong = decodeBytes(moved, place, next) or strong
            val score = Language.score(moved)
            if (score >= bestScore) { best = shift; bestScore = score }
        }
        if (best > 0) {
            addText(Decoders.caesar(text, best).trim(), Certainty.PROBABLE, place, steps + Step.Caesar(best))
            strong = true
        }
        return strong
    }

    private fun decodeBytes(text: String, place: Place, steps: List<Step>): Boolean {
        var strong = false
        val afterTransform = steps.lastOrNull().let { it is Step.Caesar || it == Step.Reverse }
        Decoders.toBytes(text) { step, bytes ->
            tick()
            val decoded = (TextBytes.decode(bytes) ?: TextBytes.decodeBeginning(bytes))?.trim('\u0000')
            if (decoded == null) {
                val type = if (bytes.size >= 32) FileType.detect(bytes) else null
                if (type != null && !afterTransform) {
                    add("file:${type.name}:${bytes.size}:${bytes.contentHashCode()}", Finding(Certainty.PROBABLE, "", place, steps + step, bytes = FoundBytes(bytes, 0, bytes.size, type)))
                    strong = true
                }
            } else if (isNotChance(decoded, afterTransform)) {
                strong = explore(decoded, place, steps + step, Trust.DECODED) or strong
            }
        }
        return strong
    }

    /** A short ordinary word is sometimes valid base64 of a few readable characters. */
    private fun isNotChance(text: String, afterTransform: Boolean): Boolean {
        val length = text.trim().length
        if (length < TextBytes.MIN_LENGTH || isRepeated(text)) return false
        if (Language.isMeaningful(text, Language.STRICT)) return true
        return if (afterTransform) length >= 16 else length >= 12 || looksReadable(text)
    }

    private fun addressesAndLinks(text: String, place: Place, steps: List<Step>, fromCode: Boolean = false): Boolean {
        var strong = false
        for (a in Links.addresses(text)) {
            val sure = a.check == OnionCheck.Valid
            add("onion:${a.address}", Finding(if (sure) Certainty.SURE else Certainty.PROBABLE, a.text, place, steps, onion = a.check))
            strong = true
        }
        for (link in Links.links(text)) {
            add("link:${link.text}", Finding(if (fromCode) Certainty.SURE else if (link.technical) Certainty.POSSIBLE else Certainty.PROBABLE, link.text, place, steps, isLink = true))
            if (!link.technical) strong = true
        }
        return strong
    }

    private fun isOnlyLink(text: String) =
        Links.addresses(text).any { it.text.length >= text.length - 2 } || Links.links(text).any { it.text.length >= text.length - 2 }

    private fun addText(text: String, certainty: Certainty, place: Place, steps: List<Step>) {
        if (text.length > MAX_SHOWN) limited = true
        val value = text.take(MAX_SHOWN)
        add("text:$value", Finding(certainty, value, place, steps))
    }

    /** Written by common programs, not by a person. */
    private fun isProgramText(text: String) = programs.any { text.contains(it, ignoreCase = true) } && text.length < 200

    /** Tables and flat parts of an image give the same few characters again and again. */
    private fun isRepeated(text: String) = text.asSequence().filter { !it.isWhitespace() }.distinct().take(4).count() < 4

    /** Most letters are in words of at least 4 letters, in one alphabet, with a normal share of vowels and without capitals in the middle. */
    private fun looksReadable(text: String): Boolean {
        if (isRepeated(text)) return false
        val visible = text.count { !it.isWhitespace() }
        if (text.count { it.isLetterOrDigit() } < visible * 0.75) return false
        var letters = 0
        var inWords = 0
        for (word in text.split(notLetters)) {
            if (word.any { it in '\u0400'..'\u04FF' } && word.any { it !in '\u0400'..'\u04FF' }) return false
            val even = word.drop(1).all { it.isLowerCase() } || word.all { it.isUpperCase() }
            val vowels = word.count { it.lowercaseChar() in "aeiouаеиоуъюя" } / word.length.coerceAtLeast(1).toDouble()
            if (word.length >= 4 && even && vowels in 0.25..0.75 && word.lowercase().toSet().size >= 3) inWords += word.length
            letters += word.length
        }
        return inWords > 0 && inWords >= letters * 0.6
    }

    companion object {
        const val MAX_DEPTH = 3
        private const val MAX_FINDINGS = 2000
        private val notLetters = Regex("[^\\p{L}]+")
        private const val MAX_TRANSFORMED = 300_000
        private const val MAX_SHOWN = 100_000
        private val programs = listOf("created with", "creator:", "gd-jpeg", "optimized by", "lavc", "lead technologies", "photoshop", "imagemagick", "processed by", "file written by", "screenshot")
    }
}
