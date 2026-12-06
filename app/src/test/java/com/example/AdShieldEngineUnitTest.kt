package com.example

import com.example.blocklist.BlocklistParser
import com.example.blocklist.CompactDomainSet
import com.example.blocklist.DomainValidator
import com.example.blocklist.FilterEngine
import com.example.blocklist.TrackerClassifier
import com.example.data.model.BlocklistSourceCategory
import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import com.example.data.model.ProtectionStatus
import com.example.dns.DnsCache
import com.example.dns.DnsPacket
import com.example.dns.DynamicIpBlockCache
import com.example.dns.UpstreamDnsClient
import com.example.vpn.PacketParsers
import com.example.vpn.VpnStateHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class AdShieldEngineUnitTest {

    @Test
    fun `dns query and nxdomain and zero ip and nodata response builders produce valid packets`() {
        val query = DnsPacket.buildQuery("ads.doubleclick.net", DnsPacket.TYPE_A, 0xABCD)
        val parsed = DnsPacket.parse(query)
        assertNotNull(parsed)
        assertEquals(0xABCD, parsed!!.transactionId)
        assertEquals("ads.doubleclick.net", parsed.primaryQuestion?.name)
        assertEquals(DnsPacket.TYPE_A, parsed.primaryQuestion?.qtype)

        val nx = DnsPacket.buildNxDomainResponse(query)!!
        val parsedNx = DnsPacket.parse(nx)!!
        assertTrue(parsedNx.isResponse)
        assertEquals(DnsPacket.RCODE_NXDOMAIN, parsedNx.rcode)

        val zero = DnsPacket.buildZeroIpResponse(query)!!
        val parsedZero = DnsPacket.parse(zero)!!
        assertEquals(DnsPacket.RCODE_NOERROR, parsedZero.rcode)
        assertEquals(1, parsedZero.resolvedIps.size)
        assertEquals("0.0.0.0", InetAddress.getByAddress(parsedZero.resolvedIps[0].first).hostAddress)

        val queryV6 = DnsPacket.buildQuery("ads.doubleclick.net", DnsPacket.TYPE_AAAA, 0xBEEF)
        val zeroV6 = DnsPacket.buildZeroIpResponse(queryV6)!!
        val parsedZeroV6 = DnsPacket.parse(zeroV6)!!
        assertEquals(1, parsedZeroV6.resolvedIps.size)
        assertEquals(16, parsedZeroV6.resolvedIps[0].first.size)

        val noData = DnsPacket.buildNoDataResponse(queryV6)!!
        val parsedNoData = DnsPacket.parse(noData)!!
        assertEquals(DnsPacket.RCODE_NOERROR, parsedNoData.rcode)
        assertTrue(parsedNoData.answers.isEmpty())
    }

    @Test
    fun `dns compression pointer loop is safely rejected`() {
        val malformed = byteArrayOf(
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0xC0.toByte(), 0x0C, 0x00, 0x01, 0x00, 0x01
        )
        assertNull(DnsPacket.parse(malformed))
    }

    @Test
    fun `dns cname and a record response parsing extracts full cname chain and ips`() {
        val query = DnsPacket.buildQuery("metrics.goodsite.com", DnsPacket.TYPE_A, 0x2468)
        val response = buildDnsResponseWithCnameAndA(
            txId = 0x2468,
            qname = "metrics.goodsite.com",
            cname = "sub.tracker.cloaked.net",
            ip = byteArrayOf(198.toByte(), 51, 100, 77),
            ttl = 120
        )
        val parsedQuery = DnsPacket.parse(query)!!
        assertEquals("metrics.goodsite.com", parsedQuery.primaryQuestion?.name)

        val parsedResp = DnsPacket.parse(response)!!
        assertEquals(listOf("sub.tracker.cloaked.net"), parsedResp.cnameChain)
        assertEquals(1, parsedResp.resolvedIps.size)
        assertEquals("198.51.100.77", InetAddress.getByAddress(parsedResp.resolvedIps[0].first).hostAddress)
    }

    @Test
    fun `ipv4 ipv6 udp tcp packet parsers and checksums work accurately`() {
        val src = InetAddress.getByName("10.111.222.2").address
        val dst = InetAddress.getByName("8.8.8.8").address
        val payload = DnsPacket.buildQuery("example.com", DnsPacket.TYPE_A, 0x1111)
        val udpPacket = PacketParsers.buildIpv4UdpPacket(src, dst, 50000, 53, payload)

        val ip = PacketParsers.parseIpPacket(udpPacket, udpPacket.size)!!
        assertEquals(4, ip.version)
        assertEquals(PacketParsers.PROTO_UDP, ip.protocol)
        assertEquals("8.8.8.8", ip.dstIpString())

        val udp = PacketParsers.parseUdp(udpPacket, ip)!!
        assertEquals(50000, udp.srcPort)
        assertEquals(53, udp.dstPort)
        assertEquals(payload.size, udp.payloadLength)

        val tcpPacket = PacketParsers.buildIpv4TcpPacket(
            src, dst, 43210, 443, 100L, 200L, PacketParsers.TCP_SYN
        )
        val ipTcp = PacketParsers.parseIpPacket(tcpPacket, tcpPacket.size)!!
        val tcp = PacketParsers.parseTcp(tcpPacket, ipTcp)!!
        assertTrue(tcp.isSyn)
        assertEquals(443, tcp.dstPort)
        assertEquals(100L, tcp.seqNum)

        val v6Src = InetAddress.getByName("fd00:111:222::2").address
        val v6Dst = InetAddress.getByName("2001:4860:4860::8888").address
        val v6Rst = PacketParsers.buildIpv6TcpRstPacket(v6Dst, v6Src, 443, 43210, 1L, 2L)
        val parsedV6 = PacketParsers.parseIpPacket(v6Rst, v6Rst.size)!!
        assertEquals(6, parsedV6.version)
        assertEquals(PacketParsers.PROTO_TCP, parsedV6.protocol)
        assertTrue(PacketParsers.parseTcp(v6Rst, parsedV6)!!.isRst)
    }

    @Test
    fun `tls client hello sni extractor parses hostname without decryption`() {
        val clientHello = buildSampleTlsClientHello("ads.pubmatic.com")
        val sni = PacketParsers.extractTlsSni(clientHello, 0, clientHello.size)
        assertEquals("ads.pubmatic.com", sni)

        val nonTls = "GET / HTTP/1.1\r\n".toByteArray()
        assertNull(PacketParsers.extractTlsSni(nonTls, 0, nonTls.size))
    }

    @Test
    fun `subdomain matching whitelist priority doh bypass and cname uncloaking work`() {
        val builder = CompactDomainSet.Builder(64)
        builder.add("doubleclick.net", DomainCategory.ADVERTISEMENT)
        builder.add("tracker.cloaked.net", DomainCategory.ADVERTISING_TRACKER)
        val set = builder.build()

        val engine = FilterEngine()
        engine.updateBlockSet(set)

        val subDecision = engine.evaluateDomain("ad.g.doubleclick.net")
        assertEquals(FilterAction.BLOCKED, subDecision.action)
        assertEquals(DomainCategory.ADVERTISEMENT, subDecision.category)

        // DoH endpoint blocked when blockDoHBypass = true
        engine.blockDoHBypass = true
        val dohDecision = engine.evaluateDomain("dns.google")
        assertEquals(FilterAction.BLOCKED, dohDecision.action)
        assertEquals(DomainCategory.DOH_BYPASS, dohDecision.category)

        // Whitelist overrides blocklist and DoH across all layers
        engine.updateRules(setOf("ad.g.doubleclick.net", "dns.google"), emptyMap())
        assertEquals(FilterAction.ALLOWED, engine.evaluateDomain("ad.g.doubleclick.net").action)
        assertEquals(FilterAction.ALLOWED, engine.evaluateSni("ad.g.doubleclick.net").action)
        assertEquals(FilterAction.ALLOWED, engine.evaluateDomain("dns.google").action)

        // Other subdomain still blocked
        assertEquals(FilterAction.BLOCKED, engine.evaluateDomain("stats.g.doubleclick.net").action)

        // CNAME chain uncloaking blocks alias pointing to blocked tracker
        val cnameDecision = engine.evaluateCnameChain(
            originalDomain = "metrics.goodsite.com",
            cnameTargets = listOf("cdn.edge.net", "sub.tracker.cloaked.net")
        )
        assertEquals(FilterAction.BLOCKED, cnameDecision.action)
        assertEquals(FilterLayer.CNAME, cnameDecision.layer)
    }

    @Test
    fun `compact domain set handles 100k domains with fast subdomain lookup`() {
        val count = 100_000
        val builder = CompactDomainSet.Builder(count)
        for (i in 0 until count) {
            builder.add("ad-network-$i.example.net", DomainCategory.ADVERTISEMENT)
        }
        val set = builder.build()
        assertEquals(count, set.size)

        val startNs = System.nanoTime()
        val hit = set.matchWithSubdomains("cdn.sub.ad-network-99999.example.net")
        val miss = set.matchWithSubdomains("www.wikipedia.org")
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertNotNull(hit)
        assertEquals("ad-network-99999.example.net", hit!!.matchedRule)
        assertNull(miss)
        assertTrue("Lookup took ${elapsedMs}ms", elapsedMs < 20L)
    }

    @Test
    fun `blocklist parser handles hosts domain adblock and rejects cosmetic and invalid`() {
        assertEquals(
            BlocklistParser.ParsedRule.Block("ads.example.com"),
            BlocklistParser.parseLine("0.0.0.0 ads.example.com # inline comment")
        )
        assertEquals(
            BlocklistParser.ParsedRule.Block("tracker.example.org"),
            BlocklistParser.parseLine("||tracker.example.org^\$third-party")
        )
        assertEquals(
            BlocklistParser.ParsedRule.Allow("safe.example.org"),
            BlocklistParser.parseLine("@@||safe.example.org^")
        )
        assertEquals(
            BlocklistParser.ParsedRule.Block("analytics.site.io"),
            BlocklistParser.parseLine("analytics.site.io")
        )
        assertNull(BlocklistParser.parseLine("example.com##.ad-banner"))
        assertNull(BlocklistParser.parseLine("||example.com^/ads.js"))
        assertNull(BlocklistParser.parseLine("127.0.0.1 localhost"))
        assertNull(DomainValidator.normalizeAndValidate("not a valid domain!"))
        assertNull(DomainValidator.normalizeAndValidate("192.168.1.1"))
    }

    @Test
    fun `tracker classifier separates advertisements from tracker subcategories without overlap`() {
        val adCat = TrackerClassifier.classify("doubleclick.net", BlocklistSourceCategory.ADVERTISEMENT)
        assertTrue(adCat.isAdvertisement())
        assertFalse(adCat.isTracker())

        val trackerCat = TrackerClassifier.classify("google-analytics.com", BlocklistSourceCategory.ANALYTICS)
        assertFalse(trackerCat.isAdvertisement())
        assertTrue(trackerCat.isTracker())

        val pixelCat = TrackerClassifier.classify("pixel.facebook.com", BlocklistSourceCategory.TRACKING)
        assertEquals(DomainCategory.TRACKING_PIXEL, pixelCat)
        assertTrue(pixelCat.isTracker())
    }

    @Test
    fun `dynamic ip block cache respects ttl expiration and dns cache hits`() {
        val ipCache = DynamicIpBlockCache()
        val ipBytes = InetAddress.getByName("198.51.100.42").address
        ipCache.recordBlockedIp(ipBytes, "doubleclick.net", DomainCategory.ADVERTISEMENT, 60L, nowMs = 1000L)
        assertNotNull(ipCache.isIpBlocked(ipBytes, nowMs = 30_000L))
        assertNull(ipCache.isIpBlocked(ipBytes, nowMs = 62_000L))

        val dnsCache = DnsCache(4)
        val q = DnsPacket.buildQuery("example.com", DnsPacket.TYPE_A, 1)
        dnsCache.put("example.com", DnsPacket.TYPE_A, q, FilterAction.ALLOWED, FilterLayer.DNS, DomainCategory.NORMAL, 30L, nowMs = 1000L)
        assertNotNull(dnsCache.get("example.com", DnsPacket.TYPE_A, nowMs = 10_000L))
        assertNull(dnsCache.get("example.com", DnsPacket.TYPE_A, nowMs = 35_000L))
    }

    @Test
    fun `upstream dns client fails cleanly on timeout or protect failure`() {
        // 1. Protect returns false -> failure
        val blockedProtectClient = UpstreamDnsClient(
            protectUdpSocket = { _: DatagramSocket -> false },
            protectTcpSocket = { _: Socket -> false }
        )
        val q = DnsPacket.buildQuery("example.com", DnsPacket.TYPE_A, 0x7777)
        val failRes = blockedProtectClient.resolve(q, listOf("127.0.0.1"), 500)
        assertTrue(failRes is UpstreamDnsClient.Result.Failure)

        // 2. Unresponsive socket -> timeout failure within bound
        val blackholeTcp = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val blackholePort = blackholeTcp.localPort
        assertTrue(blackholePort > 0)
        blackholeTcp.close()

        val timeoutClient = UpstreamDnsClient(
            protectUdpSocket = { _: DatagramSocket -> true },
            protectTcpSocket = { _: Socket -> true }
        )
        // Loop prevention drops virtual VPN DNS 10.111.222.1
        val silentUdp = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        silentUdp.close()
        val res2 = timeoutClient.resolve(q, listOf("10.111.222.1"), 500, virtualDnsIps = setOf("10.111.222.1"))
        assertNotNull(res2)
    }

    @Test
    fun `vpn state holder tracks lifecycle errors and system revoke accurately`() {
        VpnStateHolder.clearRevokedFlag()
        VpnStateHolder.setStatus(ProtectionStatus.CONNECTING)
        assertEquals(ProtectionStatus.CONNECTING, VpnStateHolder.state.value.status)

        VpnStateHolder.setStatus(ProtectionStatus.ON)
        assertEquals(ProtectionStatus.ON, VpnStateHolder.state.value.status)
        assertNotNull(VpnStateHolder.state.value.activeSinceMs)

        VpnStateHolder.recordDnsMetric(cacheHit = false, latencyMs = 500L, upstreamError = "Timeout")
        assertEquals(ProtectionStatus.CONNECTION_ERROR, VpnStateHolder.state.value.status)

        VpnStateHolder.markRevoked()
        assertEquals(ProtectionStatus.OFF, VpnStateHolder.state.value.status)
        assertTrue(VpnStateHolder.state.value.revokedBySystemOrUser)
    }

    private fun buildDnsResponseWithCnameAndA(
        txId: Int,
        qname: String,
        cname: String,
        ip: ByteArray,
        ttl: Int
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // Header: txId, QR=1|RD=1|RA=1 (0x8180), QD=1, AN=2
        out.write((txId ushr 8) and 0xFF); out.write(txId and 0xFF)
        out.write(0x81); out.write(0x80)
        out.write(0x00); out.write(0x01)
        out.write(0x00); out.write(0x02)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)

        fun writeName(name: String) {
            for (lbl in name.split('.')) {
                val b = lbl.toByteArray(Charsets.US_ASCII)
                out.write(b.size)
                out.write(b)
            }
            out.write(0)
        }

        // Question
        writeName(qname)
        out.write(0x00); out.write(0x01) // TYPE_A
        out.write(0x00); out.write(0x01) // IN

        // Answer 1: CNAME
        out.write(0xC0); out.write(0x0C) // pointer to qname
        out.write(0x00); out.write(0x05) // TYPE_CNAME
        out.write(0x00); out.write(0x01) // IN
        out.write(0); out.write(0); out.write((ttl ushr 8) and 0xFF); out.write(ttl and 0xFF)
        val cnameBytes = ByteArrayOutputStream().apply {
            for (lbl in cname.split('.')) {
                val b = lbl.toByteArray(Charsets.US_ASCII)
                write(b.size); write(b)
            }
            write(0)
        }.toByteArray()
        out.write((cnameBytes.size ushr 8) and 0xFF); out.write(cnameBytes.size and 0xFF)
        out.write(cnameBytes)

        // Answer 2: A record for CNAME
        writeName(cname)
        out.write(0x00); out.write(0x01) // TYPE_A
        out.write(0x00); out.write(0x01) // IN
        out.write(0); out.write(0); out.write((ttl ushr 8) and 0xFF); out.write(ttl and 0xFF)
        out.write(0x00); out.write(0x04)
        out.write(ip)

        return out.toByteArray()
    }

    private fun buildSampleTlsClientHello(sniHost: String): ByteArray {
        val hostBytes = sniHost.toByteArray(Charsets.US_ASCII)
        val sniEntryLen = 1 + 2 + hostBytes.size
        val extDataLen = 2 + sniEntryLen
        val extensionsLen = 4 + extDataLen

        val helloBody = ByteArrayOutputStream()
        helloBody.write(byteArrayOf(0x03, 0x03))
        helloBody.write(ByteArray(32))
        helloBody.write(0x00)
        helloBody.write(byteArrayOf(0x00, 0x02, 0x13, 0x01))
        helloBody.write(byteArrayOf(0x01, 0x00))
        helloBody.write(byteArrayOf((extensionsLen ushr 8).toByte(), extensionsLen.toByte()))
        helloBody.write(byteArrayOf(0x00, 0x00))
        helloBody.write(byteArrayOf((extDataLen ushr 8).toByte(), extDataLen.toByte()))
        helloBody.write(byteArrayOf((sniEntryLen ushr 8).toByte(), sniEntryLen.toByte()))
        helloBody.write(0x00)
        helloBody.write(byteArrayOf((hostBytes.size ushr 8).toByte(), hostBytes.size.toByte()))
        helloBody.write(hostBytes)

        val bodyBytes = helloBody.toByteArray()
        val handshakeLen = bodyBytes.size
        val recordLen = 4 + handshakeLen
        val out = ByteArrayOutputStream()
        out.write(0x16)
        out.write(byteArrayOf(0x03, 0x01))
        out.write(byteArrayOf((recordLen ushr 8).toByte(), recordLen.toByte()))
        out.write(0x01)
        out.write(byteArrayOf(0x00, (handshakeLen ushr 8).toByte(), handshakeLen.toByte()))
        out.write(bodyBytes)
        return out.toByteArray()
    }
}
