package com.drbaysinger.onionfinder.onion

/** A character that is not in base32, with its 1-based position in the address part (without subdomain and ".onion"). */
data class BadCharacter(val text: String, val position: Int)

sealed interface OnionCheck {
    data object Valid : OnionCheck
    data object WrongChecksum : OnionCheck
    data class UnknownVersion(val version: Int) : OnionCheck
    data object OldV2 : OnionCheck
    data class WrongLength(val length: Int) : OnionCheck
    data class BadCharacters(val characters: List<BadCharacter>) : OnionCheck
    data object NotOnion : OnionCheck
    data object BadPort : OnionCheck
}

/**
 * [address] is the part that was checked. [subdomain] is what stands before it.
 * [hasUncheckedPart] is true when there is a subdomain or a path: a mistake there cannot be detected.
 */
data class OnionResult(val check: OnionCheck, val address: String, val subdomain: String, val hasUncheckedPart: Boolean)

object OnionAddress {
    const val V3_LENGTH = 56
    private const val V2_LENGTH = 16
    private const val SUFFIX = ".onion"
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"

    /** Returns null for empty input. A wrong address is never corrected, because several corrections may be possible. */
    fun check(input: String): OnionResult? {
        // Only A-Z: the full lowercase() turns some look-alike characters into plain Latin letters and hides the mistake.
        val text = input.trim().map { if (it in 'A'..'Z') it + 32 else it }.joinToString("")
        if (text.isEmpty()) return null

        val rest = text.removePrefix("http://").removePrefix("https://")
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val path = rest.substring(authority.length)
        val host = authority.substringBefore(':').removeSuffix(".")
        val port = if (':' in authority) authority.substringAfter(':') else null

        val name = host.removeSuffix(SUFFIX)
        val address = name.substringAfterLast('.')
        val subdomain = name.substringBeforeLast('.', "")
        val check = when {
            // Without a dot it may be an address pasted without ".onion".
            !host.endsWith(SUFFIX) && '.' in host -> OnionCheck.NotOnion
            else -> checkName(address).let { if (it == OnionCheck.Valid && !isPort(port)) OnionCheck.BadPort else it }
        }
        return OnionResult(check, address, subdomain, subdomain.isNotEmpty() || path.length > 1)
    }

    private fun isPort(port: String?): Boolean =
        port == null || (port.length in 1..5 && port.all { it in '0'..'9' } && port.toInt() in 1..65535)

    private fun checkName(address: String): OnionCheck {
        val characters = address.codePoints().toArray()
        val bad = characters.withIndex()
            .filter { (_, c) -> c > 127 || c.toChar() !in ALPHABET }
            .map { (index, c) -> BadCharacter(String(Character.toChars(c)), index + 1) }
        if (bad.isNotEmpty()) return OnionCheck.BadCharacters(bad)
        return when (address.length) {
            V3_LENGTH -> checkV3(address)
            V2_LENGTH -> OnionCheck.OldV2
            else -> OnionCheck.WrongLength(address.length)
        }
    }

    private fun checkV3(address: String): OnionCheck {
        val bytes = decodeBase32(address)
        val key = bytes.copyOfRange(0, 32)
        val version = bytes[34]
        val hash = Sha3.sha256(".onion checksum".toByteArray(Charsets.US_ASCII) + key + version)
        return when {
            hash[0] != bytes[32] || hash[1] != bytes[33] -> OnionCheck.WrongChecksum
            version.toInt() != 3 -> OnionCheck.UnknownVersion(version.toInt() and 0xFF)
            else -> OnionCheck.Valid
        }
    }

    /** 56 characters of 5 bits are exactly 35 bytes, so there is no padding. */
    private fun decodeBase32(text: String): ByteArray {
        val out = ByteArray(text.length * 5 / 8)
        var buffer = 0
        var bits = 0
        var index = 0
        for (c in text) {
            buffer = ((buffer shl 5) or ALPHABET.indexOf(c)) and 0xFFF
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out[index++] = (buffer shr bits).toByte()
            }
        }
        return out
    }
}
