package com.example

import android.content.Context
import com.example.apps.AppInventoryManager
import com.example.auth.AccountRepository
import com.example.blocklist.BlocklistRepository
import com.example.blocklist.BlocklistUpdateWorker
import com.example.blocklist.FilterEngine
import com.example.data.db.AdShieldDatabase
import com.example.data.prefs.SettingsRepository
import com.example.data.prefs.SettingsSnapshot
import com.example.diagnostics.DiagnosticRunner
import com.example.dns.DnsCache
import com.example.dns.DynamicIpBlockCache
import com.example.plan.BackendRepository
import com.example.plan.PlanRepository
import com.example.stats.ProtectionEventRecorder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AdShieldContainer(private val context: Context) {

    val database: AdShieldDatabase = AdShieldDatabase.getInstance(context)
    val settingsRepository: SettingsRepository = SettingsRepository(context)
    val accountRepository: AccountRepository = AccountRepository(context)
    val planRepository: PlanRepository = PlanRepository(context)
    val backend: BackendRepository = BackendRepository()
    val filterEngine: FilterEngine = FilterEngine()
    val dnsCache: DnsCache = DnsCache()
    val dynamicIpBlockCache: DynamicIpBlockCache = DynamicIpBlockCache()
    val eventRecorder: ProtectionEventRecorder = ProtectionEventRecorder(database)
    val blocklistRepository: BlocklistRepository = BlocklistRepository(context, database, filterEngine)
    val appInventoryManager: AppInventoryManager = AppInventoryManager(context)
    val diagnosticRunner: DiagnosticRunner = DiagnosticRunner(context, filterEngine)

    private val initMutex = Mutex()
    @Volatile
    private var initialized = false

    suspend fun ensureInitialized() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            val settings = settingsRepository.settingsFlow.first()
            applySettingsToEngine(settings)
            blocklistRepository.initializeDefaultsAndLoad()
            BlocklistUpdateWorker.schedule(context, settings.autoUpdateBlocklist)
            initialized = true
        }
    }

    fun applySettingsToEngine(settings: SettingsSnapshot) {
        filterEngine.blockDoHBypass = settings.blockDoHBypass
        filterEngine.enableAds = settings.categoryAdsEnabled
        filterEngine.enableTracking = settings.categoryTrackingEnabled
        filterEngine.enableAnalytics = settings.categoryAnalyticsEnabled
        filterEngine.enableMalware = settings.categoryMalwareEnabled
    }
}
