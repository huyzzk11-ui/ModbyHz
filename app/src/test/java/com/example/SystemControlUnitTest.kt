package com.example

import com.example.shizuku.CommandLogBuffer
import com.example.shizuku.ShellResult
import com.example.vpn.DnsPacketParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemControlUnitTest {

    @Test
    fun wildcardDomainMatchingWorksCorrectly() {
        assertTrue(DnsPacketParser.matchesPattern("a.cdn.game.com", "*.cdn.game.com"))
        assertTrue(DnsPacketParser.matchesPattern("sub.a.cdn.game.com", "*.cdn.game.com"))
        assertTrue(DnsPacketParser.matchesPattern("cdn.game.com", "*.cdn.game.com"))
        assertFalse(DnsPacketParser.matchesPattern("auth.game.com", "*.cdn.game.com"))
        assertTrue(DnsPacketParser.matchesPattern("auth.game.com", "auth.game.com"))
    }

    @Test
    fun parseAndBuildNxDomainResponse() {
        // Minimal DNS query for "a.com"
        val dnsQuery = byteArrayOf(
            0x12, 0x34, // ID
            0x01, 0x00, // Flags: standard query, RD=1
            0x00, 0x01, // QDCOUNT=1
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x01, 'a'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00,
            0x00, 0x01, // QTYPE=A
            0x00, 0x01  // QCLASS=IN
        )
        val ipPacket = DnsPacketParser.wrapIpv4UdpPacket(
            sourceIp = byteArrayOf(10, 10, 0, 2),
            destIp = byteArrayOf(10, 10, 0, 1),
            sourcePort = 54321,
            destPort = 53,
            payload = dnsQuery
        )

        val parsed = DnsPacketParser.parseIpv4UdpDns(ipPacket, ipPacket.size)
        assertNotNull(parsed)
        assertEquals("a.com", parsed!!.domainName)

        val nx = DnsPacketParser.buildNxDomainDnsPayload(parsed)
        assertEquals(0x12.toByte(), nx[0])
        assertEquals(0x34.toByte(), nx[1])
        assertEquals(0x03, nx[3].toInt() and 0x0F) // RCODE=3 NXDOMAIN
    }

    @Test
    fun commandLogRingBufferCapsAtCapacity() {
        val buffer = CommandLogBuffer(capacity = 3)
        repeat(5) { idx ->
            buffer.append("cmd $idx", ShellResult(0, "ok", ""), 10L)
        }
        val entries = buffer.logs.value
        assertEquals(3, entries.size)
        assertEquals("cmd 4", entries.first().command)
        assertEquals("cmd 2", entries.last().command)
    }
}
