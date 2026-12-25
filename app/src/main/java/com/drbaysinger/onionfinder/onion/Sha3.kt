package com.drbaysinger.onionfinder.onion

/**
 * SHA3-256 (FIPS 202). Older Android versions do not have it.
 * Not the same as Keccak-256: the padding byte here is 0x06, there it is 0x01.
 */
@OptIn(ExperimentalUnsignedTypes::class)
object Sha3 {
    private const val RATE = 136

    private val roundConstants = ulongArrayOf(
        0x0000000000000001u, 0x0000000000008082u, 0x800000000000808Au, 0x8000000080008000u,
        0x000000000000808Bu, 0x0000000080000001u, 0x8000000080008081u, 0x8000000000008009u,
        0x000000000000008Au, 0x0000000000000088u, 0x0000000080008009u, 0x000000008000000Au,
        0x000000008000808Bu, 0x800000000000008Bu, 0x8000000000008089u, 0x8000000000008003u,
        0x8000000000008002u, 0x8000000000000080u, 0x000000000000800Au, 0x800000008000000Au,
        0x8000000080008081u, 0x8000000000008080u, 0x0000000080000001u, 0x8000000080008008u,
    )
    private val rotations = intArrayOf(1, 3, 6, 10, 15, 21, 28, 36, 45, 55, 2, 14, 27, 41, 56, 8, 25, 43, 62, 18, 39, 61, 20, 44)
    private val lanes = intArrayOf(10, 7, 11, 17, 18, 3, 5, 16, 8, 21, 24, 4, 15, 23, 19, 13, 12, 2, 20, 14, 22, 9, 6, 1)

    fun sha256(input: ByteArray): ByteArray {
        val padded = input.copyOf((input.size / RATE + 1) * RATE)
        padded[input.size] = 0x06
        padded[padded.size - 1] = (padded[padded.size - 1].toInt() or 0x80).toByte()

        val state = LongArray(25)
        for (block in padded.indices step RATE) {
            for (i in 0 until RATE) {
                state[i / 8] = state[i / 8] xor ((padded[block + i].toLong() and 0xFF) shl (8 * (i % 8)))
            }
            permute(state)
        }
        return ByteArray(32) { (state[it / 8] ushr (8 * (it % 8))).toByte() }
    }

    private fun permute(a: LongArray) {
        val c = LongArray(5)
        for (round in 0 until 24) {
            for (x in 0 until 5) c[x] = a[x] xor a[x + 5] xor a[x + 10] xor a[x + 15] xor a[x + 20]
            for (x in 0 until 5) {
                val d = c[(x + 4) % 5] xor c[(x + 1) % 5].rotateLeft(1)
                for (y in 0 until 25 step 5) a[x + y] = a[x + y] xor d
            }
            var moving = a[1]
            for (i in 0 until 24) {
                val next = a[lanes[i]]
                a[lanes[i]] = moving.rotateLeft(rotations[i])
                moving = next
            }
            for (y in 0 until 25 step 5) {
                for (x in 0 until 5) c[x] = a[y + x]
                for (x in 0 until 5) a[y + x] = c[x] xor (c[(x + 1) % 5].inv() and c[(x + 2) % 5])
            }
            a[0] = a[0] xor roundConstants[round].toLong()
        }
    }
}
