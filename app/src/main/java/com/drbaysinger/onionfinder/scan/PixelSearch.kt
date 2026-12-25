package com.drbaysinger.onionfinder.scan

/** How the lowest bits were read. [lowFirst]: the first pixel gives the lowest bit of the byte. */
data class PixelOrder(val channels: String, val byColumns: Boolean, val lowFirst: Boolean)

object PixelSearch {
    private val reversed = ByteArray(256) { (Integer.reverse(it) ushr 24).toByte() }

    /** Files with a beginning that hardly appears by chance. */
    private val files = setOf(FileType.PNG, FileType.JPEG, FileType.ZIP, FileType.RAR, FileType.SEVEN_ZIP, FileType.PDF, FileType.GIF, FileType.WAV, FileType.WEBP)

    fun orders(channels: List<Char>): List<PixelOrder> {
        val single = channels.map { it.toString() }
        val together = if (channels.containsAll(listOf('R', 'G', 'B'))) listOf("RGB", "BGR") else emptyList()
        return (together + single).flatMap { c -> listOf(false, true).flatMap { columns -> listOf(false, true).map { PixelOrder(c, columns, it) } } }
    }

    fun search(planes: BitPlanes, search: TextSearch, progress: (Double) -> Unit) {
        val orders = orders(planes.channels)
        for ((index, order) in orders.withIndex()) {
            if (order.lowFirst) continue // done together with the other order of the bits
            fun step(part: Double) = progress((index + part * 2) / orders.size)
            step(0.0)
            val selected = order.channels.map { planes.channels.indexOf(it) }
            if (selected.all { isEmpty(planes.planes[it]) }) continue
            val bytes = planes.stream(selected, order.byColumns) { step(0.0) }
            searchStream(bytes, order, search) { step(0.3 + 0.3 * it) }
            val turned = ByteArray(bytes.size) { reversed[bytes[it].toInt() and 0xFF] }
            searchStream(turned, order.copy(lowFirst = true), search) { step(0.6 + 0.4 * it) }
        }
    }

    /** For example full transparency: the same bit everywhere. The last byte may be incomplete. */
    private fun isEmpty(plane: ByteArray): Boolean {
        for (i in 1 until plane.size - 1) if (plane[i] != plane[0]) return false
        return plane.isEmpty() || plane[0].toInt() == 0 || plane[0].toInt() == -1
    }

    private fun searchStream(bytes: ByteArray, order: PixelOrder, search: TextSearch, progress: (Double) -> Unit) {
        // Many programs put the length in 4 bytes first.
        for (start in listOf(0, 4)) {
            val type = FileType.detect(bytes, start)
            if (type in files) search.add("pixels:${type!!.name}", Finding(Certainty.PROBABLE, "", Place(PlaceKind.PIXELS, offset = start, pixels = order), emptyList(), bytes = FoundBytes(bytes, start, bytes.size, type)))
        }
        TextBytes.find(bytes, 0, bytes.size, { progress(it.toDouble() / bytes.size) }) { run ->
            // A text at the very beginning is probably put there on purpose, even when the words are not known.
            val atStart = run.offset <= 8 && run.text.length >= 12 && run.text.toSet().size >= 6
            search.search(run.text, Place(PlaceKind.PIXELS, "", run.offset, run.encoding, order), if (atStart) Trust.START else Trust.PICTURE)
        }
    }
}
