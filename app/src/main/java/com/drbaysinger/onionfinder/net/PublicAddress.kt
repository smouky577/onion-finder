package com.drbaysinger.onionfinder.net

import java.net.Inet6Address
import java.net.InetAddress

/** Tells real internet addresses from the ones of the phone itself and of the home network. */
object PublicAddress {
    fun isPublic(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isAnyLocalAddress || address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress) return false
        val b = address.address.map { it.toInt() and 0xFF }
        if (address !is Inet6Address) return isPublicV4(b)
        return when {
            b[0] and 0xFE == 0xFC -> false // the home network in IPv6
            b.take(12).all { it == 0 } -> false
            b.take(10).all { it == 0 } && b[10] == 0xFF && b[11] == 0xFF -> isPublicV4(b.drop(12))
            // Mobile networks without IPv4 pack the IPv4 address of the site like this.
            b.take(4) == listOf(0, 0x64, 0xFF, 0x9B) -> b.subList(4, 12).all { it == 0 } && isPublicV4(b.drop(12))
            b[0] == 0x20 && b[1] == 0x02 -> isPublicV4(b.subList(2, 6))
            b[0] == 0x20 && b[1] == 0x01 && b[2] == 0 && b[3] == 0 -> false // Teredo
            else -> true
        }
    }

    private fun isPublicV4(b: List<Int>) = when {
        b[0] == 0 || b[0] == 10 || b[0] == 127 || b[0] >= 224 -> false
        b[0] == 100 && b[1] in 64..127 -> false
        b[0] == 169 && b[1] == 254 -> false
        b[0] == 172 && b[1] in 16..31 -> false
        b[0] == 192 && b[1] == 168 -> false
        b[0] == 192 && b[1] == 0 && b[2] == 0 -> false
        b[0] == 198 && b[1] in 18..19 -> false
        else -> true
    }
}
