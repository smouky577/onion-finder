package com.drbaysinger.onionfinder.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.drbaysinger.onionfinder.scan.FileScanner
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Files that the user chose on the phone. */
object UriFile {
    fun nameOf(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
        }.orEmpty()

    /** Returns null when the file is over the limit. The size that the other app reports is not trusted. */
    fun read(context: Context, uri: Uri, check: () -> Unit): ByteArray? {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
        input.use {
            val out = ByteArrayOutputStream(1 shl 20)
            val buffer = ByteArray(1 shl 16)
            while (true) {
                check()
                val count = it.read(buffer)
                if (count < 0) return out.toByteArray()
                if (out.size() + count > FileScanner.MAX_FILE) return null
                out.write(buffer, 0, count)
            }
        }
    }

    /** True for a new file. The system may also give an existing one, and it must not be changed. */
    fun isEmpty(context: Context, uri: Uri): Boolean =
        try { (context.contentResolver.openInputStream(uri) ?: throw IOException()).use { it.read() < 0 } } catch (_: IOException) { false }

    fun write(context: Context, uri: Uri, data: ByteArray) =
        (context.contentResolver.openOutputStream(uri, "w") ?: throw IOException()).use { it.write(data) }
}
