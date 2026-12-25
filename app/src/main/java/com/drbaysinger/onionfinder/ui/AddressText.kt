package com.drbaysinger.onionfinder.ui

import com.drbaysinger.onionfinder.onion.BadCharacter
import com.drbaysinger.onionfinder.onion.OnionAddress
import com.drbaysinger.onionfinder.onion.OnionCheck

private const val MAX_LISTED = 5

fun describe(check: OnionCheck, bulgarian: Boolean): String = when (check) {
    OnionCheck.Valid ->
        if (bulgarian) "Адресът е цял и без грешка. Това не значи, че сайтът работи."
        else "The address is complete and has no mistakes. This does not mean that the site works."
    OnionCheck.WrongChecksum ->
        if (bulgarian) "Има грешен знак. Провери го пак." else "There is a wrong character. Check it again."
    is OnionCheck.UnknownVersion ->
        if (bulgarian) "Непозната версия на адреса: ${check.version}." else "Unknown address version: ${check.version}."
    OnionCheck.OldV2 ->
        if (bulgarian) "Стар V2 адрес. Tor не го отваря от 2021 г. и не може да се превърне във V3."
        else "Old V2 address. Tor has not opened these since 2021 and it cannot be converted to V3."
    is OnionCheck.WrongLength -> describeLength(check.length, bulgarian)
    is OnionCheck.BadCharacters -> describeBad(check.characters, bulgarian)
    OnionCheck.NotOnion ->
        if (bulgarian) "Това не е .onion адрес. Трябва да завършва на .onion."
        else "This is not a .onion address. It must end in .onion."
    OnionCheck.BadPort ->
        if (bulgarian) "Адресът е цял, но портът след него е грешен. Трябва да е число от 1 до 65535."
        else "The address is complete, but the port after it is wrong. It must be a number from 1 to 65535."
}

private fun describeLength(length: Int, bulgarian: Boolean): String {
    val difference = OnionAddress.V3_LENGTH - length
    return if (bulgarian) {
        val has = "Непълен е или не е адрес. Има ${countBg(length)}"
        if (difference > 0) "$has, до 56 ${if (difference == 1) "липсва" else "липсват"} $difference."
        else "$has, с ${-difference} повече от 56."
    } else {
        val has = "It is incomplete or not an address. It has $length ${if (length == 1) "character" else "characters"}"
        if (difference > 0) "$has, $difference short of 56." else "$has, ${-difference} more than 56."
    }
}

private fun countBg(count: Int) = if (count == 1) "1 знак" else "$count знака"

private fun describeBad(characters: List<BadCharacter>, bulgarian: Boolean): String {
    val listed = characters.take(MAX_LISTED).joinToString(", ") { bad ->
        val name = nameOf(bad.text, bulgarian)
        if (bulgarian) "$name на позиция ${bad.position}" else "$name at position ${bad.position}"
    }
    val more = characters.size - MAX_LISTED
    return if (bulgarian) {
        val title = if (characters.size == 1) "Непозволен знак" else "Непозволени знаци"
        "$title: $listed${if (more > 0) " и още $more" else ""}. Позволени са само a-z и 2-7. Цифрите 0, 1, 8 и 9 не се срещат."
    } else {
        val title = if (characters.size == 1) "Character that is not allowed" else "Characters that are not allowed"
        "$title: $listed${if (more > 0) " and $more more" else ""}. Only a-z and 2-7 are allowed. The digits 0, 1, 8 and 9 never appear."
    }
}

/** Invisible and look-alike characters need a word, otherwise the message would look wrong. */
private fun nameOf(text: String, bulgarian: Boolean): String {
    val code = text.codePointAt(0)
    return when {
        text == "\n" || text == "\r" -> if (bulgarian) "нов ред" else "line break"
        Character.isWhitespace(code) || Character.isSpaceChar(code) -> if (bulgarian) "интервал" else "space"
        Character.isISOControl(code) || Character.getType(code) == Character.FORMAT.toInt() -> if (bulgarian) "невидим знак" else "invisible character"
        Character.UnicodeBlock.of(code) == Character.UnicodeBlock.CYRILLIC -> if (bulgarian) "„$text“ (кирилица)" else "\"$text\" (Cyrillic)"
        else -> if (bulgarian) "„$text“" else "\"$text\""
    }
}
