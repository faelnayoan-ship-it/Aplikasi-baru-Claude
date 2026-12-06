package com.example.data.model

enum class ProtectionStatus {
    OFF,
    CONNECTING,
    ON,
    UPDATING_BLOCKLIST,
    CONNECTION_ERROR,
    PERMISSION_REQUIRED
}

enum class BlockResponseMode {
    NXDOMAIN,
    ZERO_IP
}

enum class FilterLayer {
    DNS,
    CNAME,
    IP,
    SNI,
    QUIC
}

enum class FilterAction {
    BLOCKED,
    ALLOWED
}

enum class DomainCategory {
    ADVERTISEMENT,
    ADVERTISING_TRACKER,
    ANALYTICS_TRACKER,
    TRACKING_PIXEL,
    KNOWN_TRACKING_SERVICE,
    MALWARE,
    DOH_BYPASS,
    CUSTOM,
    NORMAL,
    UNKNOWN;

    fun isTracker(): Boolean = when (this) {
        ADVERTISING_TRACKER,
        ANALYTICS_TRACKER,
        TRACKING_PIXEL,
        KNOWN_TRACKING_SERVICE -> true
        else -> false
    }

    fun isAdvertisement(): Boolean = this == ADVERTISEMENT
}

enum class BlocklistSourceCategory {
    ADVERTISEMENT,
    TRACKING,
    ANALYTICS,
    MALWARE
}

enum class AppRoutingMode {
    EXCLUDE_SELECTED, // Mode A: protect all except excluded (addDisallowedApplication)
    INCLUDE_SELECTED  // Mode B: protect only selected (addAllowedApplication)
}

enum class DnsMode {
    AUTOMATIC,
    CUSTOM
}

enum class PrivateDnsStatus {
    OFF,
    OPPORTUNISTIC,
    STRICT,
    UNKNOWN
}

enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val flag: String,
    val isRtl: Boolean = false
) {
    INDONESIAN("id", "Bahasa Indonesia", "🇮🇩"),
    ENGLISH("en", "English", "🇬🇧"),
    JAVANESE("jv", "Basa Jawa", "🇮🇩"),
    SPANISH("es", "Español", "🇪🇸"),
    FRENCH("fr", "Français", "🇫🇷"),
    PORTUGUESE("pt", "Português", "🇧🇷"),
    ARABIC("ar", "العربية", "🇸🇦", isRtl = true),
    HINDI("hi", "हिन्दी", "🇮🇳"),
    CHINESE("zh", "中文", "🇨🇳"),
    JAPANESE("ja", "日本語", "🇯🇵"),
    KOREAN("ko", "한국어", "🇰🇷")
}

enum class AppScanLabel {
    POSSIBLE_AD_DOMAINS,
    POSSIBLE_TRACKERS,
    NO_KNOWN_AD_DOMAINS_DETECTED,
    NOT_ENOUGH_DATA
}

enum class AppFilterTab {
    ALL,
    POSSIBLE_AD_SUPPORTED,
    SELECTED,
    SYSTEM
}
