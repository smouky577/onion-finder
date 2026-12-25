package com.drbaysinger.onionfinder.views

/** One way of looking at the pixels. All results are opaque. */
sealed interface EyeView {
    /** Everything nearly black becomes visible: 0..15 is stretched to 0..240. */
    data object Dark : EyeView

    /** [shift] is where the channel stands in ARGB: 16 red, 8 green, 0 blue, 24 transparency. [bit] is 0..7, or null for the whole channel. */
    data class Channel(val shift: Int, val bit: Int?) : EyeView
}

/** Changes [pixels] in place. */
fun EyeView.apply(pixels: IntArray) {
    when (this) {
        EyeView.Dark -> for (i in pixels.indices) {
            val p = pixels[i]
            fun stretch(shift: Int) = minOf(255, (p shr shift and 0xFF) * 16) shl shift
            pixels[i] = OPAQUE or stretch(16) or stretch(8) or stretch(0)
        }
        is EyeView.Channel -> for (i in pixels.indices) {
            val value = pixels[i] ushr shift and 0xFF
            val shown = if (bit == null) value else if (value shr bit and 1 != 0) 255 else 0
            pixels[i] = OPAQUE or (shown * 0x010101)
        }
    }
}

private const val OPAQUE = 0xFF shl 24
