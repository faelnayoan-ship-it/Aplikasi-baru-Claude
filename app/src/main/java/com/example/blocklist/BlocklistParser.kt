package com.example.blocklist

object BlocklistParser {

    sealed class ParsedRule {
        data class Block(val domain: String) : ParsedRule()
        data class Allow(val domain: String) : ParsedRule()
    }

    private val IGNORED_HOSTS = setOf(
        "localhost",
        "localhost.localdomain",
        "local",
        "broadcasthost",
        "ip6-localhost",
        "ip6-loopback",
        "ip6-localnet",
        "ip6-mcastprefix",
        "ip6-allnodes",
        "ip6-allrouters",
        "0.0.0.0"
    )

    /**
     * Parses a single line from hosts, domain-only, or Adblock DNS (||domain^ / @@||domain^) format.
     * Cosmetic filters, URL path rules, regex rules, and invalid domains are safely ignored.
     */
    fun parseLine(rawLine: String): ParsedRule? {
        var line = rawLine.trim()
        if (line.isEmpty()) return null
        if (line.startsWith("#") || line.startsWith("!") || line.startsWith("[")) return null

        // Ignore cosmetic and scriptlet rules
        if (line.contains("##") || line.contains("#@#") || line.contains("#?#") || line.contains("#%#")) {
            return null
        }

        // Strip inline comments for hosts files
        val hashIdx = line.indexOf('#')
        if (hashIdx > 0) {
            line = line.substring(0, hashIdx).trim()
        }
        if (line.isEmpty()) return null

        // Ignore regex rules
        if (line.startsWith("/") && line.endsWith("/")) return null

        // Adblock exception rule: @@||domain^
        if (line.startsWith("@@||")) {
            val domain = extractAdblockDomain(line.removePrefix("@@||")) ?: return null
            return ParsedRule.Allow(domain)
        }

        // Adblock block rule: ||domain^
        if (line.startsWith("||")) {
            val domain = extractAdblockDomain(line.removePrefix("||")) ?: return null
            return ParsedRule.Block(domain)
        }

        // Ignore other adblock rules containing paths, wildcards, or modifiers without ||
        if (line.contains('/') || line.contains('*') || line.contains('$')) return null

        // Hosts file format: <ip> <domain> [aliases...]
        val parts = line.split(Regex("\\s+"))
        if (parts.size >= 2) {
            val first = parts[0]
            if (DomainValidator.isValidIpAddress(first)) {
                val candidate = parts[1].lowercase()
                if (candidate in IGNORED_HOSTS) return null
                val valid = DomainValidator.normalizeAndValidate(candidate) ?: return null
                return ParsedRule.Block(valid)
            }
            return null
        }

        // Domain-only format
        if (parts.size == 1) {
            val candidate = parts[0].lowercase()
            if (candidate in IGNORED_HOSTS) return null
            val valid = DomainValidator.normalizeAndValidate(candidate) ?: return null
            return ParsedRule.Block(valid)
        }

        return null
    }

    private fun extractAdblockDomain(afterPrefix: String): String? {
        // Strip modifiers after '$' (but ignore rules with path '/' before '^' or '$')
        val dollarIdx = afterPrefix.indexOf('$')
        val body = if (dollarIdx >= 0) afterPrefix.substring(0, dollarIdx) else afterPrefix
        val caretIdx = body.indexOf('^')
        val domainPart = if (caretIdx >= 0) {
            val trailing = body.substring(caretIdx + 1)
            // If there is a path after '^' (e.g. ||example.com^/ads.js), cannot enforce at DNS level
            if (trailing.isNotEmpty() && trailing != "|") return null
            body.substring(0, caretIdx)
        } else {
            body
        }
        // Reject path rules or wildcards
        if (domainPart.contains('/') || domainPart.contains('*')) return null
        val cleaned = domainPart.trimEnd('|')
        return DomainValidator.normalizeAndValidate(cleaned)
    }
}
