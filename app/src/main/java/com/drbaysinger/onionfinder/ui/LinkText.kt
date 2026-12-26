package com.drbaysinger.onionfinder.ui

import com.drbaysinger.onionfinder.net.NetError
import com.drbaysinger.onionfinder.page.LinkResult
import com.drbaysinger.onionfinder.page.PageReport
import com.drbaysinger.onionfinder.page.Stage
import com.drbaysinger.onionfinder.scan.Certainty
import com.drbaysinger.onionfinder.scan.Finding

fun describe(error: NetError, bulgarian: Boolean): String = when (error) {
    NetError.BAD_LINK -> if (bulgarian) "Това не е линк, който може да се отвори. Трябва да е http:// или https://." else "This is not a link that can be opened. It must be http:// or https://."
    NetError.BAD_ONION -> if (bulgarian) "Този .onion адрес не е верен. Провери го в „Провери“." else "This .onion address is not right. Check it in \"Check\"."
    NetError.LOCAL -> if (bulgarian) "Линкът води към телефона или домашната мрежа. Такива адреси не се отварят." else "The link leads to the phone or the home network. Such addresses are not opened."
    NetError.NO_TOR -> if (bulgarian) "Пусни Orbot или запази файла от Tor Browser и го избери от телефона." else "Start Orbot, or save the file from Tor Browser and choose it from the phone."
    NetError.TOO_BIG -> if (bulgarian) "Файлът е над 20 MB." else "The file is over 20 MB."
    NetError.TIMEOUT -> if (bulgarian) "Сайтът не отговори навреме." else "The site did not answer in time."
    NetError.REDIRECTS -> if (bulgarian) "Линкът пренасочва повече от 5 пъти." else "The link redirects more than 5 times."
    NetError.NOT_FOUND -> if (bulgarian) "Не е намерено. Провери линка и интернета." else "Not found. Check the link and the internet connection."
    NetError.NOT_SECURE -> if (bulgarian) "Няма сигурна връзка: сертификатът на сайта не е наред." else "There is no secure connection: the certificate of the site is not right."
    NetError.ASK_HTTP -> if (bulgarian) "Линкът е http://, без криптиране." else "The link is http://, without encryption."
    NetError.FAILED -> if (bulgarian) "Не можах да сваля линка." else "I could not download the link."
}

fun describe(failure: LinkFailure, bulgarian: Boolean): String =
    if (failure.error == null) describe(ImageError.NO_MEMORY, bulgarian) else describe(failure.error, bulgarian)

fun describe(progress: LinkProgress, bulgarian: Boolean): String {
    val image = if (progress.image == 0) "" else if (bulgarian) "Картинка ${progress.image} от ${progress.images}. " else "Image ${progress.image} of ${progress.images}. "
    return image + when (progress.stage) {
        Stage.DOWNLOADING -> (if (bulgarian) "Свалям…" else "Downloading…") + if (progress.number > 0) " ${formatSize(progress.number, bulgarian)}" else ""
        Stage.FILES -> if (bulgarian) "Свалям файл ${progress.number} на страницата…" else "Downloading file ${progress.number} of the page…"
        Stage.SEARCHING -> if (bulgarian) "Търся… ${progress.number} %" else "Searching… ${progress.number} %"
    }
}

/** Never says that the page is clean. */
fun summary(findings: List<Finding>, bulgarian: Boolean): String? = when {
    findings.isEmpty() ->
        if (bulgarian) "Не намерих нищо с тези проверки. Може да има нещо, скрито с парола или по друг начин."
        else "I found nothing with these checks. There may be something hidden with a password or in another way."
    findings.all { it.certainty == Certainty.POSSIBLE } ->
        if (bulgarian) "Не намерих нищо сигурно или вероятно. Може да има нещо, скрито с парола или по друг начин."
        else "I found nothing sure or probable. There may be something hidden with a password or in another way."
    else -> null
}

fun kindOf(page: PageReport, bulgarian: Boolean) = if (page.isHtml) "HTML" else if (bulgarian) "текст" else "text"

fun notes(result: LinkResult, bulgarian: Boolean): List<String> = buildList {
    if (result.status >= 400) add(if (bulgarian) "Сайтът върна грешка ${result.status}. Търсих в страницата, която изпрати." else "The site returned error ${result.status}. I searched the page that it sent.")
    if (result.missingFiles > 0) add(if (bulgarian) "Файлове на страницата (.js и .css), които не са проверени: ${result.missingFiles}." else "Files of the page (.js and .css) that were not checked: ${result.missingFiles}.")
    if (result.page?.limited == true) add(tooMuch(bulgarian))
    result.file?.let { addAll(warnings(it, bulgarian)) }
}

/** Faint letters in a picture are found only by a person. */
fun drawnText(result: LinkResult, bulgarian: Boolean): String? {
    val hasImages = result.file?.type?.isImage == true || result.page?.let { it.images.isNotEmpty() || it.embedded.isNotEmpty() } == true
    return if (!hasImages) null
    else if (bulgarian) "Приложението не чете текст, нарисуван в картинка. Погледни я с „Изгледи за окото“."
    else "The app does not read text drawn in an image. Look at it with \"Views for the eye\"."
}

/** For an image that was already searched. */
fun checked(findings: Int, bulgarian: Boolean) = when {
    findings == 0 -> if (bulgarian) "Проверена: не намерих нищо с тези проверки" else "Checked: I found nothing with these checks"
    else -> if (bulgarian) "Проверена: находки $findings" else "Checked: findings $findings"
}

fun tooMuch(bulgarian: Boolean) =
    if (bulgarian) "Има твърде много текст, затова част от него не е проверена докрай." else "There is too much text, so part of it was not checked completely."
