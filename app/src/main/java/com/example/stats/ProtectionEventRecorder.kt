package com.example.stats

import com.example.data.db.AdShieldDatabase
import com.example.data.db.AppTrafficStatEntity
import com.example.data.db.DailyStatEntity
import com.example.data.db.ProtectionLogEntity
import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records real filtering events asynchronously without blocking the VPN packet loop.
 * Every filtering decision is counted exactly once in daily totals and app attribution stats.
 */
class ProtectionEventRecorder(private val database: AdShieldDatabase) {

    data class FilterEvent(
        val timestampMs: Long,
        val domain: String,
        val packageName: String?,
        val appName: String,
        val action: FilterAction,
        val layer: FilterLayer,
        val category: DomainCategory,
        val responseDetail: String,
        val latencyMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val channel = Channel<FilterEvent>(capacity = 512)
    private val logDao = database.protectionLogDao()
    private val statsDao = database.statsDao()

    private val dateFormatter = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }

    init {
        scope.launch {
            val batch = ArrayList<FilterEvent>(32)
            while (isActive) {
                val first = channel.receiveCatching().getOrNull() ?: break
                batch.add(first)
                while (batch.size < 32) {
                    val next = channel.tryReceive().getOrNull() ?: break
                    batch.add(next)
                }
                flushBatch(batch)
                batch.clear()
                delay(250)
            }
        }
    }

    fun record(event: FilterEvent) {
        channel.trySend(event)
    }

    private suspend fun flushBatch(events: List<FilterEvent>) {
        if (events.isEmpty()) return
        try {
            val logs = events.map {
                ProtectionLogEntity(
                    timestampMs = it.timestampMs,
                    domain = it.domain,
                    packageName = it.packageName,
                    appName = it.appName,
                    action = it.action,
                    layer = it.layer,
                    category = it.category,
                    responseDetail = it.responseDetail,
                    latencyMs = it.latencyMs
                )
            }
            logDao.insertAll(logs)

            // Aggregate daily stats (1 event = 1 request, mutually exclusive blocked Ads vs Trackers)
            val dailyMap = HashMap<String, DailyStatEntity>()
            for (ev in events) {
                val dateKey = dateFormatter.get()!!.format(Date(ev.timestampMs))
                val current = dailyMap[dateKey] ?: statsDao.getDailyStat(dateKey) ?: DailyStatEntity(dateKey)
                val isBlocked = ev.action == FilterAction.BLOCKED
                val isAd = isBlocked && ev.category.isAdvertisement()
                val isTracker = isBlocked && ev.category.isTracker()
                dailyMap[dateKey] = current.copy(
                    totalRequests = current.totalRequests + 1,
                    blockedRequests = current.blockedRequests + if (isBlocked) 1 else 0,
                    allowedRequests = current.allowedRequests + if (!isBlocked) 1 else 0,
                    blockedAds = current.blockedAds + if (isAd) 1 else 0,
                    blockedTrackers = current.blockedTrackers + if (isTracker) 1 else 0
                )
            }
            dailyMap.values.forEach { statsDao.upsertDailyStat(it) }

            // Aggregate per-app traffic stats only when attribution is actually known
            val appMap = HashMap<String, AppTrafficStatEntity>()
            for (ev in events) {
                val pkg = ev.packageName ?: continue
                val current = appMap[pkg] ?: statsDao.getAppTrafficStat(pkg) ?: AppTrafficStatEntity(
                    packageName = pkg,
                    appName = ev.appName
                )
                val isBlocked = ev.action == FilterAction.BLOCKED
                val isAd = isBlocked && ev.category.isAdvertisement()
                val isTracker = isBlocked && ev.category.isTracker()

                val updatedAdCsv = if (isAd) appendDomainCsv(current.observedAdDomainsCsv, ev.domain) else current.observedAdDomainsCsv
                val updatedTrackerCsv = if (isTracker) appendDomainCsv(current.observedTrackerDomainsCsv, ev.domain) else current.observedTrackerDomainsCsv

                appMap[pkg] = current.copy(
                    appName = ev.appName,
                    totalRequests = current.totalRequests + 1,
                    blockedRequests = current.blockedRequests + if (isBlocked) 1 else 0,
                    blockedAds = current.blockedAds + if (isAd) 1 else 0,
                    blockedTrackers = current.blockedTrackers + if (isTracker) 1 else 0,
                    observedAdDomainsCsv = updatedAdCsv,
                    observedTrackerDomainsCsv = updatedTrackerCsv,
                    lastSeenMs = ev.timestampMs
                )
            }
            appMap.values.forEach { statsDao.upsertAppTrafficStat(it) }

            if (events.first().timestampMs % 20L == 0L) {
                logDao.pruneOldLogs(5000)
            }
        } catch (_: Exception) {
        }
    }

    private fun appendDomainCsv(existingCsv: String, domain: String): String {
        if (existingCsv.isEmpty()) return domain
        val items = existingCsv.split(',').toMutableSet()
        if (items.size >= 25 || items.contains(domain)) return existingCsv
        items.add(domain)
        return items.joinToString(",")
    }

    suspend fun resetAllStats() {
        statsDao.clearDailyStats()
        statsDao.clearAppTrafficStats()
        logDao.clearAll()
    }
}
