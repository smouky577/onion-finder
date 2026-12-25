package com.drbaysinger.onionfinder.ui

import com.drbaysinger.onionfinder.onion.BadCharacter
import com.drbaysinger.onionfinder.onion.OnionCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressTextTest {
    private fun bg(check: OnionCheck) = describe(check, true)

    @Test
    fun length() {
        assertEquals("Непълен е или не е адрес. Има 40 знака, до 56 липсват 16.", bg(OnionCheck.WrongLength(40)))
        assertEquals("Непълен е или не е адрес. Има 55 знака, до 56 липсва 1.", bg(OnionCheck.WrongLength(55)))
        assertEquals("Непълен е или не е адрес. Има 58 знака, с 2 повече от 56.", bg(OnionCheck.WrongLength(58)))
        assertEquals("It is incomplete or not an address. It has 1 character, 55 short of 56.", describe(OnionCheck.WrongLength(1), false))
    }

    @Test
    fun badCharacters() {
        val text = bg(OnionCheck.BadCharacters(listOf(BadCharacter("1", 5), BadCharacter("а", 7), BadCharacter(" ", 9))))
        assertTrue(text, text.startsWith("Непозволени знаци: „1“ на позиция 5, „а“ (кирилица) на позиция 7, интервал на позиция 9."))
        val many = bg(OnionCheck.BadCharacters(List(8) { BadCharacter("0", it + 1) }))
        assertTrue(many, "на позиция 5 и още 3." in many)
    }
}
