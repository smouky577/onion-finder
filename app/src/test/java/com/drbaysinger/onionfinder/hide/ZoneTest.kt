package com.drbaysinger.onionfinder.hide

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoneTest {
    @Test
    fun sizeInPage() {
        assertEquals(200 to 100, shownSize(200, 100, 4000, 3000))
        assertEquals(400 to 300, shownSize(400, 0, 4000, 3000))
        assertEquals(400 to 300, shownSize(0, 300, 4000, 3000))
        assertEquals(4000 to 3000, shownSize(0, 0, 4000, 3000))
        assertEquals(0 to 0, shownSize(0, 0, 0, 0))
        assertEquals(200 to 0, shownSize(200, 0, 0, 0))
    }

    @Test
    fun zoneFromFinger() {
        assertEquals(Zone(20, 10, 100, 50), zoneBetween(0.1f, 0.1f, 0.5f, 0.5f, 200, 100))
        // In any direction, and not outside the image.
        assertEquals(Zone(20, 10, 100, 50), zoneBetween(0.5f, 0.5f, 0.1f, 0.1f, 200, 100))
        assertEquals(Zone(100, 50, 200, 100), zoneBetween(0.5f, 0.5f, 3f, 2f, 200, 100))
        // A single tap still gives a zone that a finger can hit.
        assertEquals(Zone(180, 180, 220, 220), zoneBetween(0.5f, 0.5f, 0.5f, 0.5f, 400, 400))
        assertEquals(Zone(0, 0, 40, 40), zoneBetween(0f, 0f, 0f, 0f, 400, 400))
        assertEquals(Zone(0, 0, 10, 8), zoneBetween(0.5f, 0.5f, 0.5f, 0.5f, 10, 8))
    }
}
