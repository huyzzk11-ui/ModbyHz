package com.example.vpn

import java.nio.ByteBuffer

data class ParsedDnsPacket(
    val sourceIp: ByteArray,
    val destIp: ByteArray,
    val sourcePort: Int,
    val destPort: Int,
    val dnsPayload: ByteArray,
    val domainName: String,
    val questionEndOffsetInDns: Int
)

object DnsPacketParser {

    fun parseIpv4UdpDns(packet: ByteArray, length: Int): ParsedDnsPacket? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ipHeaderLen = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLen < 20 || length < ipHeaderLen + 8 + 12) return null

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != 17) return null // UDP only

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val udpStart = ipHeaderLen
        val srcPort = ((packet[udpStart].toInt() and 0xFF) shl 8) or (packet[udpStart + 1].toInt() and 0xFF)
        val dstPort = ((packet[udpStart + 2].toInt() and 0xFF) shl 8) or (packet[udpStart + 3].toInt() and 0xFF)
        if (dstPort != 53) return null

        val udpLen = ((packet[udpStart + 4].toInt() and 0xFF) shl 8) or (packet[udpStart + 5].toInt() and 0xFF)
        val dnsStart = udpStart + 8
        val dnsLen = minOf(udpLen - 8, length - dnsStart)
        if (dnsLen < 12) return null

        val dnsPayload = packet.copyOfRange(dnsStart, dnsStart + dnsLen)
        val (domain, qEndOffset) = extractQuestionDomain(dnsPayload) ?: return null

        return ParsedDnsPacket(
            sourceIp = srcIp,
            destIp = dstIp,
            sourcePort = srcPort,
            destPort = dstPort,
            dnsPayload = dnsPayload,
            domainName = domain,
            questionEndOffsetInDns = qEndOffset
        )
    }

    private fun extractQuestionDomain(dns: ByteArray): Pair<String, Int>? {
        if (dns.size < 13) return null
        val qdCount = ((dns[4].toInt() and 0xFF) shl 8) or (dns[5].toInt() and 0xFF)
        if (qdCount < 1) return null

        var pos = 12
        val labels = mutableListOf<String>()
        while (pos < dns.size) {
            val len = dns[pos].toInt() and 0xFF
            pos++
            if (len == 0) break
            if ((len and 0xC0) == 0xC0) {
                // Pointer not expected in standard single question, abort safely
                return null
            }
            if (pos + len > dns.size) return null
            labels.add(String(dns, pos, len, Charsets.US_ASCII))
            pos += len
        }
        // 2 bytes QTYPE + 2 bytes QCLASS
        if (pos + 4 > dns.size) return null
        val domain = labels.joinToString(".").lowercase()
        return domain to (pos + 4)
    }

    fun matchesPattern(domain: String, pattern: String): Boolean {
        val cleanDomain = domain.trim().lowercase().trimEnd('.')
        val cleanPattern = pattern.trim().lowercase().trimEnd('.')
        if (cleanPattern.isEmpty() || cleanDomain.isEmpty()) return false

        return if (cleanPattern.startsWith("*.")) {
            val suffix = cleanPattern.removePrefix("*.")
            cleanDomain == suffix || cleanDomain.endsWith(".$suffix")
        } else {
            cleanDomain == cleanPattern
        }
    }

    fun buildNxDomainDnsPayload(request: ParsedDnsPacket): ByteArray {
        val req = request.dnsPayload
        val qEnd = request.questionEndOffsetInDns.coerceAtMost(req.size)
        val out = ByteArray(qEnd)
        System.arraycopy(req, 0, out, 0, qEnd)

        // Transaction ID stays [0..1]
        // Flags [2..3]: QR=1, Opcode copied, AA=0, TC=0, RD copied, RA=1, Z=0, RCODE=3 (NXDOMAIN)
        val reqByte2 = req[2].toInt() and 0xFF
        val rdBit = reqByte2 and 0x01
        val opcode = reqByte2 and 0x78
        out[2] = (0x80 or opcode or rdBit).toByte()
        out[3] = (0x80 or 0x03).toByte()

        // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        out[4] = 0
        out[5] = 1
        out[6] = 0
        out[7] = 0
        out[8] = 0
        out[9] = 0
        out[10] = 0
        out[11] = 0
        return out
    }

    fun wrapIpv4UdpPacket(
        sourceIp: ByteArray,
        destIp: ByteArray,
        sourcePort: Int,
        destPort: Int,
        payload: ByteArray
    ): ByteArray {
        val totalLen = 20 + 8 + payload.size
        val udpLen = 8 + payload.size
        val packet = ByteArray(totalLen)
        val buf = ByteBuffer.wrap(packet)

        // IPv4 Header (20 bytes)
        buf.put(0x45.toByte()) // Version 4, IHL 5
        buf.put(0x00.toByte()) // TOS
        buf.putShort(totalLen.toShort())
        buf.putShort(0x0000.toShort()) // Identification
        buf.putShort(0x4000.toShort()) // Don't fragment
        buf.put(64.toByte()) // TTL
        buf.put(17.toByte()) // Protocol UDP
        buf.putShort(0x0000.toShort()) // Checksum placeholder
        buf.put(sourceIp)
        buf.put(destIp)

        // Compute IPv4 header checksum
        val ipChecksum = computeChecksum(packet, 0, 20)
        packet[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        // UDP Header (8 bytes)
        buf.putShort(sourcePort.toShort())
        buf.putShort(destPort.toShort())
        buf.putShort(udpLen.toShort())
        buf.putShort(0x0000.toShort()) // UDP checksum placeholder
        buf.put(payload)

        // Compute UDP checksum with IPv4 pseudo-header
        val udpChecksum = computeUdpChecksum(sourceIp, destIp, packet, 20, udpLen)
        packet[26] = ((udpChecksum ushr 8) and 0xFF).toByte()
        packet[27] = (udpChecksum and 0xFF).toByte()

        return packet
    }

    private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        packet: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        var sum = 0L
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += 17L // UDP protocol
        sum += udpLen.toLong()

        var i = udpOffset
        val end = udpOffset + udpLen
        while (i + 1 < end) {
            val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val checksum = (sum.inv() and 0xFFFF).toInt()
        return if (checksum == 0) 0xFFFF else checksum
    }
}
