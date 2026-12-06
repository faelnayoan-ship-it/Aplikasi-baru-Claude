package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.BlocklistSourceCategory
import com.example.data.model.DomainCategory
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer

@Entity(tableName = "blocklist_sources")
data class BlocklistSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val category: BlocklistSourceCategory,
    val license: String,
    val attribution: String,
    val enabled: Boolean = true,
    val domainCount: Int = 0,
    val lastUpdatedEpochMs: Long = 0L,
    val lastError: String? = null,
    val isBuiltIn: Boolean = false
)

@Entity(
    tableName = "custom_rules",
    indices = [Index(value = ["domain", "isWhitelist"], unique = true)]
)
data class CustomRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val isWhitelist: Boolean,
    val category: DomainCategory = DomainCategory.CUSTOM,
    val note: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "protection_logs",
    indices = [Index(value = ["timestampMs"]), Index(value = ["domain"]), Index(value = ["packageName"])]
)
data class ProtectionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val domain: String,
    val packageName: String?,
    val appName: String,
    val action: FilterAction,
    val layer: FilterLayer,
    val category: DomainCategory,
    val responseDetail: String = "",
    val latencyMs: Long = 0L
)

@Entity(tableName = "app_traffic_stats")
data class AppTrafficStatEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val totalRequests: Long = 0L,
    val blockedRequests: Long = 0L,
    val blockedAds: Long = 0L,
    val blockedTrackers: Long = 0L,
    val observedAdDomainsCsv: String = "",
    val observedTrackerDomainsCsv: String = "",
    val lastSeenMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "daily_stats")
data class DailyStatEntity(
    @PrimaryKey val dateKey: String,
    val totalRequests: Long = 0L,
    val blockedRequests: Long = 0L,
    val allowedRequests: Long = 0L,
    val blockedAds: Long = 0L,
    val blockedTrackers: Long = 0L
)
