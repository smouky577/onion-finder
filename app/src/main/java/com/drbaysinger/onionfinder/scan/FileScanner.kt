package com.drbaysinger.onionfinder.scan

object FileScanner {
    const val MAX_FILE = 50 * 1024 * 1024

    /**
     * [progress] gets 0..100 and is called often. It may throw to stop the search.
     * [name] is only used to compare the extension with the real type.
     */
    fun scan(data: ByteArray, name: String, progress: (Int) -> Unit): ScanReport {
        progress(0)
        val type = FileType.detect(data)
        val structure = ImageStructure.read(data, type)
        val exif = ExifValues.read(data, type, structure)

        var percent = 1
        val search = TextSearch { progress(percent) }
        for (value in structure.values + exif) {
            search.search(value.text, Place(PlaceKind.METADATA, value.name), if (value.technical) Trust.TECHNICAL_FIELD else Trust.FIELD)
        }
        for (region in structure.regions) if (region.kind == RegionKind.TRAILING) trailing(data, region, search)

        val total = structure.regions.sumOf { (it.end - it.start).toLong() * 3 }.coerceAtLeast(1)
        var before = 0L
        for (region in structure.regions) {
            var pass = 0
            var last = region.start
            TextBytes.find(data, region.start, region.end, tick = { at ->
                if (at < last) pass++ // the same bytes are read as UTF-8 and as UTF-16
                last = at
                percent = (1 + (before + minOf(pass, 2).toLong() * (region.end - region.start) + (at - region.start)) * 98 / total).toInt().coerceIn(1, 99)
                progress(percent)
            }) { run ->
                val place = when (region.kind) {
                    RegionKind.TRAILING -> Place(PlaceKind.TRAILING, "", run.offset, run.encoding)
                    else -> if (region.name.isEmpty()) Place(PlaceKind.FILE, "", run.offset, run.encoding) else Place(PlaceKind.REGION, region.name, run.offset, run.encoding)
                }
                val trust = when {
                    region.kind == RegionKind.TECHNICAL -> Trust.NONE
                    region.kind == RegionKind.PICTURE -> Trust.PICTURE
                    run.own && region.kind == RegionKind.TRAILING -> Trust.FIELD
                    else -> Trust.RAW
                }
                search.search(run.text, place, trust)
            }
            before += (region.end - region.start).toLong() * 3
        }
        progress(100)

        val extension = name.substringAfterLast('.', "").lowercase()
        val wrong = extension.takeIf { it.isNotEmpty() && type != null && it !in type.extensions }
        val sorted = search.findings.sortedWith(compareBy({ it.certainty }, { order(it) }))
        return ScanReport(type, wrong, structure.damaged || type == null, structure.limited || search.limited, sorted)
    }

    private fun order(finding: Finding) = when {
        finding.onion != null -> 0
        finding.isLink -> 1
        finding.bytes == null -> 2
        else -> 3
    }

    /** What stands after the image: a known file, unknown data, or only zeros. */
    private fun trailing(data: ByteArray, region: Region, search: TextSearch) {
        var end = region.end
        while (end > region.start && data[end - 1].toInt() == 0) end--
        if (end == region.start) return // padding
        val starts = sequenceOf(region.start) + (region.start + 1 until end).asSequence().filter { isStrongStart(data[it]) }
        for (at in starts) {
            val type = FileType.detect(data, at, region.end) ?: continue
            // Two or three bytes match by chance in the middle of other data.
            if (at > region.start && type !in setOf(FileType.PNG, FileType.ZIP, FileType.RAR, FileType.SEVEN_ZIP, FileType.PDF)) continue
            search.add("trailing", Finding(Certainty.PROBABLE, "", Place(PlaceKind.TRAILING, "", at), emptyList(), bytes = FoundBytes(data, at, region.end, type)))
            return
        }
        search.add("trailing", Finding(Certainty.POSSIBLE, "", Place(PlaceKind.TRAILING, "", region.start), emptyList(), bytes = FoundBytes(data, region.start, region.end, null)))
    }

    private fun isStrongStart(b: Byte) = b.toInt().let { it == 0x89 - 256 || it == 0x50 || it == 0x52 || it == 0x37 || it == 0x25 }
}
