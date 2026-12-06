package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.FilterAction
import kotlinx.coroutines.flow.Flow

data class DomainBlockCount(
    val domain: String,
    val count: Long
)

data class TotalsSummary(
    val totalRequests: Long,
    val blockedRequests: Long,
    val allowedRequests: Long,
    val blockedAds: Long,
    val blockedTrackers: Long
)

@Dao
interface BlocklistSourceDao {
    @Query("SELECT * FROM blocklist_sources ORDER BY isBuiltIn DESC, name ASC")
    fun observeAll(): Flow<List<BlocklistSourceEntity>>

    @Query("SELECT * FROM blocklist_sources")
    suspend fun getAllOnce(): List<BlocklistSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(sources: List<BlocklistSourceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: BlocklistSourceEntity)

    @Query("UPDATE blocklist_sources SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM blocklist_sources WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomSource(id: String)
}

@Dao
interface CustomRuleDao {
    @Query("SELECT * FROM custom_rules WHERE isWhitelist = 1 ORDER BY createdAtMs DESC")
    fun observeWhitelist(): Flow<List<CustomRuleEntity>>

    @Query("SELECT * FROM custom_rules WHERE isWhitelist = 0 ORDER BY createdAtMs DESC")
    fun observeCustomBlocklist(): Flow<List<CustomRuleEntity>>

    @Query("SELECT * FROM custom_rules")
    suspend fun getAllOnce(): List<CustomRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: CustomRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<CustomRuleEntity>)

    @Query("DELETE FROM custom_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM custom_rules WHERE domain = :domain AND isWhitelist = :isWhitelist")
    suspend fun deleteByDomain(domain: String, isWhitelist: Boolean)

    @Query("DELETE FROM custom_rules WHERE isWhitelist = 0")
    suspend fun clearCustomBlocklist()
}

@Dao
interface ProtectionLogDao {
    @Query("SELECT * FROM protection_logs ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<ProtectionLogEntity>>

    @Query("SELECT domain, COUNT(*) AS count FROM protection_logs WHERE action = 'BLOCKED' GROUP BY domain ORDER BY count DESC LIMIT :limit")
    fun observeTopBlockedDomains(limit: Int = 15): Flow<List<DomainBlockCount>>

    @Insert
    suspend fun insertAll(logs: List<ProtectionLogEntity>)

    @Query("DELETE FROM protection_logs WHERE id NOT IN (SELECT id FROM protection_logs ORDER BY timestampMs DESC LIMIT :keepCount)")
    suspend fun pruneOldLogs(keepCount: Int = 5000)

    @Query("DELETE FROM protection_logs")
    suspend fun clearAll()
}

@Dao
interface StatsDao {
    @Query("SELECT * FROM daily_stats ORDER BY dateKey DESC LIMIT 14")
    fun observeRecentDailyStats(): Flow<List<DailyStatEntity>>

    @Query(
        """
        SELECT 
            COALESCE(SUM(totalRequests), 0) AS totalRequests,
            COALESCE(SUM(blockedRequests), 0) AS blockedRequests,
            COALESCE(SUM(allowedRequests), 0) AS allowedRequests,
            COALESCE(SUM(blockedAds), 0) AS blockedAds,
            COALESCE(SUM(blockedTrackers), 0) AS blockedTrackers
        FROM daily_stats
        """
    )
    fun observeTotals(): Flow<TotalsSummary>

    @Query("SELECT * FROM daily_stats WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyStat(dateKey: String): DailyStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyStat(stat: DailyStatEntity)

    @Query("DELETE FROM daily_stats")
    suspend fun clearDailyStats()

    @Query("SELECT * FROM app_traffic_stats ORDER BY blockedRequests DESC, totalRequests DESC")
    fun observeAppTrafficStats(): Flow<List<AppTrafficStatEntity>>

    @Query("SELECT * FROM app_traffic_stats WHERE packageName = :pkg LIMIT 1")
    suspend fun getAppTrafficStat(pkg: String): AppTrafficStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppTrafficStat(stat: AppTrafficStatEntity)

    @Query("DELETE FROM app_traffic_stats")
    suspend fun clearAppTrafficStats()
}
