package com.drbaysinger.onionfinder.scan

import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream

object ExifValues {
    private val written = listOf(
        ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_CAMERA_OWNER_NAME, ExifInterface.TAG_IMAGE_UNIQUE_ID, ExifInterface.TAG_RELATED_SOUND_FILE,
        ExifInterface.TAG_SPECTRAL_SENSITIVITY, ExifInterface.TAG_DEVICE_SETTING_DESCRIPTION,
        ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_PROCESSING_METHOD,
    )
    private val technical = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_SOFTWARE, ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_BODY_SERIAL_NUMBER, ExifInterface.TAG_LENS_SERIAL_NUMBER,
    )

    /** The XMP of formats that [ImageStructure] does not walk is added to [structure]. */
    fun read(data: ByteArray, type: FileType?, structure: ImageStructure): List<MetaValue> {
        if (type == null || !type.isImage || type == FileType.GIF || type == FileType.BMP) return emptyList()
        return try {
            val exif = ExifInterface(ByteArrayInputStream(data))
            val values = mutableListOf<MetaValue>()
            for (tag in written + technical) {
                val text = exif.getAttribute(tag)?.trim('\u0000', ' ')
                if (!text.isNullOrEmpty()) values += MetaValue("EXIF $tag", text, tag in technical || tag == ExifInterface.TAG_IMAGE_UNIQUE_ID)
            }
            exif.latLong?.let { values += MetaValue("EXIF GPS", "${it[0]}, ${it[1]}", true) }
            if (type != FileType.JPEG && type != FileType.PNG) exif.getAttributeBytes(ExifInterface.TAG_XMP)?.let { structure.readXmp(String(it)) }
            values
        } catch (_: Exception) {
            // Damaged EXIF: its bytes are still searched for text.
            emptyList()
        } catch (_: OutOfMemoryError) {
            // The library trusts the lengths in a damaged file and asks for gigabytes.
            emptyList()
        }
    }
}
