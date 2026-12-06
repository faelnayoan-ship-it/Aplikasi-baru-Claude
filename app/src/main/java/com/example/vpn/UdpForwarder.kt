package com.example.vpn

import com.example.apps.AppAttributionResolver
import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import com.example.data.prefs.SettingsSnapshot
import com.example.dns.DynamicIpBlockCache
import com.example.stats.ProtectionEventRecorder
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Selector-based UDP NAT forwarder for non-DNS traffic with QUIC/HTTP3 & dynamic IP blocking.
 */
class UdpForwarder(
    private val protectSocket: (java.net.DatagramSocket) -> Boolean,
    private val dynamicIpBlockCache: DynamicIpBlockCache,
    private val attributionResolver: AppAttributionResolver,
    private val eventRecorder: ProtectionEventRecorder,
    private val writeToTun: (ByteArray) -> Unit,
    private val settingsProvider: () -> SettingsSnapshot
) {

    private data class NatKey(
        val srcIp: String,
        val srcPort: Int,
        val dstIp: String,
        val dstPort: Int
    )

    private class UdpSession(
        val key: NatKey,
        val srcIpBytes: ByteArray,
        val dstIpBytes: ByteArray,
        val channel: DatagramChannel,
        @Volatile var lastActiveMs: Long = System.currentTimeMillis()
    )

    private val running = AtomicBoolean(false)
    private var selector: Selector? = null
    private var selectorThread: Thread? = null
    private val sessions = ConcurrentHashMap<NatKey, UdpSession>()
    private val logThrottle = ConcurrentHashMap<String, Long>()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        selector = Selector.open()
        selectorThread = Thread({ runSelectorLoop() }, "AdShield-UdpFwd").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        selector?.wakeup()
        sessions.values.forEach { runCatching { it.channel.close() } }
        sessions.clear()
        runCatching { selector?.close() }
        selector = null
        selectorThread = null
    }

    fun handleUdpPacket(buffer: ByteArray, ip: PacketParsers.IpPacketInfo, udp: PacketParsers.UdpPacketInfo) {
        if (!running.get() || ip.version != 4) return
        val settings = settingsProvider()
        val dstIpStr = ip.dstIpString()

        // Anti-bypass: DoH / QUIC blocking on UDP 443 to known DoH IPs
        if (udp.dstPort == 443 && settings.blockDoHBypass) {
            val dohDomain = DynamicIpBlockCache.KNOWN_DOH_DOT_IPS[dstIpStr]
            if (dohDomain != null) {
                logThrottled(ip, udp, dohDomain, FilterLayer.QUIC, DomainCategory.DOH_BYPASS, "QUIC DoH Bypass Blocked")
                return
            }
        }

        // Dynamic IP / QUIC blocking
        val blockedInfo = if (settings.enableDynamicIpBlocking) {
            dynamicIpBlockCache.isIpBlocked(ip.dstAddress)
        } else {
            null
        }
        if (blockedInfo != null) {
            val layer = if (udp.dstPort == 443 && settings.blockQuic) FilterLayer.QUIC else FilterLayer.IP
            if (udp.dstPort != 443 || settings.blockQuic) {
                logThrottled(ip, udp, blockedInfo.domain, layer, blockedInfo.category, "UDP ${udp.dstPort} Blocked")
                return
            }
        }

        val key = NatKey(ip.srcIpString(), udp.srcPort, dstIpStr, udp.dstPort)
        val session = sessions[key] ?: createSession(key, ip, udp) ?: return
        session.lastActiveMs = System.currentTimeMillis()

        val payloadBuf = ByteBuffer.wrap(buffer, udp.payloadOffset, udp.payloadLength)
        try {
            session.channel.write(payloadBuf)
        } catch (_: Exception) {
            closeSession(key)
        }
    }

    private fun createSession(
        key: NatKey,
        ip: PacketParsers.IpPacketInfo,
        udp: PacketParsers.UdpPacketInfo
    ): UdpSession? {
        val sel = selector ?: return null
        if (sessions.size >= 1024) {
            evictIdleSessions(System.currentTimeMillis() - 30_000L)
        }
        return try {
            val ch = DatagramChannel.open()
            ch.configureBlocking(false)
            if (!protectSocket(ch.socket())) {
                ch.close()
                return null
            }
            ch.connect(InetSocketAddress(ip.dstInetAddress(), udp.dstPort))
            val session = UdpSession(key, ip.srcAddress, ip.dstAddress, ch)
            sessions[key] = session
            ch.register(sel, SelectionKey.OP_READ, session)
            sel.wakeup()
            session
        } catch (_: Exception) {
            null
        }
    }

    private fun runSelectorLoop() {
        val readBuf = ByteBuffer.allocate(2048)
        var lastCleanup = System.currentTimeMillis()
        while (running.get()) {
            val sel = selector ?: break
            try {
                sel.select(1000L)
                val iter = sel.selectedKeys().iterator()
                while (iter.hasNext()) {
                    val key = iter.next()
                    iter.remove()
                    if (!key.isValid) continue
                    if (key.isReadable) {
                        val session = key.attachment() as? UdpSession ?: continue
                        readBuf.clear()
                        val bytesRead = try {
                            session.channel.read(readBuf)
                        } catch (_: Exception) {
                            closeSession(session.key)
                            continue
                        }
                        if (bytesRead > 0) {
                            session.lastActiveMs = System.currentTimeMillis()
                            readBuf.flip()
                            val payload = ByteArray(bytesRead)
                            readBuf.get(payload)
                            val packet = PacketParsers.buildIpv4UdpPacket(
                                srcIp = session.dstIpBytes,
                                dstIp = session.srcIpBytes,
                                srcPort = session.key.dstPort,
                                dstPort = session.key.srcPort,
                                payload = payload
                            )
                            writeToTun(packet)
                        }
                    }
                }
                val now = System.currentTimeMillis()
                if (now - lastCleanup > 15_000L) {
                    evictIdleSessions(now - 60_000L)
                    lastCleanup = now
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun evictIdleSessions(cutoffMs: Long) {
        val it = sessions.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.value.lastActiveMs < cutoffMs) {
                runCatching { entry.value.channel.close() }
                it.remove()
            }
        }
        val logCutoff = System.currentTimeMillis() - 10_000L
        logThrottle.entries.removeIf { it.value < logCutoff }
    }

    private fun closeSession(key: NatKey) {
        sessions.remove(key)?.let { runCatching { it.channel.close() } }
    }

    private fun logThrottled(
        ip: PacketParsers.IpPacketInfo,
        udp: PacketParsers.UdpPacketInfo,
        domain: String,
        layer: FilterLayer,
        category: DomainCategory,
        detail: String
    ) {
        val now = System.currentTimeMillis()
        val k = "${ip.dstIpString()}:${udp.dstPort}:$layer"
        val prev = logThrottle[k]
        if (prev != null && now - prev < 3000L) return
        logThrottle[k] = now

        val attr = attributionResolver.resolveOwner(
            PacketParsers.PROTO_UDP,
            InetSocketAddress(ip.srcInetAddress(), udp.srcPort),
            InetSocketAddress(ip.dstInetAddress(), udp.dstPort)
        )
        eventRecorder.record(
            ProtectionEventRecorder.FilterEvent(
                timestampMs = now,
                domain = domain,
                packageName = attr.packageName,
                appName = attr.appName,
                action = FilterAction.BLOCKED,
                layer = layer,
                category = category,
                responseDetail = detail,
                latencyMs = 0L
            )
        )
    }
}
