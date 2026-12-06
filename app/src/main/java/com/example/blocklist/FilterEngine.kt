package com.example.blocklist

import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import com.example.dns.DynamicIpBlockCache
import java.util.concurrent.ConcurrentHashMap

/**
 * Central multi-layer domain evaluation engine.
 * Priority rule: Whitelist ALWAYS wins over all blocklists and layers.
 */
class FilterEngine {

    data class Decision(
        val action: FilterAction,
        val layer: FilterLayer,
        val category: DomainCategory,
        val matchedRule: String? = null
    )

    @Volatile
    private var blockSet: CompactDomainSet = CompactDomainSet.EMPTY

    private val whitelistDomains = ConcurrentHashMap.newKeySet<String>()
    private val customBlockDomains = ConcurrentHashMap<String, DomainCategory>()

    @Volatile
    var blockDoHBypass: Boolean = true

    @Volatile
    var enableAds: Boolean = true

    @Volatile
    var enableTracking: Boolean = true

    @Volatile
    var enableAnalytics: Boolean = true

    @Volatile
    var enableMalware: Boolean = true

    @Volatile
    var loadedRuleCount: Int = 0
        private set

    fun updateBlockSet(newSet: CompactDomainSet) {
        blockSet = newSet
        loadedRuleCount = newSet.size
    }

    fun updateRules(whitelist: Set<String>, customBlocks: Map<String, DomainCategory>) {
        whitelistDomains.clear()
        whitelist.mapNotNull { DomainValidator.normalizeAndValidate(it) }
            .forEach { whitelistDomains.add(it) }

        customBlockDomains.clear()
        customBlocks.forEach { (k, v) ->
            DomainValidator.normalizeAndValidate(k)?.let { customBlockDomains[it] = v }
        }
    }

    fun isWhitelisted(domain: String): Boolean {
        val norm = domain.trimEnd('.').lowercase()
        if (norm.isEmpty()) return false
        var start = 0
        val len = norm.length
        while (start < len) {
            val dotIdx = norm.indexOf('.', start)
            if (dotIdx < 0) break
            val sub = if (start == 0) norm else norm.substring(start)
            if (whitelistDomains.contains(sub)) return true
            start = dotIdx + 1
        }
        return false
    }

    fun evaluateDomain(domain: String, layer: FilterLayer = FilterLayer.DNS): Decision {
        val norm = domain.trimEnd('.').lowercase()
        if (norm.isEmpty()) {
            return Decision(FilterAction.ALLOWED, layer, DomainCategory.NORMAL)
        }

        // 1. Whitelist always wins across all layers
        if (isWhitelisted(norm)) {
            return Decision(FilterAction.ALLOWED, layer, DomainCategory.NORMAL)
        }

        // 2. Known DoH/DoT bypass domain check
        if (blockDoHBypass && matchesSetWithSubdomains(norm, DynamicIpBlockCache.KNOWN_DOH_DOMAINS) != null) {
            return Decision(
                action = FilterAction.BLOCKED,
                layer = layer,
                category = DomainCategory.DOH_BYPASS,
                matchedRule = norm
            )
        }

        // 3. Custom user blocklist
        val customMatch = matchCustomBlockWithSubdomains(norm)
        if (customMatch != null) {
            return Decision(
                action = FilterAction.BLOCKED,
                layer = layer,
                category = customMatch.second,
                matchedRule = customMatch.first
            )
        }

        // 4. Compiled blocklist (500k+ capacity)
        val match = blockSet.matchWithSubdomains(norm)
        if (match != null && isCategoryEnabled(match.category)) {
            return Decision(
                action = FilterAction.BLOCKED,
                layer = layer,
                category = match.category,
                matchedRule = match.matchedRule
            )
        }

        return Decision(FilterAction.ALLOWED, layer, DomainCategory.NORMAL)
    }

    fun evaluateCnameChain(originalDomain: String, cnameTargets: List<String>): Decision {
        val normOrig = originalDomain.trimEnd('.').lowercase()
        if (isWhitelisted(normOrig)) {
            return Decision(FilterAction.ALLOWED, FilterLayer.CNAME, DomainCategory.NORMAL)
        }
        for (target in cnameTargets) {
            val targetDecision = evaluateDomain(target, FilterLayer.CNAME)
            if (targetDecision.action == FilterAction.BLOCKED) {
                return targetDecision.copy(layer = FilterLayer.CNAME)
            }
        }
        return Decision(FilterAction.ALLOWED, FilterLayer.CNAME, DomainCategory.NORMAL)
    }

    fun evaluateSni(sniHostname: String): Decision {
        return evaluateDomain(sniHostname, FilterLayer.SNI)
    }

    private fun isCategoryEnabled(category: DomainCategory): Boolean {
        return when (category) {
            DomainCategory.ADVERTISEMENT -> enableAds
            DomainCategory.ADVERTISING_TRACKER,
            DomainCategory.TRACKING_PIXEL,
            DomainCategory.KNOWN_TRACKING_SERVICE -> enableTracking
            DomainCategory.ANALYTICS_TRACKER -> enableAnalytics
            DomainCategory.MALWARE -> enableMalware
            DomainCategory.DOH_BYPASS -> blockDoHBypass
            DomainCategory.CUSTOM,
            DomainCategory.NORMAL,
            DomainCategory.UNKNOWN -> true
        }
    }

    private fun matchCustomBlockWithSubdomains(domain: String): Pair<String, DomainCategory>? {
        var start = 0
        val len = domain.length
        while (start < len) {
            val dotIdx = domain.indexOf('.', start)
            if (dotIdx < 0) break
            val sub = if (start == 0) domain else domain.substring(start)
            val cat = customBlockDomains[sub]
            if (cat != null) return sub to cat
            start = dotIdx + 1
        }
        return null
    }

    private fun matchesSetWithSubdomains(domain: String, set: Set<String>): String? {
        var start = 0
        val len = domain.length
        while (start < len) {
            val dotIdx = domain.indexOf('.', start)
            if (dotIdx < 0) break
            val sub = if (start == 0) domain else domain.substring(start)
            if (set.contains(sub)) return sub
            start = dotIdx + 1
        }
        return null
    }
}
