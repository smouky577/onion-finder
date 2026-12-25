package com.drbaysinger.onionfinder.onion

import java.security.MessageDigest
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Sha3Test {
    private fun hex(text: String) = Sha3.sha256(text.toByteArray()).joinToString("") { "%02x".format(it) }

    @Test
    fun officialVectors() {
        assertEquals("a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a", hex(""))
        assertEquals("3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532", hex("abc"))
        assertEquals(
            "41c0dba2a9d6240849100376a8235e2c82e1b9998a999e21db32dd97496d3376",
            hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"),
        )
    }

    /** Every length around the 136-byte block border, against the implementation in the JDK. */
    @Test
    fun matchesJdk() {
        val random = Random(1)
        val jdk = MessageDigest.getInstance("SHA3-256")
        for (length in 0..420) {
            val data = random.nextBytes(length)
            assertArrayEquals("length $length", jdk.digest(data), Sha3.sha256(data))
        }
    }
}
