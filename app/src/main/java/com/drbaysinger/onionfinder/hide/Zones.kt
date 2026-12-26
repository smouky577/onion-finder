package com.drbaysinger.onionfinder.hide

import kotlin.math.roundToInt

/** The size that the page gives to an image: what is written in it (0 is not written), and the rest from the image itself. */
fun shownSize(width: Int, height: Int, realWidth: Int, realHeight: Int): Pair<Int, Int> {
    val known = realWidth > 0 && realHeight > 0
    return when {
        width > 0 && height > 0 -> width to height
        width > 0 && known -> width to (width.toLong() * realHeight / realWidth).toInt().coerceAtLeast(1)
        height > 0 && known -> (height.toLong() * realWidth / realHeight).toInt().coerceAtLeast(1) to height
        known -> realWidth to realHeight
        else -> width to height
    }
}

/** The finger gives parts of the image from 0 to 1. A zone smaller than a finger is made larger. */
fun zoneBetween(x1: Float, y1: Float, x2: Float, y2: Float, width: Int, height: Int): Zone {
    fun side(a: Float, b: Float, size: Int): Pair<Int, Int> {
        val from = (minOf(a, b).coerceIn(0f, 1f) * size).roundToInt()
        val to = (maxOf(a, b).coerceIn(0f, 1f) * size).roundToInt()
        if (to - from >= MIN_ZONE) return from to to
        val least = minOf(MIN_ZONE, size)
        val start = ((from + to - least) / 2).coerceIn(0, size - least)
        return start to start + least
    }
    val (left, right) = side(x1, x2, width)
    val (top, bottom) = side(y1, y2, height)
    return Zone(left, top, right, bottom)
}

private const val MIN_ZONE = 40
