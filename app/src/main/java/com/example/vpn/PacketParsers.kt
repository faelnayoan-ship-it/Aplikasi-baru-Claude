package com.example.vpn

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.ByteBuffer

object PacketParsers {

    const val PROTO_ICMP = 1
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17
    const val PROTO_ICMPV6 = 58

    const val TCP_FIN = 0x01
    const val TCP_SYN = 0x02
    const val TCP_RST = 0x04
    const val TCP_PSH = 0x08
    const val TCP_ACK = 0x10

    data class IpPacketInfo(
        val version: Int,
        val protocol: Int,
        val headerLength: Int,
        val totalLength: Int,
        val srcAddress: ByteArray,
        val dstAddress: ByteArray,
        val payloadOffset: Int,
        val payloadLength: Int
    ) {
        fun srcInetAddress(): InetAddress = InetAddress.getByAddress(srcAddress)
        fun dstInetAddress(): InetAddress = InetAddress.getByAddress(dstAddress)
        fun dstIpString(): String = formatIp(dstAddress)
        fun srcIpString(): String = formatIp(srcAddress)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is IpPacketInfo) return false
            return version == other.version &&
                protocol == other.protocol &&
                headerLength == other.headerLength &&
                totalLength == other.totalLength &&
                srcAddress.contentEquals(other.srcAddress) &&
                dstAddress.contentEquals(other.dstAddress) &&
                payloadOffset == other.payloadOffset &&
                payloadLength == other.payloadLength
        }

        override fun hashCode(): Int {
            var result = version
            result = 31 * result + protocol
            result = 31 * result + srcAddress.contentHashCode()
            result = 31 * result + dstAddress.contentHashCode()
            return result
        }
    }

    data class UdpPacketInfo(
        val srcPort: Int,
        val dstPort: Int,
        val length: Int,
        val checksum: Int,
        val payloadOffset: Int,
        val payloadLength: Int
    )

    data class TcpPacketInfo(
        val srcPort: Int,
        val dstPort: Int,
        val seqNum: Long,
        val ackNum: Long,
        val headerLength: Int,
        val flags: Int,
        val window: Int,
        val payloadOffset: Int,
        val payloadLength: Int
    ) {
        val isSyn: Boolean get() = (flags and TCP_SYN) != 0
        val isAck: Boolean get() = (flags and TCP_ACK) != 0
        val isFin: Boolean get() = (flags and TCP_FIN) != 0
        val isRst: Boolean get() = (flags and TCP_RST) != 0
        val isPsh: Boolean get() = (flags and TCP_PSH) != 0
    }

    fun parseIpPacket(buffer: ByteArray, length: Int): IpPacketInfo? {
        if (length < 1) return null
        val version = (buffer[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4(buffer, length)
            6 -> parseIpv6(buffer, length)
            else -> null
        }
    }

    private fun parseIpv4(buffer: ByteArray, length: Int): IpPacketInfo? {
        if (length < 20) return null
        val ihl = (buffer[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl) return null
        val totalLen = ((buffer[2].toInt() and 0xFF) shl 8) or (buffer[3].toInt() and 0xFF)
        if (totalLen < ihl || totalLen > length) return null
        val protocol = buffer[9].toInt() and 0xFF
        val src = buffer.copyOfRange(12, 16)
        val dst = buffer.copyOfRange(16, 20)
        return IpPacketInfo(
            version = 4,
            protocol = protocol,
            headerLength = ihl,
            totalLength = totalLen,
            srcAddress = src,
            dstAddress = dst,
            payloadOffset = ihl,
            payloadLength = totalLen - ihl
        )
    }

    private fun parseIpv6(buffer: ByteArray, length: Int): IpPacketInfo? {
        if (length < 40) return null
        val payloadLen = ((buffer[4].toInt() and 0xFF) shl 8) or (buffer[5].toInt() and 0xFF)
        val totalLen = 40 + payloadLen
        if (totalLen > length) return null
        var nextHeader = buffer[6].toInt() and 0xFF
        val src = buffer.copyOfRange(8, 24)
        val dst = buffer.copyOfRange(24, 40)
        var offset = 40
        var remaining = payloadLen

        // Walk standard IPv6 extension headers safely
        var extCount = 0
        while (extCount < 8 && isIpv6ExtensionHeader(nextHeader)) {
            if (remaining < 8 || offset + 8 > totalLen) return null
            val next = buffer[offset].toInt() and 0xFF
            val extLen = if (nextHeader == 44) {
                8 // Fragment header is fixed 8 bytes
            } else {
                ((buffer[offset + 1].toInt() and 0xFF) + 1) * 8
            }
            if (extLen > remaining || offset + extLen > totalLen) return null
            nextHeader = next
            offset += extLen
            remaining -= extLen
            extCount++
        }

        return IpPacketInfo(
            version = 6,
            protocol = nextHeader,
            headerLength = offset,
            totalLength = totalLen,
            srcAddress = src,
            dstAddress = dst,
            payloadOffset = offset,
            payloadLength = remaining
        )
    }

    private fun isIpv6ExtensionHeader(nextHeader: Int): Boolean {
        return nextHeader == 0 || nextHeader == 43 || nextHeader == 44 || nextHeader == 60
    }

    fun parseUdp(buffer: ByteArray, ip: IpPacketInfo): UdpPacketInfo? {
        if (ip.protocol != PROTO_UDP || ip.payloadLength < 8) return null
        val off = ip.payloadOffset
        if (off + 8 > buffer.size) return null
        val srcPort = readUInt16(buffer, off)
        val dstPort = readUInt16(buffer, off + 2)
        val udpLen = readUInt16(buffer, off + 4)
        val checksum = readUInt16(buffer, off + 6)
        if (udpLen < 8 || udpLen > ip.payloadLength) return null
        return UdpPacketInfo(
            srcPort = srcPort,
            dstPort = dstPort,
            length = udpLen,
            checksum = checksum,
            payloadOffset = off + 8,
            payloadLength = udpLen - 8
        )
    }

    fun parseTcp(buffer: ByteArray, ip: IpPacketInfo): TcpPacketInfo? {
        if (ip.protocol != PROTO_TCP || ip.payloadLength < 20) return null
        val off = ip.payloadOffset
        if (off + 20 > buffer.size) return null
        val srcPort = readUInt16(buffer, off)
        val dstPort = readUInt16(buffer, off + 2)
        val seqNum = readUInt32(buffer, off + 4)
        val ackNum = readUInt32(buffer, off + 8)
        val dataOffset = ((buffer[off + 12].toInt() ushr 4) and 0x0F) * 4
        if (dataOffset < 20 || dataOffset > ip.payloadLength) return null
        val flags = buffer[off + 13].toInt() and 0xFF
        val window = readUInt16(buffer, off + 14)
        return TcpPacketInfo(
            srcPort = srcPort,
            dstPort = dstPort,
            seqNum = seqNum,
            ackNum = ackNum,
            headerLength = dataOffset,
            flags = flags,
            window = window,
            payloadOffset = off + dataOffset,
            payloadLength = ip.payloadLength - dataOffset
        )
    }

    /**
     * Parses TLS ClientHello SNI (Server Name Indication) without decrypting anything.
     * Returns normalized lowercase hostname or null if not a TLS ClientHello / no SNI.
     */
    fun extractTlsSni(buffer: ByteArray, offset: Int, length: Int): String? {
        if (length < 44 || offset + length > buffer.size) return null
        // TLS Record Header: ContentType = 0x16 (Handshake)
        if ((buffer[offset].toInt() and 0xFF) != 0x16) return null
        val tlsMajor = buffer[offset + 1].toInt() and 0xFF
        if (tlsMajor != 0x03) return null
        val recordLen = readUInt16(buffer, offset + 3)
        if (recordLen < 38 || 5 + recordLen > length) return null

        // Handshake Header: HandshakeType = 0x01 (ClientHello)
        var pos = offset + 5
        val end = offset + 5 + recordLen
        if ((buffer[pos].toInt() and 0xFF) != 0x01) return null
        pos += 4 // type (1) + length (3)

        // client_version (2) + random (32)
        pos += 34
        if (pos >= end) return null

        // session_id
        val sessionIdLen = buffer[pos].toInt() and 0xFF
        pos += 1 + sessionIdLen
        if (pos + 2 > end) return null

        // cipher_suites
        val cipherSuitesLen = readUInt16(buffer, pos)
        pos += 2 + cipherSuitesLen
        if (pos + 1 > end) return null

        // compression_methods
        val compressionLen = buffer[pos].toInt() and 0xFF
        pos += 1 + compressionLen
        if (pos + 2 > end) return null

        // extensions
        val extensionsLen = readUInt16(buffer, pos)
        pos += 2
        val extEnd = minOf(end, pos + extensionsLen)

        while (pos + 4 <= extEnd) {
            val extType = readUInt16(buffer, pos)
            val extLen = readUInt16(buffer, pos + 2)
            pos += 4
            if (pos + extLen > extEnd) break

            if (extType == 0x0000 && extLen >= 5) { // server_name extension
                val listLen = readUInt16(buffer, pos)
                var sniPos = pos + 2
                val sniEnd = minOf(pos + extLen, sniPos + listLen)
                while (sniPos + 3 <= sniEnd) {
                    val nameType = buffer[sniPos].toInt() and 0xFF
                    val nameLen = readUInt16(buffer, sniPos + 1)
                    sniPos += 3
                    if (sniPos + nameLen > sniEnd) break
                    if (nameType == 0 && nameLen > 0 && nameLen <= 253) {
                        return String(buffer, sniPos, nameLen, Charsets.US_ASCII)
                            .trimEnd('.')
                            .lowercase()
                    }
                    sniPos += nameLen
                }
            }
            pos += extLen
        }
        return null
    }

    fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
        payloadOffset: Int = 0,
        payloadLength: Int = payload.size
    ): ByteArray {
        val udpLen = 8 + payloadLength
        val totalLen = 20 + udpLen
        val out = ByteArray(totalLen)

        // IPv4 header
        out[0] = 0x45.toByte()
        out[1] = 0x00
        writeUInt16(out, 2, totalLen)
        writeUInt16(out, 4, (System.nanoTime() and 0xFFFF).toInt())
        writeUInt16(out, 6, 0x4000) // Don't fragment
        out[8] = 64 // TTL
        out[9] = PROTO_UDP.toByte()
        System.arraycopy(srcIp, 0, out, 12, 4)
        System.arraycopy(dstIp, 0, out, 16, 4)
        val ipCsum = computeIpChecksum(out, 0, 20)
        writeUInt16(out, 10, ipCsum)

        // UDP header
        writeUInt16(out, 20, srcPort)
        writeUInt16(out, 22, dstPort)
        writeUInt16(out, 24, udpLen)
        System.arraycopy(payload, payloadOffset, out, 28, payloadLength)
        val udpCsum = computeTransportChecksumIpv4(srcIp, dstIp, PROTO_UDP, out, 20, udpLen)
        writeUInt16(out, 26, if (udpCsum == 0) 0xFFFF else udpCsum)

        return out
    }

    fun buildIpv6UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
        payloadOffset: Int = 0,
        payloadLength: Int = payload.size
    ): ByteArray {
        val udpLen = 8 + payloadLength
        val totalLen = 40 + udpLen
        val out = ByteArray(totalLen)

        out[0] = 0x60.toByte()
        writeUInt16(out, 4, udpLen)
        out[6] = PROTO_UDP.toByte()
        out[7] = 64
        System.arraycopy(srcIp, 0, out, 8, 16)
        System.arraycopy(dstIp, 0, out, 24, 16)

        writeUInt16(out, 40, srcPort)
        writeUInt16(out, 42, dstPort)
        writeUInt16(out, 44, udpLen)
        System.arraycopy(payload, payloadOffset, out, 48, payloadLength)
        val udpCsum = computeTransportChecksumIpv6(srcIp, dstIp, PROTO_UDP, out, 40, udpLen)
        writeUInt16(out, 46, if (udpCsum == 0) 0xFFFF else udpCsum)

        return out
    }

    fun buildIpv4TcpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        seqNum: Long,
        ackNum: Long,
        flags: Int,
        window: Int = 65535,
        payload: ByteArray? = null,
        payloadOffset: Int = 0,
        payloadLength: Int = payload?.size ?: 0
    ): ByteArray {
        val tcpLen = 20 + payloadLength
        val totalLen = 20 + tcpLen
        val out = ByteArray(totalLen)

        // IPv4 header
        out[0] = 0x45.toByte()
        writeUInt16(out, 2, totalLen)
        writeUInt16(out, 4, (System.nanoTime() and 0xFFFF).toInt())
        writeUInt16(out, 6, 0x4000)
        out[8] = 64
        out[9] = PROTO_TCP.toByte()
        System.arraycopy(srcIp, 0, out, 12, 4)
        System.arraycopy(dstIp, 0, out, 16, 4)
        writeUInt16(out, 10, computeIpChecksum(out, 0, 20))

        // TCP header (20 bytes)
        writeUInt16(out, 20, srcPort)
        writeUInt16(out, 22, dstPort)
        writeUInt32(out, 24, seqNum)
        writeUInt32(out, 28, ackNum)
        out[32] = 0x50.toByte() // data offset = 5 (20 bytes)
        out[33] = (flags and 0xFF).toByte()
        writeUInt16(out, 34, window)
        if (payload != null && payloadLength > 0) {
            System.arraycopy(payload, payloadOffset, out, 40, payloadLength)
        }
        val tcpCsum = computeTransportChecksumIpv4(srcIp, dstIp, PROTO_TCP, out, 20, tcpLen)
        writeUInt16(out, 36, tcpCsum)
        return out
    }

    fun buildIpv6TcpRstPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        seqNum: Long,
        ackNum: Long
    ): ByteArray {
        val tcpLen = 20
        val out = ByteArray(40 + tcpLen)
        out[0] = 0x60.toByte()
        writeUInt16(out, 4, tcpLen)
        out[6] = PROTO_TCP.toByte()
        out[7] = 64
        System.arraycopy(srcIp, 0, out, 8, 16)
        System.arraycopy(dstIp, 0, out, 24, 16)

        writeUInt16(out, 40, srcPort)
        writeUInt16(out, 42, dstPort)
        writeUInt32(out, 44, seqNum)
        writeUInt32(out, 48, ackNum)
        out[52] = 0x50.toByte()
        out[53] = (TCP_RST or TCP_ACK).toByte()
        writeUInt16(out, 54, 0)
        val csum = computeTransportChecksumIpv6(srcIp, dstIp, PROTO_TCP, out, 40, tcpLen)
        writeUInt16(out, 56, csum)
        return out
    }

    fun computeIpChecksum(buf: ByteArray, offset: Int, len: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + len
        while (i + 1 < end) {
            sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (buf[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun computeTransportChecksumIpv4(
        srcIp: ByteArray,
        dstIp: ByteArray,
        protocol: Int,
        segment: ByteArray,
        offset: Int,
        length: Int
    ): Int {
        var sum = 0L
        for (i in 0 until 4 step 2) {
            sum += ((srcIp[i].toInt() and 0xFF) shl 8) or (srcIp[i + 1].toInt() and 0xFF)
            sum += ((dstIp[i].toInt() and 0xFF) shl 8) or (dstIp[i + 1].toInt() and 0xFF)
        }
        sum += protocol.toLong()
        sum += length.toLong()
        return finalizeChecksum(sum, segment, offset, length)
    }

    fun computeTransportChecksumIpv6(
        srcIp: ByteArray,
        dstIp: ByteArray,
        protocol: Int,
        segment: ByteArray,
        offset: Int,
        length: Int
    ): Int {
        var sum = 0L
        for (i in 0 until 16 step 2) {
            sum += ((srcIp[i].toInt() and 0xFF) shl 8) or (srcIp[i + 1].toInt() and 0xFF)
            sum += ((dstIp[i].toInt() and 0xFF) shl 8) or (dstIp[i + 1].toInt() and 0xFF)
        }
        sum += (length ushr 16).toLong()
        sum += (length and 0xFFFF).toLong()
        sum += protocol.toLong()
        return finalizeChecksum(sum, segment, offset, length)
    }

    private fun finalizeChecksum(initialSum: Long, buf: ByteArray, offset: Int, len: Int): Int {
        var sum = initialSum
        var i = offset
        val end = offset + len
        while (i + 1 < end) {
            sum += ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) {
            sum += (buf[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    fun readUInt16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    fun readUInt32(buf: ByteArray, offset: Int): Long {
        return ((buf[offset].toLong() and 0xFF) shl 24) or
            ((buf[offset + 1].toLong() and 0xFF) shl 16) or
            ((buf[offset + 2].toLong() and 0xFF) shl 8) or
            (buf[offset + 3].toLong() and 0xFF)
    }

    fun writeUInt16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    fun writeUInt32(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = ((value ushr 24) and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 3] = (value and 0xFF).toByte()
    }

    fun formatIp(bytes: ByteArray): String {
        return try {
            val addr = InetAddress.getByAddress(bytes)
            when (addr) {
                is Inet4Address -> addr.hostAddress ?: ""
                is Inet6Address -> addr.hostAddress?.substringBefore('%') ?: ""
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }
}
