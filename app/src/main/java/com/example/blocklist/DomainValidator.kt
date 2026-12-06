package com.example.blocklist

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

object DomainValidator {

    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun normalizeAndValidate(raw: String): String? {
        var s = raw.trim().lowercase()
        if (s.isEmpty()) return null
        if (s.endsWith(".")) {
            s = s.dropLast(1)
        }
        if (s.length !in 3..253) return null
        if (!s.contains('.')) return null
        if (IPV4_REGEX.matches(s) || s.contains(':')) return null

        val labels = s.split('.')
        if (labels.size < 2) return null
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return null
            if (label.first() == '-' || label.last() == '-') return null
            for (ch in label) {
                val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '-' || ch == '_'
                if (!ok) return null
            }
        }
        // Reject common localhost / pseudo-hostnames
        if (s == "localhost.localdomain" || s.endsWith(".local") || s.endsWith(".localhost")) {
            return null
        }
        return s
    }

    fun isValidIpAddress(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return try {
            // Avoid DNS resolution by checking numeric format first
            val isV4Literal = IPV4_REGEX.matches(trimmed) &&
                trimmed.split('.').all { it.toIntOrNull()?.let { n -> n in 0..255 } == true }
            if (isV4Literal) return true
            if (trimmed.contains(':')) {
                val addr = InetAddress.getByName(trimmed)
                addr is Inet6Address || addr is Inet4Address
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
