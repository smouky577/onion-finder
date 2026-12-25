package com.drbaysinger.onionfinder.scan

import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.onion.OnionCheck

enum class Certainty { SURE, PROBABLE, POSSIBLE }

enum class PlaceKind { METADATA, REGION, TRAILING, FILE }

/** [detail] is the name of the field or segment. [offset] is the byte in the file, or -1. */
data class Place(val kind: PlaceKind, val detail: String = "", val offset: Int = -1, val encoding: TextEncoding? = null)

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

class ScanReport(
    val type: FileType?,
    /** The extension, when it does not match the real type. */
    val wrongExtension: String?,
    val damaged: Boolean,
    /** Something was too big and was not searched completely. */
    val limited: Boolean,
    val findings: List<Finding>,
)
