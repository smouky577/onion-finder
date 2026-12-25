package com.drbaysinger.onionfinder.scan

/** Opens the image with the decoder of the system. */
interface PictureReader {
    /** Not more than [maxPixels] pixels, or null when it cannot be opened. */
    fun picture(data: ByteArray, maxPixels: Int): Picture?

    /** The lowest bits of a lossless WebP. */
    fun webpPlanes(data: ByteArray, tick: () -> Unit): BitPlanes?
}

object FileScanner {
    private const val CODE_PIXELS = 4_000_000
    const val MAX_FILE = 50 * 1024 * 1024

    /**
     * [progress] gets 0..100 and is called often. It may throw to stop the search.
     * [name] is only used to compare the extension with the real type.
     */
    fun scan(data: ByteArray, name: String, reader: PictureReader, progress: (Int) -> Unit): ScanReport {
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

        // Which part of the time goes for the file, the hidden bits and the codes.
        val lossless = type == FileType.PNG || type == FileType.BMP || type == FileType.WEBP && ExactPixels.isLosslessWebp(data)
        val filePart = if (lossless) 20 else 50
        val pixelPart = if (lossless) 50 else 0

        val total = structure.regions.sumOf { (it.end - it.start).toLong() * 3 }.coerceAtLeast(1)
        var before = 0L
        for (region in structure.regions) {
            var pass = 0
            var last = region.start
            TextBytes.find(data, region.start, region.end, tick = { at ->
                if (at < last) pass++ // the same bytes are read as UTF-8 and as UTF-16
                last = at
                percent = (1 + (before + minOf(pass, 2).toLong() * (region.end - region.start) + (at - region.start)) * filePart / total).toInt().coerceIn(1, filePart)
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

        var pixels = if (type == FileType.JPEG || type == FileType.HEIC || type == FileType.WEBP && !lossless) PixelCheck.LOSSY else PixelCheck.NOT_POSSIBLE
        if (lossless) {
            percent = filePart
            val tick = { progress(percent) }
            val planes = when (type) {
                FileType.PNG -> ExactPixels.readPng(data, tick)
                FileType.BMP -> ExactPixels.readBmp(data, tick)
                else -> reader.webpPlanes(data, tick)
            }
            if (planes != null) {
                pixels = PixelCheck.DONE
                PixelSearch.search(planes, search) { part -> percent = filePart + (part * pixelPart).toInt(); progress(percent) }
            }
        }

        val picture = if (type?.isImage == true) reader.picture(data, CODE_PIXELS) else null
        if (picture != null) {
            val before = filePart + pixelPart
            val codes = CodeReader.read(picture) { part -> percent = before + (part * (99 - before)).toInt(); progress(percent) }
            for (code in codes) {
                val place = Place(PlaceKind.CODE, code.format)
                if (code.certainty == Certainty.SURE) search.search(code.text, place, Trust.CODE)
                else search.add("text:${code.text}", Finding(code.certainty, code.text, place, emptyList()))
            }
        }
        progress(100)

        val extension = name.substringAfterLast('.', "").lowercase()
        val wrong = extension.takeIf { it.isNotEmpty() && type != null && it !in type.extensions }
        val sorted = search.findings.sortedWith(compareBy({ it.certainty }, { order(it) }))
        return ScanReport(type, wrong, structure.damaged || type == null, structure.limited || search.limited, pixels, picture != null, sorted)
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
