package com.drbaysinger.onionfinder.scan

import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.onion.OnionCheck

enum class Certainty { SURE, PROBABLE, POSSIBLE }

enum class PlaceKind {
    METADATA, REGION, TRAILING, FILE, PIXELS, CODE,

    // In a page or a text file.
    TEXT, HIDDEN_TEXT, COMMENT, ATTRIBUTE, SCRIPT, STYLE, DATA_URL, SOURCE, WHITESPACE_ALL, WHITESPACE_ENDS,
}

/**
 * [detail] is the name of the field, segment or code. [offset] is the byte in the file or in the hidden bits, or -1.
 * [file] is the image or the other file of the page where it is, or empty for the page itself.
 */
data class Place(val kind: PlaceKind, val detail: String = "", val offset: Int = -1, val encoding: TextEncoding? = null, val pixels: PixelOrder? = null, val file: String = "")

class FoundBytes(val source: ByteArray, val start: Int, val end: Int, val type: FileType?) {
    val size get() = end - start
}

/** Exactly one of [bytes] and [value] matters: [value] is empty for a found file. */
class Finding(
    val certainty: Certainty,
    val value: String,
    val place: Place,
    val steps: List<Step>,
    val onion: OnionCheck? = null,
    val isLink: Boolean = false,
    val bytes: FoundBytes? = null,
) {
    fun inFile(file: String) = Finding(certainty, value, place.copy(file = file), steps, onion, isLink, bytes)

    /** Right addresses first, then the other addresses, links, texts and files. */
    companion object {
        val order: Comparator<Finding> = compareBy({ it.certainty }, {
            when {
                it.onion != null -> 0
                it.isLink -> 1
                it.bytes == null -> 2
                else -> 3
            }
        })
    }
}

enum class PixelCheck {
    DONE,

    /** JPEG and similar: saving changes the pixels, so nothing survives in the lowest bit. */
    LOSSY,

    /** Too big, damaged or a rare kind. */
    NOT_POSSIBLE,
}

class ScanReport(
    val type: FileType?,
    /** The extension, when it does not match the real type. */
    val wrongExtension: String?,
    val damaged: Boolean,
    /** Something was too big and was not searched completely. */
    val limited: Boolean,
    val pixels: PixelCheck,
    /** False when the image could not be opened to look for codes. */
    val codesChecked: Boolean,
    val findings: List<Finding>,
)
