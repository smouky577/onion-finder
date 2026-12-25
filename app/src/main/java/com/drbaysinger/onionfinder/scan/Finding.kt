package com.drbaysinger.onionfinder.scan

import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.onion.OnionCheck

enum class Certainty { SURE, PROBABLE, POSSIBLE }

enum class PlaceKind { METADATA, REGION, TRAILING, FILE, PIXELS, CODE }

/** [detail] is the name of the field, segment or code. [offset] is the byte in the file or in the hidden bits, or -1. */
data class Place(val kind: PlaceKind, val detail: String = "", val offset: Int = -1, val encoding: TextEncoding? = null, val pixels: PixelOrder? = null)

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
)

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
