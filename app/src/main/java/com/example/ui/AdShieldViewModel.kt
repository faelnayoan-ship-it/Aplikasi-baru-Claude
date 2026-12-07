package com.example.ui

import android.app.Application
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AdShieldApplication
import com.example.apps.InstalledAppInfo
import com.example.auth.AuthError
import com.example.auth.AuthState
import com.example.auth.GoogleSignInHelper
import com.example.blocklist.BlocklistRepository
import com.example.blocklist.BlocklistUpdateWorker
import com.example.blocklist.DomainValidator
import com.example.data.db.AppTrafficStatEntity
import com.example.data.db.BlocklistSourceEntity
import com.example.data.db.CustomRuleEntity
import com.example.data.db.DailyStatEntity
import com.example.data.db.DomainBlockCount
import com.example.data.db.ProtectionLogEntity
import com.example.data.db.TotalsSummary
import com.example.data.model.AppLanguage
import com.example.data.model.AppRoutingMode
import com.example.data.model.BlockResponseMode
import com.example.data.model.DnsMode
import com.example.data.model.ProtectionStatus
import com.example.data.prefs.SettingsSnapshot
import com.example.plan.AppConfig
import com.example.plan.GateResult
import com.example.plan.PlanUiState
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import com.example.diagnostics.CheckOutcome
import com.example.diagnostics.DiagnosticCheckItem
import com.example.ui.strings.AppStringsProvider
import com.example.vpn.AdShieldVpnService
import com.example.vpn.VpnRuntimeState
import com.example.vpn.VpnStateHolder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A one-off message; [en] is an English source string translated by the UI in the current language. */
data class UiMessage(val en: String, val args: List<Any?> = emptyList())

class AdShieldViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AdShieldApplication
    private val container = app.container
    private val settingsRepo = container.settingsRepository
    private val accountRepo = container.accountRepository
    private val planRepo = container.planRepository
    private val firebaseAuth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val blocklistRepo = container.blocklistRepository
    private val statsDao = container.database.statsDao()
    private val logDao = container.database.protectionLogDao()

    val settings: StateFlow<SettingsSnapshot> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsSnapshot())

    val authState: StateFlow<AuthState> = accountRepo.authFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AuthState())

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    val planState: StateFlow<PlanUiState> = planRepo.state

    val backend get() = container.backend

    private val _appConfig = MutableStateFlow(AppConfig())
    val appConfig: StateFlow<AppConfig> = _appConfig.asStateFlow()

    fun refreshAppConfig() {
        viewModelScope.launch { runCatching { _appConfig.value = container.backend.loadAppConfig() } }
    }

    fun applyDns(primary: String, secondary: String) {
        viewModelScope.launch {
            settingsRepo.setDnsSettings(DnsMode.CUSTOM, primary, secondary, settings.value.dnsTimeoutMs)
            container.dnsCache.clear()
            refreshPrivateDnsOnly()
        }
    }

    fun setDnsAutomatic() {
        viewModelScope.launch {
            val s = settings.value
            settingsRepo.setDnsSettings(DnsMode.AUTOMATIC, s.customPrimaryDns, s.customSecondaryDns, s.dnsTimeoutMs)
            container.dnsCache.clear()
            refreshPrivateDnsOnly()
        }
    }

    private val _authBusy = MutableStateFlow(false)
    /** True while a sign-in / sign-up request is running; the UI shows progress and ignores extra taps. */
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _googleRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emitted when switching to a Google account needs the Google account picker. */
    val googleRequests: SharedFlow<Unit> = _googleRequests.asSharedFlow()

    private val _signInRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emitted when protection needs a signed-in account; the UI opens the sign-in screen. */
    val signInRequests: SharedFlow<Unit> = _signInRequests.asSharedFlow()

    private val str get() = AppStringsProvider.get(settings.value.language)

    val vpnState: StateFlow<VpnRuntimeState> = combine(
        VpnStateHolder.state,
        blocklistRepo.isLoading
    ) { vpn, updating ->
        if (updating && vpn.status == ProtectionStatus.OFF) {
            vpn.copy(status = ProtectionStatus.UPDATING_BLOCKLIST)
        } else {
            vpn
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VpnRuntimeState())

    val totals: StateFlow<TotalsSummary> = statsDao.observeTotals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TotalsSummary(0, 0, 0, 0, 0))

    val recentLogs: StateFlow<List<ProtectionLogEntity>> = logDao.observeRecent(500)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val topBlockedDomains: StateFlow<List<DomainBlockCount>> = logDao.observeTopBlockedDomains(15)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dailyStats: StateFlow<List<DailyStatEntity>> = statsDao.observeRecentDailyStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val appTrafficStats: StateFlow<List<AppTrafficStatEntity>> = statsDao.observeAppTrafficStats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val blocklistSources: StateFlow<List<BlocklistSourceEntity>> = blocklistRepo.sourcesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val whitelistRules: StateFlow<List<CustomRuleEntity>> = blocklistRepo.whitelistFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customBlockRules: StateFlow<List<CustomRuleEntity>> = blocklistRepo.customBlocklistFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isScanningApps = MutableStateFlow(false)
    val isScanningApps: StateFlow<Boolean> = _isScanningApps.asStateFlow()

    private val _diagnosticChecks = MutableStateFlow<List<DiagnosticCheckItem>>(initialNotRunDiagnostics())
    val diagnosticChecks: StateFlow<List<DiagnosticCheckItem>> = _diagnosticChecks.asStateFlow()

    private val _isRunningDiagnostics = MutableStateFlow(false)
    val isRunningDiagnostics: StateFlow<Boolean> = _isRunningDiagnostics.asStateFlow()

    private val _dnsTestResult = MutableStateFlow<String?>(null)
    val dnsTestResult: StateFlow<String?> = _dnsTestResult.asStateFlow()

    private val _blocklistUpdateMessage = MutableStateFlow<String?>(null)
    val blocklistUpdateMessage: StateFlow<String?> = _blocklistUpdateMessage.asStateFlow()

    private val _uptimeSeconds = MutableStateFlow(0L)
    val uptimeSeconds: StateFlow<Long> = _uptimeSeconds.asStateFlow()

    val loadedRuleCount: Int
        get() = container.filterEngine.loadedRuleCount

    init {
        viewModelScope.launch { planRepo.events.collect { _messages.tryEmit(UiMessage(it)) } }
        viewModelScope.launch {
            var last = false
            planRepo.state.collect { st -> if (st.signedIn && !last) refreshAppConfig(); last = st.signedIn }
        }
        viewModelScope.launch {
            container.ensureInitialized()
            refreshPrivateDnsOnly()
            scanAppsOnce()
        }
        viewModelScope.launch {
            while (true) {
                val since = VpnStateHolder.state.value.activeSinceMs
                val st = VpnStateHolder.state.value.status
                _uptimeSeconds.value = if (since != null && st == ProtectionStatus.ON) {
                    ((System.currentTimeMillis() - since) / 1000L).coerceAtLeast(0L)
                } else {
                    0L
                }
                delay(1000L)
            }
        }
    }

    fun refreshPrivateDnsOnly() {
        val (priv, host) = container.diagnosticRunner.checkPrivateDnsStatus()
        val upstream = container.diagnosticRunner.resolveConfiguredUpstream(settings.value)
        VpnStateHolder.updateNetworkInfo(
            upstreamDns = upstream,
            privateDnsStatus = priv,
            privateDnsHost = host,
            ipv6Blocked = settings.value.blockIpv6
        )
    }

    fun startProtection() {
        if (VpnService.prepare(app) != null) {
            VpnStateHolder.setStatus(ProtectionStatus.PERMISSION_REQUIRED)
            return
        }
        viewModelScope.launch {
            when (val gate = planRepo.authorize()) {
                is GateResult.Allowed -> AdShieldVpnService.start(app)
                is GateResult.NotSignedIn -> {
                    _messages.tryEmit(UiMessage(planRepo.messageFor(gate)))
                    _signInRequests.tryEmit(Unit)
                }
                is GateResult.Cooldown -> _messages.tryEmit(
                    UiMessage("FREE time used. Next free session in {0}.", listOf(formatWait(gate.waitMs)))
                )
                else -> _messages.tryEmit(UiMessage(planRepo.messageFor(gate)))
            }
        }
    }

    private fun formatWait(ms: Long): String {
        val totalMin = (ms + 59_999L) / 60_000L
        return "${totalMin / 60}h ${totalMin % 60}m"
    }

    fun stopProtection() {
        AdShieldVpnService.stop(app)
    }

    fun scanAppsOnce() {
        if (_isScanningApps.value) return
        viewModelScope.launch {
            _isScanningApps.value = true
            try {
                val statsMap = statsDao.observeAppTrafficStats().first().associateBy { it.packageName }
                _installedApps.value = container.appInventoryManager.scanInstalledApps(statsMap)
            } finally {
                _isScanningApps.value = false
            }
        }
    }

    fun setAppRoutingMode(mode: AppRoutingMode) {
        viewModelScope.launch {
            settingsRepo.setAppRoutingMode(mode)
        }
    }

    fun toggleAppSelected(pkg: String, checked: Boolean) {
        viewModelScope.launch {
            val cur = settings.value
            if (cur.appRoutingMode == AppRoutingMode.EXCLUDE_SELECTED) {
                // Checkbox = "Protected". Unchecked => excluded.
                val next = cur.excludedPackages.toMutableSet()
                if (checked) next.remove(pkg) else next.add(pkg)
                settingsRepo.setExcludedPackages(next)
            } else {
                val next = cur.includedPackages.toMutableSet()
                if (checked) next.add(pkg) else next.remove(pkg)
                settingsRepo.setIncludedPackages(next)
            }
        }
    }

    fun selectAllApps() {
        viewModelScope.launch {
            val cur = settings.value
            val allPkgs = _installedApps.value.map { it.packageName }.toSet()
            if (cur.appRoutingMode == AppRoutingMode.EXCLUDE_SELECTED) {
                settingsRepo.setExcludedPackages(emptySet())
            } else {
                settingsRepo.setIncludedPackages(allPkgs)
            }
        }
    }

    fun deselectAllApps() {
        viewModelScope.launch {
            val cur = settings.value
            val allPkgs = _installedApps.value.map { it.packageName }.toSet()
            if (cur.appRoutingMode == AppRoutingMode.EXCLUDE_SELECTED) {
                settingsRepo.setExcludedPackages(allPkgs)
            } else {
                settingsRepo.setIncludedPackages(emptySet())
            }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { settingsRepo.setLanguage(language) }
    }

    fun setTheme(themeId: String) {
        viewModelScope.launch { settingsRepo.setTheme(themeId) }
    }

    // ------------------------------------------------------------------ accounts

    private fun mapFirebaseError(e: Exception): AuthError = when (e) {
        is FirebaseAuthWeakPasswordException -> AuthError.WEAK_PASSWORD
        is FirebaseAuthUserCollisionException -> AuthError.EMAIL_TAKEN
        is FirebaseAuthInvalidCredentialsException -> AuthError.WRONG_CREDENTIALS
        is FirebaseAuthInvalidUserException -> AuthError.WRONG_CREDENTIALS
        is FirebaseNetworkException -> AuthError.NETWORK
        else -> AuthError.GENERIC
    }

    fun register(name: String, email: String, password: String, confirm: String, onError: (AuthError) -> Unit) {
        if (_authBusy.value) return
        viewModelScope.launch {
            val cleanName = name.trim()
            val cleanEmail = com.example.auth.AccountRepository.normalizeEmail(email)
            val invalid = when {
                cleanName.isEmpty() -> AuthError.NAME_REQUIRED
                !com.example.auth.AccountRepository.isValidEmail(cleanEmail) -> AuthError.INVALID_EMAIL
                password.length < com.example.auth.AccountRepository.MIN_PASSWORD -> AuthError.WEAK_PASSWORD
                password != confirm -> AuthError.PASSWORD_MISMATCH
                else -> null
            }
            if (invalid != null) { onError(invalid); return@launch }
            _authBusy.value = true
            try {
                withTimeout(30_000) {
                    val user = firebaseAuth.createUserWithEmailAndPassword(cleanEmail, password).await().user
                        ?: throw IllegalStateException("No user")
                    runCatching {
                        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(cleanName).build()).await()
                    }
                    accountRepo.upsertFirebaseAccount(user.uid, cleanName, cleanEmail, null, false)
                    _messages.tryEmit(UiMessage("Account created. Welcome!"))
                    viewModelScope.launch { planRepo.onSignedIn() } // profile document is created in the background
                }
            } catch (e: TimeoutCancellationException) {
                onError(AuthError.NETWORK)
            } catch (e: Exception) {
                onError(mapFirebaseError(e))
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun login(email: String, password: String, onError: (AuthError) -> Unit) {
        if (_authBusy.value) return
        viewModelScope.launch {
            val cleanEmail = com.example.auth.AccountRepository.normalizeEmail(email)
            if (!com.example.auth.AccountRepository.isValidEmail(cleanEmail)) { onError(AuthError.INVALID_EMAIL); return@launch }
            if (password.isEmpty()) { onError(AuthError.WRONG_CREDENTIALS); return@launch }
            _authBusy.value = true
            try {
                withTimeout(30_000) {
                    val user = firebaseAuth.signInWithEmailAndPassword(cleanEmail, password).await().user
                        ?: throw IllegalStateException("No user")
                    val name = user.displayName ?: cleanEmail.substringBefore('@')
                    accountRepo.upsertFirebaseAccount(user.uid, name, cleanEmail, null, false)
                    _messages.tryEmit(UiMessage("Signed in as {0}", listOf(cleanEmail)))
                    viewModelScope.launch { planRepo.onSignedIn() }
                }
            } catch (e: TimeoutCancellationException) {
                onError(AuthError.NETWORK)
            } catch (e: Exception) {
                onError(mapFirebaseError(e))
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun switchAccount(id: String, password: String?, onError: (AuthError) -> Unit) {
        viewModelScope.launch {
            val target = authState.value.accounts.firstOrNull { it.id == id }
            if (target == null) { onError(AuthError.WRONG_CREDENTIALS); return@launch }
            when {
                target.provider == com.example.auth.AccountRepository.PROVIDER_FIREBASE -> {
                    if (password == null) { onError(AuthError.WRONG_CREDENTIALS); return@launch }
                    try {
                        firebaseAuth.signInWithEmailAndPassword(target.email, password).await()
                        accountRepo.makeCurrent(id)
                        planRepo.onSignedIn()
                        _messages.tryEmit(UiMessage("Signed in as {0}", listOf(target.name)))
                    } catch (e: Exception) {
                        onError(mapFirebaseError(e))
                    }
                }
                target.isGoogle -> {
                    if (firebaseAuth.currentUser?.email.equals(target.email, ignoreCase = true)) {
                        accountRepo.makeCurrent(id)
                        _messages.tryEmit(UiMessage("Signed in as {0}", listOf(target.name)))
                    } else {
                        _googleRequests.tryEmit(Unit)
                    }
                }
                else -> {
                    val error = accountRepo.switchTo(id, password)
                    if (error != null) onError(error)
                    else _messages.tryEmit(UiMessage("Signed in as {0}", listOf(target.name)))
                }
            }
        }
    }

    /** Runs the whole Google flow (account picker, then Firebase) with one busy flag and a timeout. */
    fun googleSignIn(pick: suspend () -> GoogleSignInHelper.Outcome) {
        if (_authBusy.value) return
        viewModelScope.launch {
            _authBusy.value = true
            try {
                val outcome = withTimeout(90_000) { pick() }
                handleGoogle(outcome)
            } catch (e: TimeoutCancellationException) {
                _messages.tryEmit(UiMessage("Google sign-in failed: {0}", listOf("timeout")))
            } catch (e: Exception) {
                _messages.tryEmit(UiMessage("Google sign-in failed: {0}", listOf(e.message ?: "error")))
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun onGoogleResult(outcome: GoogleSignInHelper.Outcome) {
        if (_authBusy.value) return
        viewModelScope.launch {
            _authBusy.value = true
            try { handleGoogle(outcome) } finally { _authBusy.value = false }
        }
    }

    private suspend fun handleGoogle(outcome: GoogleSignInHelper.Outcome) {
        when (outcome) {
            is GoogleSignInHelper.Outcome.Success -> {
                val token = outcome.idToken
                if (token == null) {
                    _messages.tryEmit(UiMessage("Google sign-in failed: {0}", listOf("no token")))
                    return
                }
                try {
                    val user = withTimeout(30_000) {
                        firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await().user
                    } ?: throw IllegalStateException("No user")
                    val acc = accountRepo.upsertFirebaseAccount(user.uid, outcome.name, outcome.email, outcome.photoUrl, true)
                    _messages.tryEmit(UiMessage("Signed in as {0}", listOf(acc.name)))
                    viewModelScope.launch { planRepo.onSignedIn() }
                } catch (e: Exception) {
                    _messages.tryEmit(UiMessage("Google sign-in failed: {0}", listOf(e.message ?: "error")))
                }
            }
            GoogleSignInHelper.Outcome.NotConfigured ->
                _messages.tryEmit(UiMessage("Google Sign-In is not configured yet. Set GOOGLE_WEB_CLIENT_ID (see README)."))
            GoogleSignInHelper.Outcome.Cancelled ->
                _messages.tryEmit(UiMessage("Google sign-in was cancelled"))
            is GoogleSignInHelper.Outcome.Failure ->
                _messages.tryEmit(UiMessage("Google sign-in failed: {0}", listOf(outcome.message)))
        }
    }

    fun logout() {
        viewModelScope.launch {
            AdShieldVpnService.stop(app)
            runCatching { firebaseAuth.signOut() }
            planRepo.clearAnchor()
            accountRepo.logout()
            _messages.tryEmit(UiMessage("You have been signed out"))
        }
    }

    fun continueAsGuest() {
        viewModelScope.launch { accountRepo.continueAsGuest() }
    }

    fun deleteAccount(id: String) {
        viewModelScope.launch {
            accountRepo.delete(id)
            _messages.tryEmit(UiMessage("Account deleted"))
        }
    }

    fun setCategoryEnabled(ads: Boolean? = null, tracking: Boolean? = null, analytics: Boolean? = null, malware: Boolean? = null) {
        viewModelScope.launch {
            settingsRepo.setCategoryEnabled(ads, tracking, analytics, malware)
            val updated = settingsRepo.settingsFlow.first()
            container.applySettingsToEngine(updated)
            container.dnsCache.clear()
        }
    }

    fun setSourceEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            blocklistRepo.setSourceEnabled(id, enabled)
            container.dnsCache.clear()
        }
    }

    fun setAutoUpdateBlocklist(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAutoUpdateBlocklist(enabled)
            BlocklistUpdateWorker.schedule(app, enabled)
        }
    }

    fun updateBlocklistsNow() {
        viewModelScope.launch {
            _blocklistUpdateMessage.value = null
            val summary: BlocklistRepository.UpdateSummary = blocklistRepo.updateAllEnabledRemoteSources()
            container.dnsCache.clear()
            _blocklistUpdateMessage.value = if (summary.failedCount == 0) {
                str.t("Updated {0} source(s) ({1} active rules)", summary.updatedCount, container.filterEngine.loadedRuleCount)
            } else {
                str.t("Updated {0}, failed {1}: {2}", summary.updatedCount, summary.failedCount, summary.errors.firstOrNull().orEmpty())
            }
        }
    }

    fun addWhitelistDomain(domain: String, note: String = "", onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val res = blocklistRepo.addWhitelistDomain(domain, note)
            container.dnsCache.clear()
            if (res.isSuccess) {
                onResult(true, res.getOrThrow())
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: str.t("Invalid domain"))
            }
        }
    }

    fun removeWhitelistDomain(id: Long) {
        viewModelScope.launch {
            blocklistRepo.removeWhitelistDomain(id)
            container.dnsCache.clear()
        }
    }

    fun addCustomBlockDomain(domain: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val res = blocklistRepo.addCustomBlockDomain(domain)
            container.dnsCache.clear()
            if (res.isSuccess) {
                onResult(true, res.getOrThrow())
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: str.t("Invalid domain"))
            }
        }
    }

    fun importCustomBlocklist(rawText: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val count = blocklistRepo.importCustomBlocklistText(rawText)
            container.dnsCache.clear()
            onDone(count)
        }
    }

    fun removeCustomBlockDomain(id: Long) {
        viewModelScope.launch {
            blocklistRepo.removeCustomBlockDomain(id)
            container.dnsCache.clear()
        }
    }

    fun clearCustomBlocklist() {
        viewModelScope.launch {
            blocklistRepo.clearCustomBlocklist()
            container.dnsCache.clear()
        }
    }

    fun saveDnsAndLayerSettings(
        mode: DnsMode,
        primary: String,
        secondary: String,
        timeoutMs: Int,
        responseMode: BlockResponseMode,
        blockIpv6: Boolean,
        blockDoH: Boolean,
        blockQuic: Boolean,
        cnameUncloaking: Boolean,
        dynamicIpBlocking: Boolean,
        sniInspection: Boolean,
        onError: (String) -> Unit
    ) {
        if (mode == DnsMode.CUSTOM && !DomainValidator.isValidIpAddress(primary)) {
            onError(str.t("Invalid Primary DNS IP address"))
            return
        }
        if (mode == DnsMode.CUSTOM && secondary.isNotBlank() && !DomainValidator.isValidIpAddress(secondary)) {
            onError(str.t("Invalid Secondary DNS IP address"))
            return
        }
        viewModelScope.launch {
            settingsRepo.setDnsSettings(mode, primary, secondary, timeoutMs)
            settingsRepo.setBlockResponseMode(responseMode)
            settingsRepo.setBlockIpv6(blockIpv6)
            settingsRepo.setBlockDoHBypass(blockDoH)
            settingsRepo.setBlockQuic(blockQuic)
            settingsRepo.setCnameUncloaking(cnameUncloaking)
            settingsRepo.setDynamicIpBlocking(dynamicIpBlocking)
            settingsRepo.setSniInspection(sniInspection)
            container.dnsCache.clear()
            refreshPrivateDnsOnly()
        }
    }

    fun testDnsConnection(mode: DnsMode, primary: String, secondary: String, timeoutMs: Int) {
        viewModelScope.launch {
            _dnsTestResult.value = str.t("Testing...")
            val servers = if (mode == DnsMode.CUSTOM) {
                listOf(primary, secondary).map { it.trim() }.filter { it.isNotEmpty() }
            } else {
                container.diagnosticRunner.resolveConfiguredUpstream(settings.value)
            }
            val res = container.diagnosticRunner.testDnsConnection(servers, timeoutMs)
            _dnsTestResult.value = res.fold(
                onSuccess = { "PASS: $it" },
                onFailure = { "FAIL: ${it.message}" }
            )
        }
    }

    fun runDiagnostics() {
        if (_isRunningDiagnostics.value) return
        viewModelScope.launch {
            _isRunningDiagnostics.value = true
            try {
                _diagnosticChecks.value = container.diagnosticRunner.runFullDiagnostics(settings.value)
                refreshPrivateDnsOnly()
            } finally {
                _isRunningDiagnostics.value = false
            }
        }
    }

    fun resetAllStats() {
        viewModelScope.launch {
            container.eventRecorder.resetAllStats()
            scanAppsOnce()
        }
    }

    private fun initialNotRunDiagnostics(): List<DiagnosticCheckItem> = listOf(
        DiagnosticCheckItem("vpn_status", "VpnService Tunnel Status", "Status Tunnel VpnService", CheckOutcome.NOT_RUN, "Not run yet"),
        DiagnosticCheckItem("blocklist_loaded", "Blocklist Engine & Memory Set", "Status Blocklist & Engine", CheckOutcome.NOT_RUN, "Not run yet"),
        DiagnosticCheckItem("ad_domain_block", "Test Ad Domain Filter (doubleclick.net)", "Uji Filter Domain Iklan (doubleclick.net)", CheckOutcome.NOT_RUN, "Not run yet"),
        DiagnosticCheckItem("normal_domain_upstream", "Normal Domain & Upstream DNS (example.com)", "Domain Normal & Upstream DNS (example.com)", CheckOutcome.NOT_RUN, "Not run yet"),
        DiagnosticCheckItem("private_dns", "Android Private DNS Bypass Check", "Cek Bypass Private DNS Android", CheckOutcome.NOT_RUN, "Not run yet"),
        DiagnosticCheckItem("hardcoded_dns", "Hardcoded DNS (8.8.8.8:53) Interception", "Intersepsi DNS Hardcoded (8.8.8.8:53)", CheckOutcome.NOT_RUN, "Not run yet"),
        DiagnosticCheckItem("ipv6_leak", "IPv6 Leak Protection", "Proteksi Kebocoran IPv6", CheckOutcome.NOT_RUN, "Not run yet"),
        DiagnosticCheckItem("app_routing", "App Routing Configuration", "Konfigurasi Routing Aplikasi", CheckOutcome.NOT_RUN, "Not run yet")
    )
}
