package com.drbaysinger.onionfinder.onion

import java.security.MessageDigest
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnionAddressTest {
    private val alphabet = "abcdefghijklmnopqrstuvwxyz234567"
    private val random = Random(20261225)

    /** Built with the JDK hash and its own base32, so a mistake in the app cannot hide here. */
    private fun create(version: Int = 3): String {
        val key = random.nextBytes(32)
        val hash = MessageDigest.getInstance("SHA3-256").digest(".onion checksum".toByteArray() + key + version.toByte())
        val bits = (key + hash[0] + hash[1] + version.toByte()).joinToString("") { (it.toInt() and 0xFF).toString(2).padStart(8, '0') }
        return bits.chunked(5).joinToString("") { alphabet[it.toInt(2)].toString() }
    }

    private fun check(input: String) = OnionAddress.check(input)?.check

    @Test
    fun acceptsCreatedAddresses() = repeat(500) { assertEquals(OnionCheck.Valid, check(create() + ".onion")) }

    /** The examples in the Tor specification (rend-spec-v3), not from any puzzle. */
    @Test
    fun acceptsExamplesFromTorSpecification() {
        for (name in listOf(
            "pg6mmjiyjmcrsslvykfwnntlaru7p5svn6y2ymmju6nubxndf4pscryd",
            "sp3k262uwy4r2k3ycr5awluarykdpag6a7y33jxop4cs2lu5uz5sseqd",
            "xa4r2iadxm55fbnqgwwi5mymqdcofiu3w6rpbtqn7b2dyn7mgwj64jyd",
        )) assertEquals(name, OnionCheck.Valid, check("$name.onion"))
    }

    /**
     * Every position with every other character. The checksum is 16 bits, so about 1 in 65536 changes passes by chance.
     * The seed is fixed, so the result is always the same.
     */
    @Test
    fun rejectsOneChangedCharacter() {
        val address = create()
        for (position in address.indices) for (c in alphabet) {
            if (c == address[position]) continue
            val changed = address.replaceRange(position, position + 1, c.toString())
            assertEquals(changed, OnionCheck.WrongChecksum, check("$changed.onion"))
        }
    }

    @Test
    fun acceptsEveryWayOfWriting() {
        val a = create()
        for (text in listOf(
            a, "$a.onion", "  $a.onion \n", a.uppercase() + ".ONION", "http://$a.onion", "HTTPS://$a.onion/", "$a.onion.",
            "http://www.$a.onion:8080/path/page?x=1#y", "a.b.$a.onion", "$a.onion?x=http://b.com", "$a.onion:80",
        )) {
            val result = OnionAddress.check(text)!!
            assertEquals(text, OnionCheck.Valid, result.check)
            assertEquals(text, a, result.address)
        }
        assertEquals("a.b", OnionAddress.check("a.b.$a.onion")!!.subdomain)
    }

    @Test
    fun saysWhenSomethingWasNotChecked() {
        val a = create()
        assertTrue(OnionAddress.check("www.$a.onion")!!.hasUncheckedPart)
        assertTrue(OnionAddress.check("$a.onion/x")!!.hasUncheckedPart)
        assertEquals(false, OnionAddress.check("http://$a.onion:80/")!!.hasUncheckedPart)
    }

    @Test
    fun reportsOtherVersion() = assertEquals(OnionCheck.UnknownVersion(4), check(create(version = 4)))

    @Test
    fun reportsLength() {
        val a = create()
        assertEquals(OnionCheck.OldV2, check("abcdefghij234567.onion"))
        assertEquals(OnionCheck.WrongLength(55), check(a.dropLast(1) + ".onion"))
        assertEquals(OnionCheck.WrongLength(57), check(a + "a.onion"))
        assertEquals(OnionCheck.WrongLength(0), check(".onion"))
        assertEquals(OnionCheck.WrongLength(0), check("http://"))
    }

    @Test
    fun reportsCharacterAndPosition() {
        val a = create()
        fun bad(index: Int, c: String) = check("http://www." + a.replaceRange(index, index + 1, c) + ".onion")
        for (c in listOf("0", "1", "8", "9", "-", " ", "\n", "а", "\u212A", "😀")) {
            assertEquals(c, OnionCheck.BadCharacters(listOf(BadCharacter(c, 5))), bad(4, c))
        }
        assertEquals(OnionCheck.BadCharacters(listOf(BadCharacter("😀", 1), BadCharacter("1", 3))), check("😀a1.onion"))
    }

    @Test
    fun reportsOtherSitesAndPorts() {
        val a = create()
        assertEquals(OnionCheck.NotOnion, check("https://example.com/$a.onion"))
        assertEquals(OnionCheck.NotOnion, check("$a.onion.example.com"))
        for (port in listOf("", "0", "65536", "abc", "99999999999", "80:80")) assertEquals(port, OnionCheck.BadPort, check("$a.onion:$port"))
        assertNull(OnionAddress.check("  \n "))
    }

    @Test
    fun neverCrashesOnRandomText() {
        repeat(20_000) {
            val text = String(CharArray(random.nextInt(80)) { if (random.nextInt(4) == 0) random.nextInt(0x10000).toChar() else "ab2.:/?#1 onion"[random.nextInt(15)] })
            OnionAddress.check(text)
        }
    }
}
