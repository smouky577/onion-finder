package com.drbaysinger.onionfinder.ui

import com.drbaysinger.onionfinder.hide.HideError
import com.drbaysinger.onionfinder.hide.HideMethod
import com.drbaysinger.onionfinder.hide.Verdict

fun title(method: HideMethod, bulgarian: Boolean) = when (method) {
    HideMethod.DATA -> if (bulgarian) "В елемент (data-*, base64)" else "In an element (data-*, base64)"
    HideMethod.ONCLICK -> if (bulgarian) "При докосване на елемент (onclick, base64)" else "On a tap on an element (onclick, base64)"
    HideMethod.AREA -> if (bulgarian) "Невидима зона върху картинка" else "Invisible zone on an image"
    HideMethod.COMMENT -> if (bulgarian) "HTML коментар, чист" else "HTML comment, plain"
    HideMethod.COMMENT_BASE64 -> if (bulgarian) "HTML коментар, base64" else "HTML comment, base64"
    HideMethod.WHITESPACE -> if (bulgarian) "Интервали и табове" else "Spaces and tabs"
}

fun explain(method: HideMethod, bulgarian: Boolean) = when (method) {
    HideMethod.DATA -> if (bulgarian) "Нищо не се вижда и не се променя в страницата." else "Nothing is visible or different in the page."
    HideMethod.ONCLICK -> if (bulgarian) "Докосването на елемента отваря адреса." else "A tap on the element opens the address."
    HideMethod.AREA ->
        if (bulgarian) "Докосването на зоната отваря адреса. Той се вижда в кода. Ако сайтът преоразмерява картинката, зоната се мести."
        else "A tap on the zone opens the address. It is visible in the code. If the site resizes the image, the zone moves."
    HideMethod.COMMENT -> if (bulgarian) "Вижда се веднага, щом някой отвори кода." else "Visible as soon as someone opens the code."
    HideMethod.COMMENT_BASE64 -> if (bulgarian) "В кода стои кодиран." else "It is encoded in the code."
    HideMethod.WHITESPACE -> if (bulgarian) "В края на редовете: интервал=1, таб=0." else "At the ends of the lines: space=1, tab=0."
}

fun describe(error: HideError, bulgarian: Boolean) = when (error) {
    HideError.NOT_HTML -> if (bulgarian) "В текстов файл може само с интервали и табове." else "In a text file only spaces and tabs are possible."
    HideError.NOT_ADDRESS -> if (bulgarian) "Този начин е само за адрес: .onion, http:// или https://." else "This way is only for an address: .onion, http:// or https://."
    HideError.TAKEN -> if (bulgarian) "Този елемент вече прави нещо при докосване. Избери друг." else "This element already does something on a tap. Choose another one."
    HideError.DASHES -> if (bulgarian) "В чист коментар не може да има „--“. Избери коментар с base64." else "A plain comment cannot contain \"--\". Choose the comment with base64."
    HideError.ENCODING -> if (bulgarian) "Кодировката на страницата няма тези букви. Избери начин с base64 или с интервали и табове." else "The encoding of the page does not have these letters. Choose a way with base64 or with spaces and tabs."
    HideError.NO_PLACE -> if (bulgarian) "В този файл няма сигурно място за този начин. Избери друг." else "This file has no safe place for this way. Choose another one."
}

fun describe(error: SourceError, bulgarian: Boolean) = when (error) {
    is SourceError.File -> describe(error.error, bulgarian)
    is SourceError.Net -> describe(error.error, bulgarian)
    is SourceError.Status -> if (bulgarian) "Сайтът върна грешка ${error.code}, затова няма копие." else "The site returned error ${error.code}, so there is no copy."
    SourceError.OnlyHttps -> if (bulgarian) "Копие се сваля само от https:// линк. Друга страница запази и я избери от телефона." else "A copy is downloaded only from an https:// link. Save any other page and choose it from the phone."
    SourceError.NotText -> if (bulgarian) "Това не е HTML страница или текстов файл." else "This is not an HTML page or a text file."
}

fun describe(error: SaveError, bulgarian: Boolean) = when (error) {
    SaveError.EXISTS -> if (bulgarian) "Този файл вече съществува и не е променен. Запази с ново име." else "This file already exists and was not changed. Save with a new name."
    SaveError.FAILED -> if (bulgarian) "Не се записа. Опитай пак." else "Not saved. Try again."
    SaveError.DIFFERENT -> if (bulgarian) "Записаният файл е различен от очаквания. Не го ползвай." else "The saved file is different from what was expected. Do not use it."
}

fun describe(verdict: Verdict, bulgarian: Boolean) = when (verdict) {
    Verdict.SAME -> if (bulgarian) "Записано. Проверих новия файл: намерен и същият." else "Saved. I checked the new file: found, and the same."
    Verdict.ONLY_ADDRESS -> if (bulgarian) "Записано. При проверката намерих адреса, но не и целия текст." else "Saved. The check found the address, but not the whole text."
    Verdict.NOT_FOUND -> if (bulgarian) "Записано, но търсенето не го намира в новия файл. Опитай с друг начин или с по-дълъг текст." else "Saved, but the search does not find it in the new file. Try another way or a longer text."
}

fun describe(work: HideWork, percent: Int, bulgarian: Boolean) = when (work) {
    HideWork.READING -> if (bulgarian) "Чета файла…" else "Reading the file…"
    HideWork.DOWNLOADING -> if (bulgarian) "Свалям…" else "Downloading…"
    HideWork.HIDING -> if (bulgarian) "Подготвям…" else "Preparing…"
    HideWork.SAVING -> if (bulgarian) "Записвам…" else "Saving…"
    HideWork.CHECKING -> if (bulgarian) "Проверявам новия файл… $percent %" else "Checking the new file… $percent %"
}

/** Spaces and tabs cannot be seen, so they get a sign. Line breaks in the code too. */
fun visible(text: String, method: HideMethod) =
    if (method == HideMethod.WHITESPACE) text.replace(' ', '·').replace('\t', '→') else text.replace("\r\n", "\n").replace("\n", "↵\n").trimEnd('\n').trimStart()
