package com.example.vpn

import com.example.apps.AppAttributionResolver
import com.example.blocklist.FilterEngine
import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import com.example.data.prefs.SettingsSnapshot
import com.example.dns.DnsFilterEngine
import com.example.dns.DynamicIpBlockCache
import com.example.stats.ProtectionEventRecorder
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Selector-based user-space TCP proxy for TUN forwarding.
 * Features:
 * - Local DNS-over-TCP interception on port 53 (including hardcoded DNS like 8.8.8.8:53).
 * - Dynamic IP blocking & DoH/DoT port 443/853 bypass blocking with TCP RST.
 * - Zero-decryption TLS ClientHello SNI inspection with TCP RST + dynamic IP cache recording.
 * - Non-blocking SocketChannel forwarding with protect() so browsing, streaming, and downloads work smoothly.
 */
class TcpForwarder(
    private val protectSocket: (Socket) -> Boolean,
    private val filterEngine: FilterEngine,
    private val dnsFilterEngine: DnsFilterEngine,
    private val dynamicIpBlockCache: DynamicIpBlockCache,
    private val attributionResolver: AppAttributionResolver,
    private val eventRecorder: ProtectionEventRecorder,
    private val dnsExecutor: ExecutorService,
    private val writeToTun: (ByteArray) -> Unit,
    private val settingsProvider: () -> SettingsSnapshot,
    private val upstreamDnsProvider: () -> List<String>
) {

    private data class TcpKey(
        val srcIp: String,
        val srcPort: Int,
        val dstIp: String,
        val dstPort: Int
    )

    private enum class State {
        CONNECTING,
        ESTABLISHED,
        LOCAL_DNS,
        CLOSING
    }

    private class TcpSession(
        val key: TcpKey,
        val srcIpBytes: ByteArray,
        val dstIpBytes: ByteArray,
        val srcInet: java.net.InetAddress,
        val dstInet: java.net.InetAddress,
        @Volatile var state: State,
        var channel: SocketChannel? = null,
        @Volatile var clientSeq: Long,
        @Volatile var serverSeq: Long,
        @Volatile var sniChecked: Boolean = false,
        @Volatile var lastActiveMs: Long = System.currentTimeMillis()
    ) {
        val pendingOutToUpstream = ConcurrentLinkedQueue<ByteBuffer>()
        val dnsTcpBuffer = ByteArrayOutputStream()
    }

    private val running = AtomicBoolean(false)
    private var selector: Selector? = null
    private var selectorThread: Thread? = null
    private val sessions = ConcurrentHashMap<TcpKey, TcpSession>()
    private val pendingRegistrations = ConcurrentLinkedQueue<TcpSession>()
    private val pendingWriteOps = ConcurrentLinkedQueue<TcpSession>()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        selector = Selector.open()
        selectorThread = Thread({ runSelectorLoop() }, "AdShield-TcpFwd").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        selector?.wakeup()
        sessions.values.forEach { runCatching { it.channel?.close() } }
        sessions.clear()
        pendingRegistrations.clear()
        pendingWriteOps.clear()
        runCatching { selector?.close() }
        selector = null
        selectorThread = null
    }

    fun handleTcpPacket(buffer: ByteArray, ip: PacketParsers.IpPacketInfo, tcp: PacketParsers.TcpPacketInfo) {
        if (!running.get() || ip.version != 4) return
        val key = TcpKey(ip.srcIpString(), tcp.srcPort, ip.dstIpString(), tcp.dstPort)
        val settings = settingsProvider()

        if (tcp.isRst) {
            closeSession(key, sendRst = false)
            return
        }

        if (tcp.isSyn && !tcp.isAck) {
            handleSyn(key, ip, tcp, settings)
            return
        }

        val session = sessions[key] ?: run {
            // Unknown flow with data/ACK -> politely reset so app recovers immediately
            if (!tcp.isRst) {
                sendTcpControl(
                    srcIp = ip.dstAddress,
                    dstIp = ip.srcAddress,
                    srcPort = tcp.dstPort,
                    dstPort = tcp.srcPort,
                    seq = tcp.ackNum,
                    ack = tcp.seqNum + maxOf(1, tcp.payloadLength),
                    flags = PacketParsers.TCP_RST or PacketParsers.TCP_ACK
                )
            }
            return
        }
        session.lastActiveMs = System.currentTimeMillis()

        // Local DNS over TCP port 53
        if (session.state == State.LOCAL_DNS) {
            if (tcp.payloadLength > 0) {
                session.clientSeq = tcp.seqNum + tcp.payloadLength
                sendTcpControl(
                    session.dstIpBytes, session.srcIpBytes,
                    key.dstPort, key.srcPort,
                    session.serverSeq, session.clientSeq,
                    PacketParsers.TCP_ACK
                )
                session.dnsTcpBuffer.write(buffer, tcp.payloadOffset, tcp.payloadLength)
                processLocalDnsTcpBuffer(session, settings)
            }
            if (tcp.isFin) {
                session.clientSeq = tcp.seqNum + tcp.payloadLength + 1
                sendTcpControl(
                    session.dstIpBytes, session.srcIpBytes,
                    key.dstPort, key.srcPort,
                    session.serverSeq, session.clientSeq,
                    PacketParsers.TCP_FIN or PacketParsers.TCP_ACK
                )
                closeSession(key, sendRst = false)
            }
            return
        }

        // Standard forwarded TCP payload
        if (tcp.payloadLength > 0 && session.state == State.ESTABLISHED) {
            // SNI check on first TLS ClientHello packet (port 443) without decryption
            if (!session.sniChecked && key.dstPort == 443 && settings.enableSniInspection) {
                val sni = PacketParsers.extractTlsSni(buffer, tcp.payloadOffset, tcp.payloadLength)
                if (sni != null) {
                    session.sniChecked = true
                    val decision = filterEngine.evaluateSni(sni)
                    if (decision.action == FilterAction.BLOCKED) {
                        if (settings.enableDynamicIpBlocking) {
                            dynamicIpBlockCache.recordBlockedIp(ip.dstAddress, sni, decision.category, 300L)
                        }
                        recordBlockedFlow(session, sni, FilterLayer.SNI, decision.category, "TLS SNI RST")
                        session.clientSeq = tcp.seqNum + tcp.payloadLength
                        sendTcpControl(
                            session.dstIpBytes, session.srcIpBytes,
                            key.dstPort, key.srcPort,
                            session.serverSeq, session.clientSeq,
                            PacketParsers.TCP_RST or PacketParsers.TCP_ACK
                        )
                        closeSession(key, sendRst = false)
                        return
                    }
                }
            }

            session.clientSeq = tcp.seqNum + tcp.payloadLength
            val payloadCopy = buffer.copyOfRange(tcp.payloadOffset, tcp.payloadOffset + tcp.payloadLength)
            session.pendingOutToUpstream.add(ByteBuffer.wrap(payloadCopy))
            pendingWriteOps.add(session)
            selector?.wakeup()

            sendTcpControl(
                session.dstIpBytes, session.srcIpBytes,
                key.dstPort, key.srcPort,
                session.serverSeq, session.clientSeq,
                PacketParsers.TCP_ACK
            )
        }

        if (tcp.isFin) {
            session.clientSeq = tcp.seqNum + tcp.payloadLength + 1
            sendTcpControl(
                session.dstIpBytes, session.srcIpBytes,
                key.dstPort, key.srcPort,
                session.serverSeq, session.clientSeq,
                PacketParsers.TCP_FIN or PacketParsers.TCP_ACK
            )
            session.serverSeq++
            closeSession(key, sendRst = false)
        }
    }

    private fun handleSyn(
        key: TcpKey,
        ip: PacketParsers.IpPacketInfo,
        tcp: PacketParsers.TcpPacketInfo,
        settings: SettingsSnapshot
    ) {
        // Clean any stale session on same tuple
        closeSession(key, sendRst = false)

        val initialServerSeq = (System.nanoTime() and 0x7FFFFFFFL)

        // 1. Intercept DNS-over-TCP port 53 locally (including hardcoded DNS like 8.8.8.8:53)
        if (key.dstPort == 53) {
            val session = TcpSession(
                key = key,
                srcIpBytes = ip.srcAddress,
                dstIpBytes = ip.dstAddress,
                srcInet = ip.srcInetAddress(),
                dstInet = ip.dstInetAddress(),
                state = State.LOCAL_DNS,
                clientSeq = tcp.seqNum + 1,
                serverSeq = initialServerSeq
            )
            sessions[key] = session
            sendTcpControl(
                ip.dstAddress, ip.srcAddress,
                key.dstPort, key.srcPort,
                session.serverSeq, session.clientSeq,
                PacketParsers.TCP_SYN or PacketParsers.TCP_ACK
            )
            session.serverSeq++
            return
        }

        // 2. Anti-bypass DoH/DoT TCP 443/853 check
        if (settings.blockDoHBypass && (key.dstPort == 443 || key.dstPort == 853)) {
            val dohDomain = DynamicIpBlockCache.KNOWN_DOH_DOT_IPS[key.dstIp]
            if (dohDomain != null) {
                val attr = attributionResolver.resolveOwner(
                    PacketParsers.PROTO_TCP,
                    InetSocketAddress(ip.srcInetAddress(), key.srcPort),
                    InetSocketAddress(ip.dstInetAddress(), key.dstPort)
                )
                eventRecorder.record(
                    ProtectionEventRecorder.FilterEvent(
                        timestampMs = System.currentTimeMillis(),
                        domain = dohDomain,
                        packageName = attr.packageName,
                        appName = attr.appName,
                        action = FilterAction.BLOCKED,
                        layer = FilterLayer.IP,
                        category = DomainCategory.DOH_BYPASS,
                        responseDetail = "DoH/DoT TCP ${key.dstPort} Blocked",
                        latencyMs = 0L
                    )
                )
                sendTcpControl(
                    ip.dstAddress, ip.srcAddress,
                    key.dstPort, key.srcPort,
                    0L, tcp.seqNum + 1,
                    PacketParsers.TCP_RST or PacketParsers.TCP_ACK
                )
                return
            }
        }

        // 3. Dynamic IP blocking
        if (settings.enableDynamicIpBlocking) {
            val blockedIp = dynamicIpBlockCache.isIpBlocked(ip.dstAddress)
            if (blockedIp != null) {
                val attr = attributionResolver.resolveOwner(
                    PacketParsers.PROTO_TCP,
                    InetSocketAddress(ip.srcInetAddress(), key.srcPort),
                    InetSocketAddress(ip.dstInetAddress(), key.dstPort)
                )
                eventRecorder.record(
                    ProtectionEventRecorder.FilterEvent(
                        timestampMs = System.currentTimeMillis(),
                        domain = blockedIp.domain,
                        packageName = attr.packageName,
                        appName = attr.appName,
                        action = FilterAction.BLOCKED,
                        layer = FilterLayer.IP,
                        category = blockedIp.category,
                        responseDetail = "Dynamic IP TCP ${key.dstPort} Blocked",
                        latencyMs = 0L
                    )
                )
                sendTcpControl(
                    ip.dstAddress, ip.srcAddress,
                    key.dstPort, key.srcPort,
                    0L, tcp.seqNum + 1,
                    PacketParsers.TCP_RST or PacketParsers.TCP_ACK
                )
                return
            }
        }

        // 4. Open non-blocking protected SocketChannel
        try {
            val ch = SocketChannel.open()
            ch.configureBlocking(false)
            ch.socket().tcpNoDelay = true
            if (!protectSocket(ch.socket())) {
                ch.close()
                sendTcpControl(
                    ip.dstAddress, ip.srcAddress,
                    key.dstPort, key.srcPort,
                    0L, tcp.seqNum + 1,
                    PacketParsers.TCP_RST or PacketParsers.TCP_ACK
                )
                return
            }
            val connectedImmediately = ch.connect(InetSocketAddress(ip.dstInetAddress(), key.dstPort))
            val session = TcpSession(
                key = key,
                srcIpBytes = ip.srcAddress,
                dstIpBytes = ip.dstAddress,
                srcInet = ip.srcInetAddress(),
                dstInet = ip.dstInetAddress(),
                state = if (connectedImmediately) State.ESTABLISHED else State.CONNECTING,
                channel = ch,
                clientSeq = tcp.seqNum + 1,
                serverSeq = initialServerSeq
            )
            sessions[key] = session
            if (connectedImmediately) {
                sendTcpControl(
                    ip.dstAddress, ip.srcAddress,
                    key.dstPort, key.srcPort,
                    session.serverSeq, session.clientSeq,
                    PacketParsers.TCP_SYN or PacketParsers.TCP_ACK
                )
                session.serverSeq++
            }
            pendingRegistrations.add(session)
            selector?.wakeup()
        } catch (_: Exception) {
            sendTcpControl(
                ip.dstAddress, ip.srcAddress,
                key.dstPort, key.srcPort,
                0L, tcp.seqNum + 1,
                PacketParsers.TCP_RST or PacketParsers.TCP_ACK
            )
        }
    }

    private fun processLocalDnsTcpBuffer(session: TcpSession, settings: SettingsSnapshot) {
        val bytes = session.dnsTcpBuffer.toByteArray()
        if (bytes.size < 2) return
        val msgLen = PacketParsers.readUInt16(bytes, 0)
        if (msgLen <= 0 || bytes.size < 2 + msgLen) return
        val dnsPayload = bytes.copyOfRange(2, 2 + msgLen)
        session.dnsTcpBuffer.reset()
        if (bytes.size > 2 + msgLen) {
            session.dnsTcpBuffer.write(bytes, 2 + msgLen, bytes.size - (2 + msgLen))
        }

        val upstream = upstreamDnsProvider()
        dnsExecutor.execute {
            val attr = attributionResolver.resolveOwner(
                PacketParsers.PROTO_TCP,
                InetSocketAddress(session.srcInet, session.key.srcPort),
                InetSocketAddress(session.dstInet, session.key.dstPort)
            )
            val outcome = dnsFilterEngine.processQuery(
                queryBytes = dnsPayload,
                offset = 0,
                length = dnsPayload.size,
                attribution = attr,
                settings = settings,
                upstreamServers = upstream
            )
            val resp = outcome?.responseBytes ?: return@execute
            val framed = ByteArray(2 + resp.size)
            PacketParsers.writeUInt16(framed, 0, resp.size)
            System.arraycopy(resp, 0, framed, 2, resp.size)

            val pkt = PacketParsers.buildIpv4TcpPacket(
                srcIp = session.dstIpBytes,
                dstIp = session.srcIpBytes,
                srcPort = session.key.dstPort,
                dstPort = session.key.srcPort,
                seqNum = session.serverSeq,
                ackNum = session.clientSeq,
                flags = PacketParsers.TCP_PSH or PacketParsers.TCP_ACK,
                payload = framed
            )
            session.serverSeq += framed.size
            writeToTun(pkt)
        }
    }

    private fun runSelectorLoop() {
        val readBuf = ByteBuffer.allocate(1360) // Safe MSS payload under 1500 MTU
        var lastCleanup = System.currentTimeMillis()

        while (running.get()) {
            val sel = selector ?: break
            try {
                // Register newly created sessions
                while (true) {
                    val s = pendingRegistrations.poll() ?: break
                    val ch = s.channel ?: continue
                    if (!ch.isOpen) continue
                    val ops = if (s.state == State.CONNECTING) SelectionKey.OP_CONNECT else SelectionKey.OP_READ
                    runCatching { ch.register(sel, ops, s) }
                }

                // Enable OP_WRITE for sessions with queued data
                while (true) {
                    val s = pendingWriteOps.poll() ?: break
                    val ch = s.channel ?: continue
                    val key = ch.keyFor(sel)
                    if (key != null && key.isValid && s.state == State.ESTABLISHED) {
                        key.interestOps(key.interestOps() or SelectionKey.OP_WRITE)
                    }
                }

                sel.select(500L)
                val iter = sel.selectedKeys().iterator()
                while (iter.hasNext()) {
                    val key = iter.next()
                    iter.remove()
                    if (!key.isValid) continue
                    val session = key.attachment() as? TcpSession ?: continue

                    if (key.isConnectable) {
                        val ch = session.channel ?: continue
                        val finished = try {
                            ch.finishConnect()
                        } catch (_: Exception) {
                            closeSession(session.key, sendRst = true)
                            continue
                        }
                        if (finished) {
                            session.state = State.ESTABLISHED
                            session.lastActiveMs = System.currentTimeMillis()
                            sendTcpControl(
                                session.dstIpBytes, session.srcIpBytes,
                                session.key.dstPort, session.key.srcPort,
                                session.serverSeq, session.clientSeq,
                                PacketParsers.TCP_SYN or PacketParsers.TCP_ACK
                            )
                            session.serverSeq++
                            val newOps = if (session.pendingOutToUpstream.isNotEmpty()) {
                                SelectionKey.OP_READ or SelectionKey.OP_WRITE
                            } else {
                                SelectionKey.OP_READ
                            }
                            key.interestOps(newOps)
                        }
                    }

                    if (key.isValid && key.isWritable) {
                        val ch = session.channel ?: continue
                        var writeFailed = false
                        while (true) {
                            val buf = session.pendingOutToUpstream.peek() ?: break
                            try {
                                ch.write(buf)
                                if (buf.hasRemaining()) {
                                    break
                                } else {
                                    session.pendingOutToUpstream.poll()
                                }
                            } catch (_: Exception) {
                                writeFailed = true
                                break
                            }
                        }
                        if (writeFailed) {
                            closeSession(session.key, sendRst = true)
                            continue
                        }
                        if (session.pendingOutToUpstream.isEmpty() && key.isValid) {
                            key.interestOps(key.interestOps() and SelectionKey.OP_WRITE.inv())
                        }
                    }

                    if (key.isValid && key.isReadable) {
                        val ch = session.channel ?: continue
                        readBuf.clear()
                        val n = try {
                            ch.read(readBuf)
                        } catch (_: Exception) {
                            closeSession(session.key, sendRst = true)
                            continue
                        }
                        if (n == -1) {
                            // Upstream closed cleanly
                            sendTcpControl(
                                session.dstIpBytes, session.srcIpBytes,
                                session.key.dstPort, session.key.srcPort,
                                session.serverSeq, session.clientSeq,
                                PacketParsers.TCP_FIN or PacketParsers.TCP_ACK
                            )
                            session.serverSeq++
                            closeSession(session.key, sendRst = false)
                        } else if (n > 0) {
                            session.lastActiveMs = System.currentTimeMillis()
                            readBuf.flip()
                            val payload = ByteArray(n)
                            readBuf.get(payload)
                            val pkt = PacketParsers.buildIpv4TcpPacket(
                                srcIp = session.dstIpBytes,
                                dstIp = session.srcIpBytes,
                                srcPort = session.key.dstPort,
                                dstPort = session.key.srcPort,
                                seqNum = session.serverSeq,
                                ackNum = session.clientSeq,
                                flags = PacketParsers.TCP_PSH or PacketParsers.TCP_ACK,
                                payload = payload
                            )
                            session.serverSeq += n
                            writeToTun(pkt)
                        }
                    }
                }

                val now = System.currentTimeMillis()
                if (now - lastCleanup > 20_000L) {
                    val cutoff = now - 120_000L
                    val it = sessions.entries.iterator()
                    while (it.hasNext()) {
                        val entry = it.next()
                        if (entry.value.lastActiveMs < cutoff) {
                            runCatching { entry.value.channel?.close() }
                            it.remove()
                        }
                    }
                    lastCleanup = now
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun closeSession(key: TcpKey, sendRst: Boolean) {
        val removed = sessions.remove(key) ?: return
        removed.state = State.CLOSING
        runCatching { removed.channel?.close() }
        if (sendRst) {
            sendTcpControl(
                removed.dstIpBytes, removed.srcIpBytes,
                key.dstPort, key.srcPort,
                removed.serverSeq, removed.clientSeq,
                PacketParsers.TCP_RST or PacketParsers.TCP_ACK
            )
        }
    }

    private fun sendTcpControl(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        seq: Long,
        ack: Long,
        flags: Int
    ) {
        val pkt = PacketParsers.buildIpv4TcpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = srcPort,
            dstPort = dstPort,
            seqNum = seq,
            ackNum = ack,
            flags = flags
        )
        writeToTun(pkt)
    }

    private fun recordBlockedFlow(
        session: TcpSession,
        domain: String,
        layer: FilterLayer,
        category: DomainCategory,
        detail: String
    ) {
        val attr = attributionResolver.resolveOwner(
            PacketParsers.PROTO_TCP,
            InetSocketAddress(session.srcInet, session.key.srcPort),
            InetSocketAddress(session.dstInet, session.key.dstPort)
        )
        eventRecorder.record(
            ProtectionEventRecorder.FilterEvent(
                timestampMs = System.currentTimeMillis(),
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
