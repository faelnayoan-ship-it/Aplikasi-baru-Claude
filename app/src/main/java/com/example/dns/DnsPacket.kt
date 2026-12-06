package com.example.dns

import com.example.vpn.PacketParsers
import java.io.ByteArrayOutputStream

object DnsPacket {

    const val TYPE_A = 1
    const val TYPE_CNAME = 5
    const val TYPE_AAAA = 28
    const val TYPE_SVCB = 64
    const val TYPE_HTTPS = 65

    const val RCODE_NOERROR = 0
    const val RCODE_NXDOMAIN = 3
    const val RCODE_SERVFAIL = 2

    data class DnsQuestion(
        val name: String,
        val qtype: Int,
        val qclass: Int
    )

    data class DnsResourceRecord(
        val name: String,
        val type: Int,
        val ttlSeconds: Long,
        val cnameTarget: String? = null,
        val addressBytes: ByteArray? = null
    )

    data class ParsedDnsMessage(
        val transactionId: Int,
        val isResponse: Boolean,
        val flags: Int,
        val rcode: Int,
        val isTruncated: Boolean,
        val questions: List<DnsQuestion>,
        val answers: List<DnsResourceRecord>,
        val questionEndOffset: Int
    ) {
        val primaryQuestion: DnsQuestion? get() = questions.firstOrNull()
        val cnameChain: List<String> get() = answers.mapNotNull { it.cnameTarget }
        val resolvedIps: List<Pair<ByteArray, Long>>
            get() = answers.mapNotNull { rr ->
                rr.addressBytes?.let { it to rr.ttlSeconds }
            }
        val minTtlSeconds: Long
            get() = answers.minOfOrNull { it.ttlSeconds }?.coerceIn(30L, 3600L) ?: 60L
    }

    fun parse(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): ParsedDnsMessage? {
        if (length < 12 || offset + length > data.size) return null
        val end = offset + length
        val txId = PacketParsers.readUInt16(data, offset)
        val flags = PacketParsers.readUInt16(data, offset + 2)
        val isResponse = (flags and 0x8000) != 0
        val isTruncated = (flags and 0x0200) != 0
        val rcode = flags and 0x000F

        val qdCount = PacketParsers.readUInt16(data, offset + 4)
        val anCount = PacketParsers.readUInt16(data, offset + 6)

        if (qdCount > 16 || anCount > 128) return null

        var pos = offset + 12
        val questions = ArrayList<DnsQuestion>(qdCount)
        for (i in 0 until qdCount) {
            val (name, nextPos) = readDomainName(data, offset, end, pos) ?: return null
            pos = nextPos
            if (pos + 4 > end) return null
            val qtype = PacketParsers.readUInt16(data, pos)
            val qclass = PacketParsers.readUInt16(data, pos + 2)
            pos += 4
            questions.add(DnsQuestion(name = name, qtype = qtype, qclass = qclass))
        }
        val questionEndOffset = pos

        val answers = ArrayList<DnsResourceRecord>(anCount)
        if (isResponse) {
            for (i in 0 until anCount) {
                val (rrName, afterName) = readDomainName(data, offset, end, pos) ?: break
                pos = afterName
                if (pos + 10 > end) break
                val rtype = PacketParsers.readUInt16(data, pos)
                // rclass = pos + 2
                val ttl = PacketParsers.readUInt32(data, pos + 4).coerceAtLeast(1L)
                val rdLength = PacketParsers.readUInt16(data, pos + 8)
                pos += 10
                if (pos + rdLength > end) break

                when (rtype) {
                    TYPE_A -> {
                        if (rdLength == 4) {
                            answers.add(
                                DnsResourceRecord(
                                    name = rrName,
                                    type = rtype,
                                    ttlSeconds = ttl,
                                    addressBytes = data.copyOfRange(pos, pos + 4)
                                )
                            )
                        }
                    }
                    TYPE_AAAA -> {
                        if (rdLength == 16) {
                            answers.add(
                                DnsResourceRecord(
                                    name = rrName,
                                    type = rtype,
                                    ttlSeconds = ttl,
                                    addressBytes = data.copyOfRange(pos, pos + 16)
                                )
                            )
                        }
                    }
                    TYPE_CNAME -> {
                        val target = readDomainName(data, offset, end, pos)?.first
                        if (target != null) {
                            answers.add(
                                DnsResourceRecord(
                                    name = rrName,
                                    type = rtype,
                                    ttlSeconds = ttl,
                                    cnameTarget = target
                                )
                            )
                        }
                    }
                }
                pos += rdLength
            }
        }

        return ParsedDnsMessage(
            transactionId = txId,
            isResponse = isResponse,
            flags = flags,
            rcode = rcode,
            isTruncated = isTruncated,
            questions = questions,
            answers = answers,
            questionEndOffset = questionEndOffset
        )
    }

    /**
     * Reads a DNS wire-format domain name with compression pointer loop protection.
     * Note: [msgStart] is the beginning of the DNS message (where pointers are relative to).
     */
    fun readDomainName(
        data: ByteArray,
        msgStart: Int,
        msgEnd: Int,
        startPos: Int
    ): Pair<String, Int>? {
        val sb = StringBuilder(64)
        var pos = startPos
        var jumped = false
        var returnPos = -1
        var hops = 0
        val maxHops = 64

        while (pos < msgEnd && hops < maxHops) {
            val len = data[pos].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) returnPos = pos + 1
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (pos + 1 >= msgEnd) return null
                val ptrOffset = ((len and 0x3F) shl 8) or (data[pos + 1].toInt() and 0xFF)
                val target = msgStart + ptrOffset
                if (target < msgStart || target >= msgEnd) return null
                if (!jumped) {
                    returnPos = pos + 2
                    jumped = true
                }
                pos = target
                hops++
            } else if ((len and 0xC0) != 0) {
                // Reserved label type
                return null
            } else {
                pos++
                if (pos + len > msgEnd) return null
                if (sb.isNotEmpty()) sb.append('.')
                for (i in 0 until len) {
                    val ch = (data[pos + i].toInt() and 0xFF).toChar()
                    sb.append(ch.lowercaseChar())
                }
                pos += len
                hops++
            }
        }
        if (hops >= maxHops || returnPos < 0) return null
        return sb.toString() to returnPos
    }

    fun buildQuery(domain: String, qtype: Int = TYPE_A, transactionId: Int = 0x1234): ByteArray {
        val out = ByteArrayOutputStream(64)
        // Header: txId, RD=1 (0x0100), qdCount=1
        out.write((transactionId ushr 8) and 0xFF)
        out.write(transactionId and 0xFF)
        out.write(0x01)
        out.write(0x00)
        out.write(0x00)
        out.write(0x01)
        out.write(0); out.write(0)
        out.write(0); out.write(0)
        out.write(0); out.write(0)

        val labels = domain.trimEnd('.').split('.')
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) continue
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0)
        out.write((qtype ushr 8) and 0xFF)
        out.write(qtype and 0xFF)
        out.write(0x00)
        out.write(0x01) // IN
        return out.toByteArray()
    }

    fun buildNxDomainResponse(query: ByteArray, offset: Int = 0, length: Int = query.size - offset): ByteArray? {
        return buildHeaderOnlyResponse(query, offset, length, RCODE_NXDOMAIN)
    }

    fun buildNoDataResponse(query: ByteArray, offset: Int = 0, length: Int = query.size - offset): ByteArray? {
        return buildHeaderOnlyResponse(query, offset, length, RCODE_NOERROR)
    }

    fun buildServFailResponse(query: ByteArray, offset: Int = 0, length: Int = query.size - offset): ByteArray? {
        return buildHeaderOnlyResponse(query, offset, length, RCODE_SERVFAIL)
    }

    fun buildZeroIpResponse(
        query: ByteArray,
        offset: Int = 0,
        length: Int = query.size - offset,
        ttlSeconds: Int = 60
    ): ByteArray? {
        val parsed = parse(query, offset, length) ?: return null
        val q = parsed.primaryQuestion ?: return buildNoDataResponse(query, offset, length)
        if (q.qtype != TYPE_A && q.qtype != TYPE_AAAA) {
            return buildNoDataResponse(query, offset, length)
        }

        val questionSectionLen = parsed.questionEndOffset - offset
        val rdLength = if (q.qtype == TYPE_A) 4 else 16
        val answerLen = 2 + 2 + 2 + 4 + 2 + rdLength // ptr + type + class + ttl + rdlen + rdata
        val out = ByteArray(questionSectionLen + answerLen)

        System.arraycopy(query, offset, out, 0, questionSectionLen)
        val reqRd = PacketParsers.readUInt16(query, offset + 2) and 0x0100
        val respFlags = 0x8000 or reqRd or 0x0080 or RCODE_NOERROR // QR=1, RA=1, NOERROR
        PacketParsers.writeUInt16(out, 2, respFlags)
        PacketParsers.writeUInt16(out, 4, parsed.questions.size)
        PacketParsers.writeUInt16(out, 6, 1) // ANCOUNT = 1
        PacketParsers.writeUInt16(out, 8, 0)
        PacketParsers.writeUInt16(out, 10, 0)

        var pos = questionSectionLen
        PacketParsers.writeUInt16(out, pos, 0xC00C) // pointer to question name at offset 12
        pos += 2
        PacketParsers.writeUInt16(out, pos, q.qtype)
        pos += 2
        PacketParsers.writeUInt16(out, pos, q.qclass)
        pos += 2
        PacketParsers.writeUInt32(out, pos, ttlSeconds.toLong())
        pos += 4
        PacketParsers.writeUInt16(out, pos, rdLength)
        // remaining rdLength bytes are already 0 (0.0.0.0 or ::)
        return out
    }

    fun rewriteTransactionId(response: ByteArray, newTransactionId: Int): ByteArray {
        val copy = response.copyOf()
        if (copy.size >= 2) {
            PacketParsers.writeUInt16(copy, 0, newTransactionId)
        }
        return copy
    }

    private fun buildHeaderOnlyResponse(
        query: ByteArray,
        offset: Int,
        length: Int,
        rcode: Int
    ): ByteArray? {
        val parsed = parse(query, offset, length) ?: return null
        val questionSectionLen = parsed.questionEndOffset - offset
        if (questionSectionLen < 12) return null
        val out = ByteArray(questionSectionLen)
        System.arraycopy(query, offset, out, 0, questionSectionLen)
        val reqRd = PacketParsers.readUInt16(query, offset + 2) and 0x0100
        val respFlags = 0x8000 or reqRd or 0x0080 or (rcode and 0x0F)
        PacketParsers.writeUInt16(out, 2, respFlags)
        PacketParsers.writeUInt16(out, 4, parsed.questions.size)
        PacketParsers.writeUInt16(out, 6, 0)
        PacketParsers.writeUInt16(out, 8, 0)
        PacketParsers.writeUInt16(out, 10, 0)
        return out
    }
}
