package com.example.blocklist

import com.example.data.model.BlocklistSourceCategory
import com.example.data.model.DomainCategory

object TrackerClassifier {

    private val PIXEL_PREFIXES = listOf("pixel.", "px.", "beacon.", "telemetry.", "t.", "tr.", "bat.")
    private val PIXEL_DOMAINS = setOf(
        "pixel.facebook.com",
        "px.ads.linkedin.com",
        "ct.pinterest.com",
        "tr.snapchat.com",
        "bat.bing.com",
        "sb.scorecardresearch.com",
        "pixel.wp.com",
        "pixel.rubiconproject.com"
    )

    private val ANALYTICS_KEYWORDS = listOf(
        "analytics", "mixpanel", "amplitude", "segment", "flurry",
        "hotjar", "newrelic", "bugsnag", "sentry", "crashlytics",
        "appcenter", "matomo", "piwik", "clicky", "chartbeat", "heap"
    )

    private val AD_TRACKER_KEYWORDS = listOf(
        "app-measurement", "adjust.com", "appsflyer", "branch.io",
        "kochava", "singular.net", "tenjin", "adservice", "attribution",
        "moatads", "doubleverify", "iasds01", "integralads"
    )

    private val KNOWN_TRACKING_SERVICES = setOf(
        "scorecardresearch.com",
        "quantserve.com",
        "omtrdc.net",
        "demdex.net",
        "bluekai.com",
        "krxd.net",
        "liveramp.com",
        "tapad.com",
        "lotame.com",
        "crwdcntrl.net",
        "rlcdn.com",
        "exelator.com",
        "eyeota.net",
        "agkn.com",
        "mc.yandex.ru"
    )

    fun classify(domain: String, sourceCategory: BlocklistSourceCategory): DomainCategory {
        val d = domain.lowercase()
        if (sourceCategory == BlocklistSourceCategory.MALWARE) {
            return DomainCategory.MALWARE
        }
        if (d in PIXEL_DOMAINS || PIXEL_PREFIXES.any { d.startsWith(it) }) {
            return DomainCategory.TRACKING_PIXEL
        }
        if (KNOWN_TRACKING_SERVICES.any { d == it || d.endsWith(".$it") }) {
            return DomainCategory.KNOWN_TRACKING_SERVICE
        }
        if (AD_TRACKER_KEYWORDS.any { d.contains(it) }) {
            return DomainCategory.ADVERTISING_TRACKER
        }
        if (ANALYTICS_KEYWORDS.any { d.contains(it) }) {
            return DomainCategory.ANALYTICS_TRACKER
        }
        return when (sourceCategory) {
            BlocklistSourceCategory.ADVERTISEMENT -> DomainCategory.ADVERTISEMENT
            BlocklistSourceCategory.TRACKING -> DomainCategory.ADVERTISING_TRACKER
            BlocklistSourceCategory.ANALYTICS -> DomainCategory.ANALYTICS_TRACKER
            BlocklistSourceCategory.MALWARE -> DomainCategory.MALWARE
        }
    }
}
