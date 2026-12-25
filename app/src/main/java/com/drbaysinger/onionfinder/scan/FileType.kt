package com.drbaysinger.onionfinder.scan

enum class FileType(val title: String, val extensions: List<String>, val isImage: Boolean = false) {
    JPEG("JPEG", listOf("jpg", "jpeg", "jpe", "jfif"), true),
    PNG("PNG", listOf("png"), true),
    GIF("GIF", listOf("gif"), true),
    WEBP("WebP", listOf("webp"), true),
    BMP("BMP", listOf("bmp", "dib"), true),
    HEIC("HEIC/AVIF", listOf("heic", "heif", "hif", "avif"), true),
    TIFF("TIFF", listOf("tif", "tiff", "dng", "nef", "cr2", "arw"), true),
    MP4("MP4", listOf("mp4", "mov", "m4a", "m4v", "3gp")),
    ZIP("ZIP", listOf("zip", "apk", "jar", "docx", "xlsx", "pptx", "odt", "epub")),
    RAR("RAR", listOf("rar")),
    SEVEN_ZIP("7z", listOf("7z")),
    GZIP("GZIP", listOf("gz", "tgz")),
    PDF("PDF", listOf("pdf")),
    WAV("WAV", listOf("wav")),
    OGG("OGG", listOf("ogg", "oga", "opus")),
    MP3("MP3", listOf("mp3")),
    ;

    companion object {
        /** By the first bytes only; the name of the file is not trusted. */
        fun detect(data: ByteArray, at: Int = 0, end: Int = data.size): FileType? {
            fun has(offset: Int, vararg values: Int) =
                at + offset + values.size <= end && values.indices.all { data[at + offset + it].toInt() and 0xFF == values[it] }
            fun text(offset: Int, value: String) = has(offset, *IntArray(value.length) { value[it].code })
            return when {
                has(0, 0xFF, 0xD8, 0xFF) -> JPEG
                has(0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> PNG
                text(0, "GIF87a") || text(0, "GIF89a") -> GIF
                text(0, "RIFF") && text(8, "WEBP") -> WEBP
                text(0, "RIFF") && text(8, "WAVE") -> WAV
                text(0, "BM") && has(6, 0, 0, 0, 0) -> BMP
                text(4, "ftyp") -> if (listOf("heic", "heix", "mif1", "msf1", "avif", "avis", "hevc").any { text(8, it) }) HEIC else MP4
                has(0, 0x49, 0x49, 0x2A, 0) || has(0, 0x4D, 0x4D, 0, 0x2A) -> TIFF
                has(0, 0x50, 0x4B, 3, 4) -> ZIP
                text(0, "Rar!") && has(4, 0x1A, 7) -> RAR
                has(0, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> SEVEN_ZIP
                has(0, 0x1F, 0x8B, 8) -> GZIP
                text(0, "%PDF-") -> PDF
                text(0, "OggS") -> OGG
                text(0, "ID3") && has(4, 0) -> MP3
                else -> null
            }
        }
    }
}
