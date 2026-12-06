package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.AdShieldApplication
import com.example.MainActivity
import com.example.R
import com.example.apps.AppAttributionResolver
import com.example.data.model.AppRoutingMode
import com.example.data.model.DnsMode
import com.example.data.model.PrivateDnsStatus
import com.example.data.model.ProtectionStatus
import com.example.data.prefs.SettingsSnapshot
import com.example.plan.GateResult
import com.example.dns.DnsFilterEngine
import com.example.dns.UpstreamDnsClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class AdShieldVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunInterface: ParcelFileDescriptor? = null
    private var tunOutputStream: FileOutputStream? = null
    private val tunWriteLock = Any()

    private val isLoopRunning = AtomicBoolean(false)
    private var tunReadThread: Thread? = null
    private val dnsExecutor: ExecutorService = Executors.newFixedThreadPool(4)

    private var tcpForwarder: TcpForwarder? = null
    private var udpForwarder: UdpForwarder? = null

    @Volatile
    private var currentSettings: SettingsSnapshot = SettingsSnapshot()

    @Volatile
    private var activeUpstreamDns: List<String> = listOf("1.1.1.1", "9.9.9.9")

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val app = application as AdShieldApplication
        serviceScope.launch {
            app.container.settingsRepository.settingsFlow.collectLatest { newSettings ->
                val routingChanged =
                    newSettings.appRoutingMode != currentSettings.appRoutingMode ||
                        newSettings.excludedPackages != currentSettings.excludedPackages ||
                        newSettings.includedPackages != currentSettings.includedPackages ||
                        newSettings.blockIpv6 != currentSettings.blockIpv6

                currentSettings = newSettings
                app.container.applySettingsToEngine(newSettings)
                refreshNetworkAndUpstreamInfo()

                if (isLoopRunning.get() && routingChanged) {
                    restartVpnInterfaceSafely()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpnCompletely()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                VpnStateHolder.clearRevokedFlag()
                startForeground(NOTIFICATION_ID, buildNotification())
                serviceScope.launch {
                    val app = application as AdShieldApplication
                    app.container.ensureInitialized()
                    restartVpnInterfaceSafely()
                }
                return START_STICKY
            }
            else -> {
                // Handles ACTION_START and Android Always-on VPN null intent
                VpnStateHolder.clearRevokedFlag()
                startForeground(NOTIFICATION_ID, buildNotification())
                serviceScope.launch {
                    val app = application as AdShieldApplication
                    app.container.ensureInitialized()
                    if (!isLoopRunning.get()) {
                        when (val gate = app.container.planRepository.authorize()) {
                            is GateResult.Allowed -> {
                                startVpnInternal()
                                startLimitWatcher(gate.limitElapsedMs)
                            }
                            else -> denyStart(app.container.planRepository.messageFor(gate))
                        }
                    }
                }
                return START_STICKY
            }
        }
    }

    private var limitJob: Job? = null

    /** Stops protection when the granted FREE window / PRO period is over (elapsedRealtime based). */
    private fun startLimitWatcher(limitElapsedMs: Long) {
        limitJob?.cancel()
        limitJob = serviceScope.launch {
            while (true) {
                val remaining = limitElapsedMs - SystemClock.elapsedRealtime()
                if (remaining <= 0L) break
                delay(minOf(remaining, 15_000L))
            }
            (application as AdShieldApplication).container.planRepository.onLimitReached()
            notifyLimitReached()
            stopVpnCompletely()
        }
    }

    private fun denyStart(message: String) {
        VpnStateHolder.setStatus(ProtectionStatus.OFF, message)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notifyLimitReached() {
        val openPending = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(getString(R.string.vpn_limit_title))
            .setContentText(getString(R.string.vpn_limit_text))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(1002, n) }
    }

    private fun startVpnInternal() {
        if (prepare(this) != null) {
            VpnStateHolder.setStatus(ProtectionStatus.PERMISSION_REQUIRED, "VPN permission not granted")
            stopSelf()
            return
        }
        VpnStateHolder.setStatus(ProtectionStatus.CONNECTING)
        registerNetworkMonitor()
        refreshNetworkAndUpstreamInfo()

        try {
            val pfd = establishTunInterface() ?: run {
                VpnStateHolder.setStatus(ProtectionStatus.CONNECTION_ERROR, "Failed to establish TUN interface")
                stopSelf()
                return
            }
            tunInterface = pfd
            tunOutputStream = FileOutputStream(pfd.fileDescriptor)

            val app = application as AdShieldApplication
            val container = app.container
            val upstreamClient = UpstreamDnsClient(
                protectUdpSocket = { protect(it) },
                protectTcpSocket = { protect(it) }
            )
            val dnsFilterEngine = DnsFilterEngine(
                filterEngine = container.filterEngine,
                dnsCache = container.dnsCache,
                dynamicIpBlockCache = container.dynamicIpBlockCache,
                upstreamClient = upstreamClient,
                eventRecorder = container.eventRecorder
            )
            val attributionResolver = AppAttributionResolver(this)

            udpForwarder = UdpForwarder(
                protectSocket = { protect(it) },
                dynamicIpBlockCache = container.dynamicIpBlockCache,
                attributionResolver = attributionResolver,
                eventRecorder = container.eventRecorder,
                writeToTun = { writePacketToTun(it) },
                settingsProvider = { currentSettings }
            ).apply { start() }

            tcpForwarder = TcpForwarder(
                protectSocket = { protect(it) },
                filterEngine = container.filterEngine,
                dnsFilterEngine = dnsFilterEngine,
                dynamicIpBlockCache = container.dynamicIpBlockCache,
                attributionResolver = attributionResolver,
                eventRecorder = container.eventRecorder,
                dnsExecutor = dnsExecutor,
                writeToTun = { writePacketToTun(it) },
                settingsProvider = { currentSettings },
                upstreamDnsProvider = { activeUpstreamDns }
            ).apply { start() }

            isLoopRunning.set(true)
            VpnStateHolder.setStatus(ProtectionStatus.ON)

            tunReadThread = Thread(
                { runPacketLoop(pfd, dnsFilterEngine, attributionResolver) },
                "AdShield-TunLoop"
            ).apply {
                priority = Thread.MAX_PRIORITY - 1
                start()
            }
        } catch (e: Exception) {
            VpnStateHolder.setStatus(ProtectionStatus.CONNECTION_ERROR, e.message ?: "VPN start error")
            stopVpnCompletely()
        }
    }

    private fun establishTunInterface(): ParcelFileDescriptor? {
        val settings = currentSettings
        val builder = Builder()
            .setSession("ADSHIELD")
            .setMtu(1500)
            .addAddress(VPN_IPV4_ADDRESS, 32)
            .addDnsServer(VPN_IPV4_DNS)
            .addRoute("0.0.0.0", 0)

        if (settings.blockIpv6) {
            // Capture all IPv6 traffic into TUN so IPv6 cannot bypass ADSHIELD,
            // and handle/block IPv6 packets explicitly in the TUN loop.
            builder.addAddress(VPN_IPV6_ADDRESS, 128)
            builder.addDnsServer(VPN_IPV6_DNS)
            builder.addRoute("::", 0)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        when (settings.appRoutingMode) {
            AppRoutingMode.EXCLUDE_SELECTED -> {
                // Always exclude ADSHIELD itself to prevent socket loops
                runCatching { builder.addDisallowedApplication(packageName) }
                settings.excludedPackages.forEach { pkg ->
                    if (pkg != packageName) {
                        runCatching { builder.addDisallowedApplication(pkg) }
                    }
                }
            }
            AppRoutingMode.INCLUDE_SELECTED -> {
                val targets = settings.includedPackages.filter { it != packageName }
                if (targets.isEmpty()) {
                    // Fallback: exclude self only if nothing selected yet, or apply empty allowlist?
                    // Note: Builder with zero allowed apps routes everything if addAllowedApplication wasn't called!
                    // So if user chose Mode B with 0 apps, exclude all launcher apps or warn; better: disallow self and reflect in UI.
                    runCatching { builder.addDisallowedApplication(packageName) }
                } else {
                    targets.forEach { pkg ->
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                }
            }
        }

        return builder.establish()
    }

    private fun runPacketLoop(
        pfd: ParcelFileDescriptor,
        dnsFilterEngine: DnsFilterEngine,
        attributionResolver: AppAttributionResolver
    ) {
        val input = FileInputStream(pfd.fileDescriptor)
        val buffer = ByteArray(32768)

        while (isLoopRunning.get()) {
            val len = try {
                input.read(buffer)
            } catch (_: Exception) {
                break
            }
            if (len < 0) break
            if (len == 0) continue

            val ip = PacketParsers.parseIpPacket(buffer, len) ?: continue

            // Explicit IPv6 handling when IPv6 forwarding isn't active
            if (ip.version == 6) {
                handleIpv6Packet(buffer, ip, dnsFilterEngine, attributionResolver)
                continue
            }

            when (ip.protocol) {
                PacketParsers.PROTO_UDP -> {
                    val udp = PacketParsers.parseUdp(buffer, ip) ?: continue
                    if (udp.dstPort == 53) {
                        val queryCopy = buffer.copyOfRange(udp.payloadOffset, udp.payloadOffset + udp.payloadLength)
                        val srcIp = ip.srcAddress
                        val dstIp = ip.dstAddress
                        val srcInet = ip.srcInetAddress()
                        val dstInet = ip.dstInetAddress()
                        val srcPort = udp.srcPort
                        val dstPort = udp.dstPort
                        val snapshot = currentSettings
                        val upstream = activeUpstreamDns

                        dnsExecutor.execute {
                            val attr = attributionResolver.resolveOwner(
                                PacketParsers.PROTO_UDP,
                                java.net.InetSocketAddress(srcInet, srcPort),
                                java.net.InetSocketAddress(dstInet, dstPort)
                            )
                            val outcome = dnsFilterEngine.processQuery(
                                queryBytes = queryCopy,
                                offset = 0,
                                length = queryCopy.size,
                                attribution = attr,
                                settings = snapshot,
                                upstreamServers = upstream
                            ) ?: return@execute

                            val respPacket = PacketParsers.buildIpv4UdpPacket(
                                srcIp = dstIp,
                                dstIp = srcIp,
                                srcPort = dstPort,
                                dstPort = srcPort,
                                payload = outcome.responseBytes
                            )
                            writePacketToTun(respPacket)
                        }
                    } else {
                        udpForwarder?.handleUdpPacket(buffer, ip, udp)
                    }
                }
                PacketParsers.PROTO_TCP -> {
                    val tcp = PacketParsers.parseTcp(buffer, ip) ?: continue
                    tcpForwarder?.handleTcpPacket(buffer, ip, tcp)
                }
                else -> Unit // Drop ICMP/other unhandled protocols cleanly
            }
        }
    }

    private fun handleIpv6Packet(
        buffer: ByteArray,
        ip: PacketParsers.IpPacketInfo,
        dnsFilterEngine: DnsFilterEngine,
        attributionResolver: AppAttributionResolver
    ) {
        when (ip.protocol) {
            PacketParsers.PROTO_UDP -> {
                val udp = PacketParsers.parseUdp(buffer, ip) ?: return
                if (udp.dstPort == 53) {
                    val queryCopy = buffer.copyOfRange(udp.payloadOffset, udp.payloadOffset + udp.payloadLength)
                    val srcIp = ip.srcAddress
                    val dstIp = ip.dstAddress
                    val srcInet = ip.srcInetAddress()
                    val dstInet = ip.dstInetAddress()
                    val srcPort = udp.srcPort
                    val dstPort = udp.dstPort
                    val snapshot = currentSettings
                    val upstream = activeUpstreamDns

                    dnsExecutor.execute {
                        val attr = attributionResolver.resolveOwner(
                            PacketParsers.PROTO_UDP,
                            java.net.InetSocketAddress(srcInet, srcPort),
                            java.net.InetSocketAddress(dstInet, dstPort)
                        )
                        val outcome = dnsFilterEngine.processQuery(
                            queryBytes = queryCopy,
                            offset = 0,
                            length = queryCopy.size,
                            attribution = attr,
                            settings = snapshot,
                            upstreamServers = upstream
                        ) ?: return@execute

                        val respPacket = PacketParsers.buildIpv6UdpPacket(
                            srcIp = dstIp,
                            dstIp = srcIp,
                            srcPort = dstPort,
                            dstPort = srcPort,
                            payload = outcome.responseBytes
                        )
                        writePacketToTun(respPacket)
                    }
                }
                // All other IPv6 UDP traffic (including IPv6 QUIC) is dropped explicitly when IPv6 is blocked
            }
            PacketParsers.PROTO_TCP -> {
                val tcp = PacketParsers.parseTcp(buffer, ip) ?: return
                if (!tcp.isRst) {
                    // Reject IPv6 TCP immediately with RST+ACK so dual-stack apps fall back to IPv4 fast
                    val rst = PacketParsers.buildIpv6TcpRstPacket(
                        srcIp = ip.dstAddress,
                        dstIp = ip.srcAddress,
                        srcPort = tcp.dstPort,
                        dstPort = tcp.srcPort,
                        seqNum = tcp.ackNum,
                        ackNum = tcp.seqNum + maxOf(1, tcp.payloadLength)
                    )
                    writePacketToTun(rst)
                }
            }
        }
    }

    private fun writePacketToTun(packet: ByteArray) {
        val out = tunOutputStream ?: return
        synchronized(tunWriteLock) {
            try {
                out.write(packet)
            } catch (_: Exception) {
            }
        }
    }

    private fun restartVpnInterfaceSafely() {
        stopForwardersAndTunOnly()
        startVpnInternal()
    }

    private fun stopForwardersAndTunOnly() {
        isLoopRunning.set(false)
        tcpForwarder?.stop()
        udpForwarder?.stop()
        tcpForwarder = null
        udpForwarder = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        tunOutputStream = null
        tunReadThread?.interrupt()
        tunReadThread = null
    }

    private fun stopVpnCompletely() {
        unregisterNetworkMonitor()
        stopForwardersAndTunOnly()
        VpnStateHolder.setStatus(ProtectionStatus.OFF)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        super.onRevoke()
        unregisterNetworkMonitor()
        stopForwardersAndTunOnly()
        VpnStateHolder.markRevoked()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterNetworkMonitor()
        stopForwardersAndTunOnly()
        dnsExecutor.shutdownNow()
        serviceScope.cancel()
        if (VpnStateHolder.state.value.status == ProtectionStatus.ON ||
            VpnStateHolder.state.value.status == ProtectionStatus.CONNECTING
        ) {
            VpnStateHolder.setStatus(ProtectionStatus.OFF)
        }
    }

    private fun registerNetworkMonitor() {
        if (networkCallback != null) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshNetworkAndUpstreamInfo()
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                refreshNetworkAndUpstreamInfo()
            }

            override fun onLost(network: Network) {
                refreshNetworkAndUpstreamInfo()
            }
        }
        networkCallback = cb
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterNetworkMonitor() {
        val cb = networkCallback ?: return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
        networkCallback = null
    }

    private fun refreshNetworkAndUpstreamInfo() {
        val settings = currentSettings
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val systemDns = ArrayList<String>()
        var privateDnsStatus = PrivateDnsStatus.OFF
        var privateDnsHost: String? = null

        if (cm != null) {
            val activeNet = cm.activeNetwork
            val props = activeNet?.let { cm.getLinkProperties(it) }
            if (props != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    privateDnsStatus = when {
                        props.isPrivateDnsActive && !props.privateDnsServerName.isNullOrBlank() -> PrivateDnsStatus.STRICT
                        props.isPrivateDnsActive -> PrivateDnsStatus.OPPORTUNISTIC
                        else -> PrivateDnsStatus.OFF
                    }
                    privateDnsHost = props.privateDnsServerName
                }
                for (addr in props.dnsServers) {
                    if (addr is Inet4Address) {
                        val host = addr.hostAddress ?: continue
                        if (host != VPN_IPV4_DNS && host != VPN_IPV4_ADDRESS) {
                            systemDns.add(host)
                        }
                    }
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val mode = runCatching {
                    Settings.Global.getString(contentResolver, "private_dns_mode")
                }.getOrNull()
                privateDnsStatus = when (mode) {
                    "hostname" -> PrivateDnsStatus.STRICT
                    "opportunistic" -> PrivateDnsStatus.OPPORTUNISTIC
                    "off" -> PrivateDnsStatus.OFF
                    else -> PrivateDnsStatus.UNKNOWN
                }
                privateDnsHost = runCatching {
                    Settings.Global.getString(contentResolver, "private_dns_specifier")
                }.getOrNull()
            }
        }

        val resolvedUpstream = when (settings.dnsMode) {
            DnsMode.CUSTOM -> listOf(settings.customPrimaryDns, settings.customSecondaryDns)
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != VPN_IPV4_DNS }
                .ifEmpty { listOf("1.1.1.1", "9.9.9.9") }
            DnsMode.AUTOMATIC -> systemDns.ifEmpty { listOf("1.1.1.1", "9.9.9.9") }
        }

        activeUpstreamDns = resolvedUpstream
        VpnStateHolder.updateNetworkInfo(
            upstreamDns = resolvedUpstream,
            privateDnsStatus = privateDnsStatus,
            privateDnsHost = privateDnsHost,
            ipv6Blocked = settings.blockIpv6
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = Intent(this, AdShieldVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(getString(R.string.vpn_notification_text))
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(0, getString(R.string.vpn_action_stop), stopPending)
            .build()
    }

    companion object {
        const val ACTION_START = "com.example.vpn.START"
        const val ACTION_STOP = "com.example.vpn.STOP"
        const val ACTION_RESTART = "com.example.vpn.RESTART"

        const val VPN_IPV4_ADDRESS = "10.111.222.2"
        const val VPN_IPV4_DNS = "10.111.222.1"
        const val VPN_IPV6_ADDRESS = "fd00:111:222::2"
        const val VPN_IPV6_DNS = "fd00:111:222::1"

        private const val CHANNEL_ID = "adshield_vpn_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, AdShieldVpnService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AdShieldVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun restart(context: Context) {
            val intent = Intent(context, AdShieldVpnService::class.java).apply {
                action = ACTION_RESTART
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
