package com.drbaysinger.onionfinder.views

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class EyeViewTest {
    private fun EyeView.on(vararg pixels: Long) = IntArray(pixels.size) { pixels[it].toInt() }.also { apply(it) }
    private fun argb(vararg pixels: Long) = IntArray(pixels.size) { pixels[it].toInt() }

    @Test
    fun channelsBitsAndDark() {
        assertArrayEquals(argb(0xFF121212, 0xFF000000), EyeView.Channel(16, null).on(0x80123456, 0x00000001))
        assertArrayEquals(argb(0xFF808080), EyeView.Channel(24, null).on(0x80123456))
        assertArrayEquals(argb(0xFFFFFFFF, 0xFF000000), EyeView.Channel(0, 0).on(0xFF000001, 0xFFFFFFFE))
        assertArrayEquals(argb(0xFFFFFFFF, 0xFF000000), EyeView.Channel(8, 7).on(0xFF008000, 0xFF007F00))
        assertArrayEquals(argb(0xFF1020F0, 0xFFFFFFFF), EyeView.Dark.on(0x0001020F, 0xFF101010 + 0x111111))
    }
}
