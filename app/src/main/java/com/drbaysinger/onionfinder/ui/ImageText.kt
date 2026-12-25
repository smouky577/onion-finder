package com.drbaysinger.onionfinder.ui

import com.drbaysinger.onionfinder.decode.Step
import com.drbaysinger.onionfinder.scan.Certainty
import com.drbaysinger.onionfinder.scan.FoundBytes
import com.drbaysinger.onionfinder.scan.Place
import com.drbaysinger.onionfinder.scan.PixelCheck
import com.drbaysinger.onionfinder.scan.PixelOrder
import com.drbaysinger.onionfinder.scan.PlaceKind
import com.drbaysinger.onionfinder.scan.ScanReport
import com.drbaysinger.onionfinder.scan.TextEncoding

fun describe(certainty: Certainty, bulgarian: Boolean) = when (certainty) {
    Certainty.SURE -> if (bulgarian) "СИГУРНО" else "SURE"
    Certainty.PROBABLE -> if (bulgarian) "ВЕРОЯТНО" else "PROBABLE"
    Certainty.POSSIBLE -> if (bulgarian) "ВЪЗМОЖНО" else "POSSIBLE"
}

fun describe(place: Place, bulgarian: Boolean): String {
    val where = when (place.kind) {
        PlaceKind.METADATA -> if (bulgarian) "метаданни, ${place.detail}" else "metadata, ${place.detail}"
        PlaceKind.REGION -> if (bulgarian) "част ${place.detail} на файла" else "part ${place.detail} of the file"
        PlaceKind.TRAILING -> if (bulgarian) "след края на картинката" else "after the end of the image"
        PlaceKind.FILE -> if (bulgarian) "вътре във файла" else "inside the file"
        PlaceKind.CODE -> if (bulgarian) "код в картинката, ${place.detail}" else "code in the image, ${place.detail}"
        PlaceKind.PIXELS -> place.pixels?.let { describe(it, bulgarian) }.orEmpty()
        PlaceKind.TEXT -> if (bulgarian) "в текста" else "in the text"
        PlaceKind.HIDDEN_TEXT -> if (bulgarian) "скрит текст в страницата" else "hidden text in the page"
        PlaceKind.COMMENT -> if (bulgarian) "HTML коментар" else "HTML comment"
        PlaceKind.ATTRIBUTE -> if (bulgarian) "атрибут ${place.detail}" else "attribute ${place.detail}"
        PlaceKind.SCRIPT -> if (bulgarian) "скрипт (JavaScript)" else "script (JavaScript)"
        PlaceKind.STYLE -> if (bulgarian) "стил (CSS)" else "style (CSS)"
        PlaceKind.DATA_URL -> if (bulgarian) "data: адрес ${place.detail}" else "data: address ${place.detail}"
        PlaceKind.SOURCE -> if (bulgarian) "изходен код на страницата" else "source code of the page"
        PlaceKind.WHITESPACE_ALL -> if (bulgarian) "интервалите и табовете в целия файл" else "spaces and tabs in the whole file"
        PlaceKind.WHITESPACE_ENDS -> if (bulgarian) "интервалите и табовете в края на редовете" else "spaces and tabs at the ends of the lines"
    }
    val offset = if (place.offset < 0) "" else if (bulgarian) ", байт ${place.offset}" else ", byte ${place.offset}"
    val encoding = place.encoding?.takeIf { it != TextEncoding.UTF8 }?.let { ", ${it.title}" }.orEmpty()
    val file = place.file.takeIf { it.isNotEmpty() }?.let { "$it: " }.orEmpty()
    return file + where + offset + encoding
}

private fun describe(order: PixelOrder, bulgarian: Boolean): String {
    val channels = when (order.channels) {
        "Y" -> if (bulgarian) "сивото" else "gray"
        "P" -> if (bulgarian) "номера на цвета" else "the colour number"
        "A" -> if (bulgarian) "прозрачността (A)" else "transparency (A)"
        else -> order.channels
    }
    return if (bulgarian) "в пикселите, най-младши бит на $channels, ${if (order.byColumns) "по колони" else "по редове"}${if (order.lowFirst) ", обърнат ред на битовете" else ""}"
    else "in the pixels, lowest bit of $channels, ${if (order.byColumns) "by columns" else "by rows"}${if (order.lowFirst) ", reversed bit order" else ""}"
}

fun describe(steps: List<Step>, bulgarian: Boolean): String {
    if (steps.isEmpty()) return if (bulgarian) "без разкодиране" else "without decoding"
    return steps.joinToString(" → ") { step ->
        when (step) {
            Step.Base64 -> "base64"
            Step.Base32 -> "base32"
            Step.Hex -> "hex"
            Step.Binary -> if (bulgarian) "двоично" else "binary"
            is Step.Whitespace -> when {
                bulgarian -> if (step.spaceIsOne) "интервал=1, таб=0" else "интервал=0, таб=1"
                else -> if (step.spaceIsOne) "space=1, tab=0" else "space=0, tab=1"
            }
            is Step.Caesar -> if (bulgarian) "Цезар с ${step.shift}" else "Caesar by ${step.shift}"
            Step.Reverse -> if (bulgarian) "отзад напред" else "reversed"
        }
    }
}

fun describe(found: FoundBytes, bulgarian: Boolean): String {
    val size = formatSize(found.size, bulgarian)
    val type = found.type?.title
    return when {
        type == null -> if (bulgarian) "Непознати данни, $size" else "Unknown data, $size"
        bulgarian -> "Файл $type, $size"
        else -> "$type file, $size"
    }
}

fun formatSize(size: Int, bulgarian: Boolean): String = when {
    size < 1024 -> if (bulgarian) "$size байта" else "$size bytes"
    size < 1024 * 1024 -> "${size / 1024} KB"
    else -> "${size / (1024 * 1024)}${if (bulgarian) "," else "."}${size % (1024 * 1024) * 10L / (1024 * 1024)} MB"
}

fun describe(error: ImageError, bulgarian: Boolean) = when (error) {
    ImageError.TOO_BIG -> if (bulgarian) "Файлът е над 50 MB." else "The file is over 50 MB."
    ImageError.EMPTY -> if (bulgarian) "Файлът е празен." else "The file is empty."
    ImageError.UNREADABLE -> if (bulgarian) "Файлът не може да се прочете." else "The file cannot be read."
    ImageError.NO_MEMORY -> if (bulgarian) "Паметта на телефона не стигна за този файл." else "The phone does not have enough memory for this file."
}

fun warnings(report: ScanReport, bulgarian: Boolean): List<String> = buildList {
    val type = report.type
    if (type == null) add(if (bulgarian) "Непознат вид файл. Търсих само текст." else "Unknown kind of file. I only searched for text.")
    else if (report.damaged) add(if (bulgarian) "Файлът е повреден или непълен. Търсих в това, което се чете." else "The file is damaged or incomplete. I searched what can be read.")
    report.wrongExtension?.let {
        add(if (bulgarian) "Името завършва на .$it, но файлът е ${type?.title}." else "The name ends in .$it, but the file is ${type?.title}.")
    }
    if (report.limited) add(tooMuch(bulgarian))
}

/** What was not searched, so that "nothing found" is not misunderstood. */
fun notChecked(report: ScanReport, bulgarian: Boolean): String? {
    if (report.type?.isImage != true) return null
    val pixels = when (report.pixels) {
        PixelCheck.DONE -> null
        PixelCheck.LOSSY ->
            if (bulgarian) "Скрито в най-младшите битове не се търси при ${report.type.title}: записването променя пикселите."
            else "The lowest bits are not searched in ${report.type.title}: saving changes the pixels."
        PixelCheck.NOT_POSSIBLE ->
            if (bulgarian) "Най-младшите битове на тази картинка не са проверени." else "The lowest bits of this image were not checked."
    }
    val codes = if (report.codesChecked) null
    else if (bulgarian) "Картинката не може да се отвори, затова не са търсени QR и баркодове." else "The image cannot be opened, so QR codes and barcodes were not searched."
    return listOfNotNull(pixels, codes).joinToString(" ").ifEmpty { null }
}
