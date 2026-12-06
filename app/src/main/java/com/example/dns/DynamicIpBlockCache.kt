package com.example.dns

import com.example.data.model.DomainCategory
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks dynamically resolved IPs belonging to blocked domains or CNAMEs (with TTL),
 * plus known public DoH/DoT server IPs for anti-bypass enforcement on port 443/853.
 */
class DynamicIpBlockCache(private val maxEntries: Int = 8192) {

    data class BlockedIpInfo(
        val domain: String,
        val category: DomainCategory,
        val expiresAtMs: Long
    )

    private val blockedIps = ConcurrentHashMap<String, BlockedIpInfo>()

    fun recordBlockedIp(
        ipBytes: ByteArray,
        domain: String,
        category: DomainCategory,
        ttlSeconds: Long,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val ipStr = formatIpKey(ipBytes) ?: return
        if (ipStr == "0.0.0.0" || ipStr == "::" || ipStr == "127.0.0.1") return
        if (blockedIps.size >= maxEntries) {
            evictExpired(nowMs)
            if (blockedIps.size >= maxEntries) {
                val iter = blockedIps.keys.iterator()
                var removed = 0
                while (iter.hasNext() && removed < maxEntries / 4) {
                    iter.next()
                    iter.remove()
                    removed++
                }
            }
        }
        val ttlMs = ttlSeconds.coerceIn(60L, 86400L) * 1000L
        blockedIps[ipStr] = BlockedIpInfo(
            domain = domain,
            category = category,
            expiresAtMs = nowMs + ttlMs
        )
    }

    fun isIpBlocked(ipBytes: ByteArray, nowMs: Long = System.currentTimeMillis()): BlockedIpInfo? {
        val ipStr = formatIpKey(ipBytes) ?: return null
        val info = blockedIps[ipStr] ?: return null
        if (nowMs >= info.expiresAtMs) {
            blockedIps.remove(ipStr, info)
            return null
        }
        return info
    }

    fun isIpStringBlocked(ipStr: String, nowMs: Long = System.currentTimeMillis()): BlockedIpInfo? {
        val info = blockedIps[ipStr] ?: return null
        if (nowMs >= info.expiresAtMs) {
            blockedIps.remove(ipStr, info)
            return null
        }
        return info
    }

    fun evictExpired(nowMs: Long = System.currentTimeMillis()) {
        val it = blockedIps.entries.iterator()
        while (it.hasNext()) {
            if (nowMs >= it.next().value.expiresAtMs) {
                it.remove()
            }
        }
    }

    fun clear() {
        blockedIps.clear()
    }

    fun size(): Int = blockedIps.size

    private fun formatIpKey(ipBytes: ByteArray): String? {
        return try {
            InetAddress.getByAddress(ipBytes).hostAddress?.substringBefore('%')
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        // Known public DoH / DoT server IPv4 & IPv6 addresses (for port 443/853 bypass blocking)
        val KNOWN_DOH_DOT_IPS: Map<String, String> = mapOf(
            "8.8.8.8" to "dns.google",
            "8.8.4.4" to "dns.google",
            "2001:4860:4860::8888" to "dns.google",
            "2001:4860:4860::8844" to "dns.google",
            "1.1.1.1" to "cloudflare-dns.com",
            "1.0.0.1" to "cloudflare-dns.com",
            "2606:4700:4700::1111" to "cloudflare-dns.com",
            "2606:4700:4700::1001" to "cloudflare-dns.com",
            "9.9.9.9" to "dns.quad9.net",
            "149.112.112.112" to "dns.quad9.net",
            "2620:fe::fe" to "dns.quad9.net",
            "2620:fe::9" to "dns.quad9.net",
            "94.140.14.14" to "dns.adguard-dns.com",
            "94.140.15.15" to "dns.adguard-dns.com",
            "45.90.28.0" to "dns.nextdns.io",
            "45.90.30.0" to "dns.nextdns.io",
            "208.67.222.222" to "doh.opendns.com",
            "208.67.220.220" to "doh.opendns.com"
        )

        val KNOWN_DOH_DOMAINS: Set<String> = setOf(
            "dns.google",
            "dns.google.com",
            "cloudflare-dns.com",
            "mozilla.cloudflare-dns.com",
            "1dot1dot1dot1.cloudflare-dns.com",
            "dns.quad9.net",
            "dns.adguard.com",
            "dns.adguard-dns.com",
            "dns.nextdns.io",
            "doh.opendns.com",
            "doh.cleanbrowsing.org",
            "dns.switch.ch",
            "doh.dns.sb"
        )
    }
}
