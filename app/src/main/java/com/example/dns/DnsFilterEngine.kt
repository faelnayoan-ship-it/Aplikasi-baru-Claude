package com.example.dns

import com.example.apps.AppAttributionResolver
import com.example.blocklist.FilterEngine
import com.example.data.model.BlockResponseMode
import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import com.example.data.prefs.SettingsSnapshot
import com.example.stats.ProtectionEventRecorder
import com.example.vpn.VpnStateHolder

/**
 * Coordinates local DNS filtering, caching, CNAME uncloaking, dynamic IP recording,
 * IPv6 AAAA suppression (when IPv6 blocking is active), and upstream forwarding.
 */
class DnsFilterEngine(
    private val filterEngine: FilterEngine,
    private val dnsCache: DnsCache,
    private val dynamicIpBlockCache: DynamicIpBlockCache,
    private val upstreamClient: UpstreamDnsClient,
    private val eventRecorder: ProtectionEventRecorder
) {

    data class FilterOutcome(
        val responseBytes: ByteArray,
        val domain: String,
        val action: FilterAction,
        val layer: FilterLayer,
        val category: DomainCategory,
        val fromCache: Boolean,
        val latencyMs: Long,
        val upstreamError: String? = null
    )

    fun processQuery(
        queryBytes: ByteArray,
        offset: Int,
        length: Int,
        attribution: AppAttributionResolver.Attribution,
        settings: SettingsSnapshot,
        upstreamServers: List<String>
    ): FilterOutcome? {
        val startNs = System.nanoTime()
        val parsed = DnsPacket.parse(queryBytes, offset, length) ?: return null
        val question = parsed.primaryQuestion ?: return null
        val domain = question.name
        val qtype = question.qtype
        val rawQuery = if (offset == 0 && length == queryBytes.size) {
            queryBytes
        } else {
            queryBytes.copyOfRange(offset, offset + length)
        }

        // 1. Evaluate domain against Whitelist + Blocklist + DoH Bypass
        val domainDecision = filterEngine.evaluateDomain(domain, FilterLayer.DNS)
        if (domainDecision.action == FilterAction.BLOCKED) {
            val resp = buildBlockedResponse(rawQuery, settings.blockResponseMode)
                ?: return null
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            recordEvent(domain, attribution, FilterAction.BLOCKED, FilterLayer.DNS, domainDecision.category, settings.blockResponseMode.name, latencyMs)
            return FilterOutcome(resp, domain, FilterAction.BLOCKED, FilterLayer.DNS, domainDecision.category, false, latencyMs)
        }

        // 2. Explicit IPv6 blocking: suppress AAAA answers for non-blocked domains so apps use IPv4 cleanly
        if (qtype == DnsPacket.TYPE_AAAA && settings.blockIpv6) {
            val noData = DnsPacket.buildNoDataResponse(rawQuery) ?: return null
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            // Do not inflate ad/tracker blocked counters for IPv6 dual-stack suppression
            return FilterOutcome(noData, domain, FilterAction.ALLOWED, FilterLayer.DNS, DomainCategory.NORMAL, false, latencyMs)
        }

        // 3. Check TTL DNS cache (<1ms)
        val cached = dnsCache.get(domain, qtype)
        if (cached != null) {
            // Re-verify whitelist/blocklist didn't change
            val respWithTx = DnsPacket.rewriteTransactionId(cached.responseBytes, parsed.transactionId)
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            VpnStateHolder.recordDnsMetric(cacheHit = true, latencyMs = latencyMs)
            recordEvent(domain, attribution, cached.action, cached.layer, cached.category, "Cached", latencyMs)
            return FilterOutcome(respWithTx, domain, cached.action, cached.layer, cached.category, true, latencyMs)
        }

        // 4. Forward to upstream DNS via protect()ed socket
        return when (val upstreamResult = upstreamClient.resolve(rawQuery, upstreamServers, settings.dnsTimeoutMs)) {
            is UpstreamDnsClient.Result.Failure -> {
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                VpnStateHolder.recordDnsMetric(cacheHit = false, latencyMs = latencyMs, upstreamError = upstreamResult.errorMessage)
                val servFail = DnsPacket.buildServFailResponse(rawQuery) ?: return null
                FilterOutcome(servFail, domain, FilterAction.ALLOWED, FilterLayer.DNS, DomainCategory.NORMAL, false, latencyMs, upstreamResult.errorMessage)
            }
            is UpstreamDnsClient.Result.Success -> {
                val respBytes = upstreamResult.responseBytes
                val parsedResp = DnsPacket.parse(respBytes)

                // 4a. CNAME Uncloaking check
                if (settings.enableCnameUncloaking && parsedResp != null && parsedResp.cnameChain.isNotEmpty()) {
                    val cnameDecision = filterEngine.evaluateCnameChain(domain, parsedResp.cnameChain)
                    if (cnameDecision.action == FilterAction.BLOCKED) {
                        // Record resolved IPs into dynamic IP block cache before discarding answer
                        if (settings.enableDynamicIpBlocking) {
                            for ((ipBytes, ttl) in parsedResp.resolvedIps) {
                                dynamicIpBlockCache.recordBlockedIp(ipBytes, domain, cnameDecision.category, ttl)
                            }
                        }
                        val blockedResp = buildBlockedResponse(rawQuery, settings.blockResponseMode) ?: return null
                        dnsCache.put(domain, qtype, blockedResp, FilterAction.BLOCKED, FilterLayer.CNAME, cnameDecision.category, 120L)
                        val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                        VpnStateHolder.recordDnsMetric(cacheHit = false, latencyMs = latencyMs, upstreamError = null)
                        recordEvent(
                            domain,
                            attribution,
                            FilterAction.BLOCKED,
                            FilterLayer.CNAME,
                            cnameDecision.category,
                            "CNAME -> ${cnameDecision.matchedRule ?: "blocked"}",
                            latencyMs
                        )
                        return FilterOutcome(blockedResp, domain, FilterAction.BLOCKED, FilterLayer.CNAME, cnameDecision.category, false, latencyMs)
                    }
                }

                // 4b. Cache and return allowed response
                val ttl = parsedResp?.minTtlSeconds ?: 60L
                dnsCache.put(domain, qtype, respBytes, FilterAction.ALLOWED, FilterLayer.DNS, DomainCategory.NORMAL, ttl)
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                VpnStateHolder.recordDnsMetric(cacheHit = false, latencyMs = latencyMs, upstreamError = null)
                recordEvent(domain, attribution, FilterAction.ALLOWED, FilterLayer.DNS, DomainCategory.NORMAL, "Upstream ${upstreamResult.serverUsed}", latencyMs)
                FilterOutcome(respBytes, domain, FilterAction.ALLOWED, FilterLayer.DNS, DomainCategory.NORMAL, false, latencyMs)
            }
        }
    }

    private fun buildBlockedResponse(rawQuery: ByteArray, mode: BlockResponseMode): ByteArray? {
        return when (mode) {
            BlockResponseMode.NXDOMAIN -> DnsPacket.buildNxDomainResponse(rawQuery)
            BlockResponseMode.ZERO_IP -> DnsPacket.buildZeroIpResponse(rawQuery)
        }
    }

    private fun recordEvent(
        domain: String,
        attribution: AppAttributionResolver.Attribution,
        action: FilterAction,
        layer: FilterLayer,
        category: DomainCategory,
        detail: String,
        latencyMs: Long
    ) {
        eventRecorder.record(
            ProtectionEventRecorder.FilterEvent(
                timestampMs = System.currentTimeMillis(),
                domain = domain,
                packageName = attribution.packageName,
                appName = attribution.appName,
                action = action,
                layer = layer,
                category = category,
                responseDetail = detail,
                latencyMs = latencyMs
            )
        )
    }
}
