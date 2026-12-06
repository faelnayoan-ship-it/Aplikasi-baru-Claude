package com.example.blocklist

import android.content.Context
import com.example.data.db.AdShieldDatabase
import com.example.data.db.BlocklistSourceEntity
import com.example.data.db.CustomRuleEntity
import com.example.data.model.BlocklistSourceCategory
import com.example.data.model.DomainCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class BlocklistRepository(
    private val context: Context,
    private val database: AdShieldDatabase,
    private val filterEngine: FilterEngine
) {
    private val sourceDao = database.blocklistSourceDao()
    private val ruleDao = database.customRuleDao()
    private val reloadMutex = Mutex()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _lastLoadError = MutableStateFlow<String?>(null)
    val lastLoadError: StateFlow<String?> = _lastLoadError.asStateFlow()

    val sourcesFlow: Flow<List<BlocklistSourceEntity>> = sourceDao.observeAll()
    val whitelistFlow: Flow<List<CustomRuleEntity>> = ruleDao.observeWhitelist()
    val customBlocklistFlow: Flow<List<CustomRuleEntity>> = ruleDao.observeCustomBlocklist()

    private val blocklistDir: File
        get() = File(context.filesDir, "blocklists").apply { mkdirs() }

    suspend fun initializeDefaultsAndLoad() = withContext(Dispatchers.IO) {
        seedDefaultSourcesIfNeeded()
        syncCustomRulesToEngine()
        rebuildCompiledBlockSet()
    }

    private suspend fun seedDefaultSourcesIfNeeded() {
        val existing = sourceDao.getAllOnce().associateBy { it.id }
        val defaults = defaultSources().map { def ->
            val prev = existing[def.id]
            if (prev != null) prev else def
        }
        sourceDao.upsertAll(defaults)
    }

    suspend fun syncCustomRulesToEngine() = withContext(Dispatchers.IO) {
        val allRules = ruleDao.getAllOnce()
        val whitelist = HashSet<String>()
        val customBlocks = HashMap<String, DomainCategory>()
        for (rule in allRules) {
            if (rule.isWhitelist) {
                whitelist.add(rule.domain)
            } else {
                customBlocks[rule.domain] = rule.category
            }
        }
        filterEngine.updateRules(whitelist, customBlocks)
    }

    suspend fun rebuildCompiledBlockSet(): Int = withContext(Dispatchers.IO) {
        reloadMutex.withLock {
            _isLoading.value = true
            try {
                val sources = sourceDao.getAllOnce()
                val builder = CompactDomainSet.Builder(expectedSize = 16384)
                val updatedSources = ArrayList<BlocklistSourceEntity>()

                for (src in sources) {
                    if (!src.enabled) {
                        updatedSources.add(src)
                        continue
                    }
                    if (src.isBuiltIn) {
                        val count = loadBuiltInAsset(builder)
                        updatedSources.add(
                            src.copy(
                                domainCount = count,
                                lastUpdatedEpochMs = if (src.lastUpdatedEpochMs == 0L) System.currentTimeMillis() else src.lastUpdatedEpochMs
                            )
                        )
                    } else {
                        val localFile = File(blocklistDir, "${src.id}.txt")
                        if (localFile.exists() && localFile.length() > 0L) {
                            val count = parseFileIntoBuilder(localFile, src.category, builder)
                            updatedSources.add(src.copy(domainCount = count))
                        } else {
                            updatedSources.add(src)
                        }
                    }
                }

                sourceDao.upsertAll(updatedSources)
                val compiled = builder.build()
                filterEngine.updateBlockSet(compiled)
                _lastLoadError.value = null
                compiled.size
            } catch (e: Exception) {
                _lastLoadError.value = e.message ?: "Failed to load blocklists"
                filterEngine.loadedRuleCount
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun loadBuiltInAsset(builder: CompactDomainSet.Builder): Int {
        var added = 0
        context.assets.open("default_blocklist.txt").use { input ->
            BufferedReader(InputStreamReader(input)).useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@forEach
                    val parts = line.split('|', limit = 2)
                    if (parts.size == 2) {
                        val srcCat = runCatching { BlocklistSourceCategory.valueOf(parts[0]) }
                            .getOrDefault(BlocklistSourceCategory.ADVERTISEMENT)
                        val validDomain = DomainValidator.normalizeAndValidate(parts[1]) ?: return@forEach
                        val domainCat = TrackerClassifier.classify(validDomain, srcCat)
                        if (builder.add(validDomain, domainCat)) {
                            added++
                        } else {
                            added++ // Count valid entry in this source even if deduplicated across sets
                        }
                    }
                }
            }
        }
        return added
    }

    private fun parseFileIntoBuilder(
        file: File,
        sourceCategory: BlocklistSourceCategory,
        builder: CompactDomainSet.Builder
    ): Int {
        var count = 0
        file.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                when (val rule = BlocklistParser.parseLine(line)) {
                    is BlocklistParser.ParsedRule.Block -> {
                        val cat = TrackerClassifier.classify(rule.domain, sourceCategory)
                        builder.add(rule.domain, cat)
                        count++
                    }
                    is BlocklistParser.ParsedRule.Allow, null -> Unit
                }
            }
        }
        return count
    }

    data class UpdateSummary(
        val updatedCount: Int,
        val failedCount: Int,
        val errors: List<String>
    )

    suspend fun updateAllEnabledRemoteSources(): UpdateSummary = withContext(Dispatchers.IO) {
        _isLoading.value = true
        var updated = 0
        var failed = 0
        val errors = ArrayList<String>()

        try {
            val sources = sourceDao.getAllOnce().filter { !it.isBuiltIn && it.enabled && it.url.isNotBlank() }
            for (src in sources) {
                val res = downloadAndVerifySource(src)
                if (res.isSuccess) {
                    updated++
                } else {
                    failed++
                    errors.add("${src.name}: ${res.exceptionOrNull()?.message ?: "Download failed"}")
                }
            }
            rebuildCompiledBlockSet()
        } finally {
            _isLoading.value = false
        }
        UpdateSummary(updated, failed, errors)
    }

    private suspend fun downloadAndVerifySource(source: BlocklistSourceEntity): Result<Int> {
        val targetFile = File(blocklistDir, "${source.id}.txt")
        val stagingFile = File(blocklistDir, "${source.id}.tmp")

        return try {
            val request = Request.Builder()
                .url(source.url)
                .header("User-Agent", "ADSHIELD-Android/1.0")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "HTTP ${response.code}"
                    sourceDao.upsert(source.copy(lastError = msg))
                    return Result.failure(IllegalStateException(msg))
                }
                val body = response.body ?: run {
                    val msg = "Empty response body"
                    sourceDao.upsert(source.copy(lastError = msg))
                    return Result.failure(IllegalStateException(msg))
                }

                // Stream to staging file and validate domain entries before swapping
                var validCount = 0
                stagingFile.bufferedWriter().use { writer ->
                    body.charStream().buffered().useLines { lines ->
                        lines.forEach { raw ->
                            when (val parsed = BlocklistParser.parseLine(raw)) {
                                is BlocklistParser.ParsedRule.Block -> {
                                    writer.write(parsed.domain)
                                    writer.newLine()
                                    validCount++
                                }
                                else -> Unit
                            }
                        }
                    }
                }

                // Integrity check: rollback if file is corrupt/empty (< 20 valid domains)
                if (validCount < 20) {
                    stagingFile.delete()
                    val msg = "Verification failed ($validCount valid domains); rolled back"
                    sourceDao.upsert(source.copy(lastError = msg))
                    return Result.failure(IllegalStateException(msg))
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!stagingFile.renameTo(targetFile)) {
                    stagingFile.copyTo(targetFile, overwrite = true)
                    stagingFile.delete()
                }

                sourceDao.upsert(
                    source.copy(
                        domainCount = validCount,
                        lastUpdatedEpochMs = System.currentTimeMillis(),
                        lastError = null
                    )
                )
                Result.success(validCount)
            }
        } catch (e: Exception) {
            stagingFile.delete()
            val msg = e.message ?: "Network error"
            sourceDao.upsert(source.copy(lastError = msg))
            Result.failure(e)
        }
    }

    suspend fun setSourceEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        sourceDao.setEnabled(id, enabled)
        rebuildCompiledBlockSet()
    }

    suspend fun addWhitelistDomain(rawDomain: String, note: String = ""): Result<String> = withContext(Dispatchers.IO) {
        val valid = DomainValidator.normalizeAndValidate(rawDomain)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid domain format"))
        ruleDao.insert(
            CustomRuleEntity(
                domain = valid,
                isWhitelist = true,
                category = DomainCategory.NORMAL,
                note = note
            )
        )
        syncCustomRulesToEngine()
        Result.success(valid)
    }

    suspend fun removeWhitelistDomain(id: Long) = withContext(Dispatchers.IO) {
        ruleDao.deleteById(id)
        syncCustomRulesToEngine()
    }

    suspend fun addCustomBlockDomain(
        rawDomain: String,
        category: DomainCategory = DomainCategory.CUSTOM
    ): Result<String> = withContext(Dispatchers.IO) {
        val valid = DomainValidator.normalizeAndValidate(rawDomain)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid domain format"))
        ruleDao.insert(
            CustomRuleEntity(
                domain = valid,
                isWhitelist = false,
                category = category
            )
        )
        syncCustomRulesToEngine()
        Result.success(valid)
    }

    suspend fun importCustomBlocklistText(rawText: String): Int = withContext(Dispatchers.IO) {
        val rules = ArrayList<CustomRuleEntity>()
        val seen = HashSet<String>()
        rawText.lineSequence().forEach { line ->
            val parsed = BlocklistParser.parseLine(line)
            if (parsed is BlocklistParser.ParsedRule.Block && seen.add(parsed.domain)) {
                rules.add(
                    CustomRuleEntity(
                        domain = parsed.domain,
                        isWhitelist = false,
                        category = DomainCategory.CUSTOM
                    )
                )
            }
        }
        if (rules.isNotEmpty()) {
            ruleDao.insertAll(rules)
            syncCustomRulesToEngine()
        }
        rules.size
    }

    suspend fun removeCustomBlockDomain(id: Long) = withContext(Dispatchers.IO) {
        ruleDao.deleteById(id)
        syncCustomRulesToEngine()
    }

    suspend fun clearCustomBlocklist() = withContext(Dispatchers.IO) {
        ruleDao.clearCustomBlocklist()
        syncCustomRulesToEngine()
    }

    companion object {
        fun defaultSources(): List<BlocklistSourceEntity> = listOf(
            BlocklistSourceEntity(
                id = "builtin_starter",
                name = "ADSHIELD Built-in Offline Filter",
                url = "",
                category = BlocklistSourceCategory.ADVERTISEMENT,
                license = "Curated Open Filter Rules (MIT / Apache-2.0)",
                attribution = "ADSHIELD Offline Starter List (works without internet)",
                enabled = true,
                isBuiltIn = true
            ),
            BlocklistSourceEntity(
                id = "adguard_dns",
                name = "AdGuard DNS Filter",
                url = "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
                category = BlocklistSourceCategory.ADVERTISEMENT,
                license = "GPL-3.0 / CC-BY-SA-4.0",
                attribution = "AdGuard Team (AdGuardSDNSFilter)",
                enabled = true,
                isBuiltIn = false
            ),
            BlocklistSourceEntity(
                id = "stevenblack_hosts",
                name = "StevenBlack Unified Hosts",
                url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
                category = BlocklistSourceCategory.ADVERTISEMENT,
                license = "MIT License",
                attribution = "StevenBlack / hosts contributors",
                enabled = false,
                isBuiltIn = false
            ),
            BlocklistSourceEntity(
                id = "oisd_small",
                name = "OISD Blocklist (Small)",
                url = "https://small.oisd.nl/domainswild",
                category = BlocklistSourceCategory.TRACKING,
                license = "MIT / OISD Attribution",
                attribution = "sjhgvr / OISD.nl",
                enabled = true,
                isBuiltIn = false
            ),
            BlocklistSourceEntity(
                id = "easyprivacy_firebog",
                name = "EasyPrivacy (Domain List)",
                url = "https://v.firebog.net/hosts/Easyprivacy.txt",
                category = BlocklistSourceCategory.ANALYTICS,
                license = "GPL-3.0 / CC-BY-SA-3.0",
                attribution = "EasyList / EasyPrivacy Authors via Firebog",
                enabled = true,
                isBuiltIn = false
            ),
            BlocklistSourceEntity(
                id = "urlhaus_malware",
                name = "URLhaus Malware Hosts",
                url = "https://urlhaus.abuse.ch/downloads/hostfile/",
                category = BlocklistSourceCategory.MALWARE,
                license = "CC0 1.0 Universal",
                attribution = "abuse.ch URLhaus Project",
                enabled = true,
                isBuiltIn = false
            )
        )
    }
}
