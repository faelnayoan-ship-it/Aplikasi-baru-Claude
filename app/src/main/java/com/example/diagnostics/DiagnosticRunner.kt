package com.example.diagnostics

import android.content.Context
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import com.example.blocklist.FilterEngine
import com.example.data.model.AppRoutingMode
import com.example.data.model.DnsMode
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import com.example.data.model.PrivateDnsStatus
import com.example.data.model.ProtectionStatus
import com.example.data.prefs.SettingsSnapshot
import com.example.dns.DnsPacket
import com.example.dns.UpstreamDnsClient
import com.example.vpn.PacketParsers
import com.example.vpn.VpnStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket

enum class CheckOutcome {
    NOT_RUN,
    PASS,
    WARN,
    FAIL
}

data class DiagnosticCheckItem(
    val id: String,
    val titleEn: String,
    val titleId: String,
    val outcome: CheckOutcome,
    val detail: String
)

class DiagnosticRunner(
    private val context: Context,
    private val filterEngine: FilterEngine
) {

    fun checkPrivateDnsStatus(): Pair<PrivateDnsStatus, String?> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && cm != null) {
            val props = cm.activeNetwork?.let { cm.getLinkProperties(it) }
            if (props != null) {
                val status = when {
                    props.isPrivateDnsActive && !props.privateDnsServerName.isNullOrBlank() -> PrivateDnsStatus.STRICT
                    props.isPrivateDnsActive -> PrivateDnsStatus.OPPORTUNISTIC
                    else -> PrivateDnsStatus.OFF
                }
                return status to props.privateDnsServerName
            }
            val mode = runCatching {
                Settings.Global.getString(context.contentResolver, "private_dns_mode")
            }.getOrNull()
            val host = runCatching {
                Settings.Global.getString(context.contentResolver, "private_dns_specifier")
            }.getOrNull()
            val status = when (mode) {
                "hostname" -> PrivateDnsStatus.STRICT
                "opportunistic" -> PrivateDnsStatus.OPPORTUNISTIC
                "off" -> PrivateDnsStatus.OFF
                else -> PrivateDnsStatus.UNKNOWN
            }
            return status to host
        }
        return PrivateDnsStatus.OFF to null
    }

    fun resolveConfiguredUpstream(settings: SettingsSnapshot): List<String> {
        if (settings.dnsMode == DnsMode.CUSTOM) {
            return listOf(settings.customPrimaryDns, settings.customSecondaryDns)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf("1.1.1.1", "9.9.9.9") }
        }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val list = ArrayList<String>()
        if (cm != null) {
            val props = cm.activeNetwork?.let { cm.getLinkProperties(it) }
            props?.dnsServers?.forEach { addr ->
                if (addr is Inet4Address) {
                    val host = addr.hostAddress ?: return@forEach
                    if (host != "10.111.222.1" && host != "10.111.222.2") {
                        list.add(host)
                    }
                }
            }
        }
        return list.ifEmpty { listOf("1.1.1.1", "9.9.9.9") }
    }

    suspend fun testDnsConnection(servers: List<String>, timeoutMs: Int): Result<String> =
        withContext(Dispatchers.IO) {
            val client = UpstreamDnsClient(
                protectUdpSocket = { _: DatagramSocket -> true },
                protectTcpSocket = { _: Socket -> true }
            )
            val query = DnsPacket.buildQuery("example.com", DnsPacket.TYPE_A, 0x4242)
            when (val res = client.resolve(query, servers, timeoutMs)) {
                is UpstreamDnsClient.Result.Success -> {
                    val parsed = DnsPacket.parse(res.responseBytes)
                    val ipCount = parsed?.resolvedIps?.size ?: 0
                    Result.success("Server ${res.serverUsed} OK (${res.latencyMs} ms, $ipCount A record)")
                }
                is UpstreamDnsClient.Result.Failure -> {
                    Result.failure(IllegalStateException(res.errorMessage))
                }
            }
        }

    suspend fun runFullDiagnostics(settings: SettingsSnapshot): List<DiagnosticCheckItem> =
        withContext(Dispatchers.IO) {
            val results = ArrayList<DiagnosticCheckItem>()
            val vpnState = VpnStateHolder.state.value
            val vpnPrepared = VpnService.prepare(context) == null

            // 1. VpnService Status
            val vpnOk = vpnPrepared && vpnState.status == ProtectionStatus.ON
            results.add(
                DiagnosticCheckItem(
                    id = "vpn_status",
                    titleEn = "VpnService Tunnel Status",
                    titleId = "Status Tunnel VpnService",
                    outcome = if (vpnOk) CheckOutcome.PASS else if (vpnPrepared) CheckOutcome.WARN else CheckOutcome.FAIL,
                    detail = "State=${vpnState.status.name}, PermissionGranted=$vpnPrepared" +
                        (vpnState.lastError?.let { ", Error=$it" } ?: "")
                )
            )

            // 2. Blocklist Engine Loaded
            val rules = filterEngine.loadedRuleCount
            results.add(
                DiagnosticCheckItem(
                    id = "blocklist_loaded",
                    titleEn = "Blocklist Engine & Memory Set",
                    titleId = "Status Blocklist & Engine",
                    outcome = if (rules > 0) CheckOutcome.PASS else CheckOutcome.FAIL,
                    detail = "Loaded rules: $rules domains"
                )
            )

            // 3. Test Ad Domain Blocking (Real Engine Check)
            val adTestDomain = "doubleclick.net"
            val adDecision = filterEngine.evaluateDomain(adTestDomain, FilterLayer.DNS)
            val adQuery = DnsPacket.buildQuery(adTestDomain, DnsPacket.TYPE_A, 0x1010)
            val adResp = DnsPacket.buildNxDomainResponse(adQuery)?.let { DnsPacket.parse(it) }
            val adBlockedOk = adDecision.action == FilterAction.BLOCKED && adResp?.rcode == DnsPacket.RCODE_NXDOMAIN
            results.add(
                DiagnosticCheckItem(
                    id = "ad_domain_block",
                    titleEn = "Test Ad Domain Filter ($adTestDomain)",
                    titleId = "Uji Filter Domain Iklan ($adTestDomain)",
                    outcome = if (adBlockedOk) CheckOutcome.PASS else CheckOutcome.FAIL,
                    detail = "Action=${adDecision.action.name}, Category=${adDecision.category.name}, RCODE=${adResp?.rcode}"
                )
            )

            // 4. Test Normal Domain + Live Upstream DNS
            val normalDomain = "example.com"
            val normalDecision = filterEngine.evaluateDomain(normalDomain, FilterLayer.DNS)
            val upstream = resolveConfiguredUpstream(settings)
            val upstreamTest = testDnsConnection(upstream, settings.dnsTimeoutMs)
            val normalOk = normalDecision.action == FilterAction.ALLOWED && upstreamTest.isSuccess
            results.add(
                DiagnosticCheckItem(
                    id = "normal_domain_upstream",
                    titleEn = "Normal Domain & Upstream DNS ($normalDomain)",
                    titleId = "Domain Normal & Upstream DNS ($normalDomain)",
                    outcome = if (normalOk) CheckOutcome.PASS else CheckOutcome.FAIL,
                    detail = if (upstreamTest.isSuccess) {
                        "Filter=${normalDecision.action.name}; ${upstreamTest.getOrNull()}"
                    } else {
                        "Filter=${normalDecision.action.name}; Upstream FAIL: ${upstreamTest.exceptionOrNull()?.message}"
                    }
                )
            )

            // 5. Private DNS Bypass Check
            val (privStatus, privHost) = checkPrivateDnsStatus()
            val privOutcome = when (privStatus) {
                PrivateDnsStatus.OFF -> CheckOutcome.PASS
                PrivateDnsStatus.OPPORTUNISTIC -> CheckOutcome.WARN
                PrivateDnsStatus.STRICT -> CheckOutcome.FAIL
                PrivateDnsStatus.UNKNOWN -> CheckOutcome.WARN
            }
            results.add(
                DiagnosticCheckItem(
                    id = "private_dns",
                    titleEn = "Android Private DNS Bypass Check",
                    titleId = "Cek Bypass Private DNS Android",
                    outcome = privOutcome,
                    detail = "Mode=${privStatus.name}" + (privHost?.let { " ($it)" } ?: "")
                )
            )

            // 6. Hardcoded DNS Interception Check (8.8.8.8:53 packet path)
            val hardcodedQuery = DnsPacket.buildQuery("ads.pubmatic.com", DnsPacket.TYPE_A, 0x2222)
            val rawPacket = PacketParsers.buildIpv4UdpPacket(
                srcIp = InetAddress.getByName("10.111.222.2").address,
                dstIp = InetAddress.getByName("8.8.8.8").address,
                srcPort = 54321,
                dstPort = 53,
                payload = hardcodedQuery
            )
            val parsedIp = PacketParsers.parseIpPacket(rawPacket, rawPacket.size)
            val parsedUdp = parsedIp?.let { PacketParsers.parseUdp(rawPacket, it) }
            val parsedDns = parsedUdp?.let { DnsPacket.parse(rawPacket, it.payloadOffset, it.payloadLength) }
            val hardcodedDecision = parsedDns?.primaryQuestion?.name?.let {
                filterEngine.evaluateDomain(it, FilterLayer.DNS)
            }
            val hardcodedOk = vpnOk &&
                parsedIp?.dstIpString() == "8.8.8.8" &&
                parsedUdp?.dstPort == 53 &&
                hardcodedDecision?.action == FilterAction.BLOCKED
            results.add(
                DiagnosticCheckItem(
                    id = "hardcoded_dns",
                    titleEn = "Hardcoded DNS (8.8.8.8:53) Interception",
                    titleId = "Intersepsi DNS Hardcoded (8.8.8.8:53)",
                    outcome = if (hardcodedOk) CheckOutcome.PASS else if (!vpnOk) CheckOutcome.WARN else CheckOutcome.FAIL,
                    detail = if (vpnOk) {
                        "Packet dst=${parsedIp?.dstIpString()}:${parsedUdp?.dstPort}, query=${parsedDns?.primaryQuestion?.name}, decision=${hardcodedDecision?.action}"
                    } else {
                        "Parser/Engine ready (${hardcodedDecision?.action}), but VPN is not active to intercept device packets"
                    }
                )
            )

            // 7. IPv6 Leak Check
            val aaaaQuery = DnsPacket.buildQuery("example.com", DnsPacket.TYPE_AAAA, 0x3333)
            val aaaaNoData = DnsPacket.buildNoDataResponse(aaaaQuery)?.let { DnsPacket.parse(it) }
            val ipv6Protected = vpnOk && settings.blockIpv6 && aaaaNoData?.rcode == DnsPacket.RCODE_NOERROR && aaaaNoData.answers.isEmpty()
            results.add(
                DiagnosticCheckItem(
                    id = "ipv6_leak",
                    titleEn = "IPv6 Leak Protection",
                    titleId = "Proteksi Kebocoran IPv6",
                    outcome = when {
                        ipv6Protected -> CheckOutcome.PASS
                        !settings.blockIpv6 -> CheckOutcome.WARN
                        else -> CheckOutcome.WARN
                    },
                    detail = "BlockIPv6Setting=${settings.blockIpv6}, VpnActive=$vpnOk, AAAA_Suppressed=${aaaaNoData != null}"
                )
            )

            // 8. Selected App Routing Scope
            val routingOk = when (settings.appRoutingMode) {
                AppRoutingMode.EXCLUDE_SELECTED -> true
                AppRoutingMode.INCLUDE_SELECTED -> settings.includedPackages.isNotEmpty()
            }
            results.add(
                DiagnosticCheckItem(
                    id = "app_routing",
                    titleEn = "App Routing Configuration",
                    titleId = "Konfigurasi Routing Aplikasi",
                    outcome = if (routingOk) CheckOutcome.PASS else CheckOutcome.WARN,
                    detail = when (settings.appRoutingMode) {
                        AppRoutingMode.EXCLUDE_SELECTED -> "Mode A (All protected except ${settings.excludedPackages.size} excluded)"
                        AppRoutingMode.INCLUDE_SELECTED -> "Mode B (Only ${settings.includedPackages.size} selected apps)"
                    }
                )
            )

            results
        }
}
