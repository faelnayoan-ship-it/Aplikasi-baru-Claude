package com.example.plan

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

enum class PlanType { FREE, PRO }

/** What the UI shows. Times marked "Elapsed" are SystemClock.elapsedRealtime() values (immune to clock changes). */
data class PlanUiState(
    val signedIn: Boolean = false,
    val plan: PlanType = PlanType.FREE,
    val proUntilMs: Long? = null,
    val proStartMs: Long? = null,
    /** OWNER, ADMIN, FINANCE or null (normal user). */
    val role: String? = null,
    val limitElapsedMs: Long? = null,
    val nextFreeElapsedMs: Long? = null
)

sealed class GateResult {
    data class Allowed(val plan: PlanType, val limitElapsedMs: Long, val nextFreeElapsedMs: Long?) : GateResult()
    object NotSignedIn : GateResult()
    object Offline : GateResult()
    object Suspended : GateResult()
    data class Cooldown(val waitMs: Long) : GateResult()
    data class Failed(val message: String) : GateResult()
}

/**
 * FREE / PRO plan + FREE quota, enforced with the Firestore server clock.
 *
 * - FREE: 1 hour of protection, then 5 hours wait (a new window can only start 6h after the previous start;
 *   the Firestore security rules refuse anything earlier, so reinstalling / new device / changing the phone
 *   clock cannot create extra quota for the same account).
 * - PRO: unlimited while users/{uid}.proUntil (written only by the Owner / backend) is in the future.
 * - If the server cannot be reached no NEW quota is granted. A session already granted keeps running until its
 *   limit, measured with elapsedRealtime (not the wall clock).
 */
class PlanRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("adshield_plan", Context.MODE_PRIVATE)
    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    private val _state = MutableStateFlow(PlanUiState())
    val state: StateFlow<PlanUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** English source messages for the UI. */
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var profileListener: ListenerRegistration? = null
    private var staffListener: ListenerRegistration? = null
    private var listenedUid: String? = null

    init {
        runCatching {
            auth.addAuthStateListener { fa -> onAuthChanged(fa.currentUser) }
        }
    }

    private fun onAuthChanged(user: FirebaseUser?) {
        profileListener?.remove()
        profileListener = null
        staffListener?.remove()
        staffListener = null
        listenedUid = null
        if (user == null) {
            clearAnchor()
            _state.value = PlanUiState(signedIn = false)
            return
        }
        _state.value = _state.value.copy(signedIn = true, role = if (isOwnerAccount(user)) "OWNER" else null)
        listenedUid = user.uid
        if (!isOwnerAccount(user)) {
            staffListener = db.collection("staff").document(user.uid).addSnapshotListener { snap, _ ->
                val r = snap?.getString("role")?.takeIf { snap.exists() }
                _state.value = _state.value.copy(role = r)
            }
        }
        profileListener = db.collection("users").document(user.uid).addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) return@addSnapshotListener
            val planName = snap.getString("plan")
            val until = snap.getTimestamp("proUntil")?.toDate()?.time
            val started = snap.getTimestamp("proStart")?.toDate()?.time
            // Display only: the real decision is made by authorize() with the server clock.
            val isPro = planName == "PRO" && until != null && until > System.currentTimeMillis()
            _state.value = _state.value.copy(
                plan = if (isPro) PlanType.PRO else PlanType.FREE,
                proUntilMs = if (isPro) until else null,
                proStartMs = if (isPro) started else null
            )
        }
    }

    /** Stable per-device id (hashed ANDROID_ID + package) used for the per-device FREE quota. */
    private fun deviceId(): String {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty() + "|" + context.packageName
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun isOwnerAccount(user: FirebaseUser): Boolean =
        user.isEmailVerified && user.email.equals(BackendRepository.OWNER_EMAIL, ignoreCase = true)

    /** Call right after a successful Firebase sign-in: creates the profile document (always FREE). */
    suspend fun onSignedIn() {
        val user = auth.currentUser ?: return
        runCatching { withTimeout(15_000) { ensureUserDoc(user) } }
    }

    private suspend fun ensureUserDoc(user: FirebaseUser) {
        val ref = db.collection("users").document(user.uid)
        val snap = ref.get(Source.SERVER).await()
        if (!snap.exists()) {
            val email = user.email.orEmpty()
            ref.set(
                mapOf(
                    "email" to email,
                    "name" to (user.displayName ?: email.substringBefore('@')),
                    "plan" to "FREE",
                    "status" to "ACTIVE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastSeen" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    /** Server "now" in epoch millis, obtained by letting the server stamp a document. */
    private suspend fun serverNowMs(uid: String): Long {
        val ref = db.collection("users").document(uid)
        ref.set(mapOf("lastSeen" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
        val snap = ref.get(Source.SERVER).await()
        return snap.getTimestamp("lastSeen")?.toDate()?.time
            ?: throw IllegalStateException("No server time")
    }

    private fun anchorPayload(uid: String, boot: Int, limit: Long, next: Long, plan: String) = "$uid|$boot|$limit|$next|$plan"

    fun cachedAllowed(): GateResult.Allowed? {
        val user = auth.currentUser ?: return null
        val uid = prefs.getString("uid", null) ?: return null
        if (uid != user.uid) return null
        val boot = prefs.getInt("boot", -2)
        if (boot != bootCount()) return null
        val limit = prefs.getLong("limit", 0L)
        val nextRaw = prefs.getLong("next", 0L)
        val planName = prefs.getString("plan", "FREE") ?: "FREE"
        // A tampered / copied / restored anchor has no valid signature and is ignored.
        if (!AnchorSigner.verify(anchorPayload(uid, boot, limit, nextRaw, planName), prefs.getString("sig", null))) return null
        if (limit <= SystemClock.elapsedRealtime()) return null
        val plan = if (planName == "PRO") PlanType.PRO else PlanType.FREE
        return GateResult.Allowed(plan, limit, nextRaw.takeIf { it > 0L })
    }

    /**
     * Decide whether protection may run right now. Safe to call repeatedly: a still-valid grant is reused
     * without touching the network.
     */
    suspend fun authorize(): GateResult {
        val user = auth.currentUser ?: return GateResult.NotSignedIn
        cachedAllowed()?.let { publish(it); return it }

        return try {
            withTimeout(20_000) { authorizeOnline(user) }
        } catch (e: TimeoutCancellationException) {
            GateResult.Offline
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> GateResult.Offline
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    GateResult.Failed("The server refused this request. Please try again later.")
                else -> GateResult.Failed(e.message ?: "Server error")
            }
        } catch (e: Exception) {
            GateResult.Offline
        }.let { result ->
            // The owner is never locked out, even when the server cannot be reached.
            if (result is GateResult.Offline && isOwnerAccount(user)) {
                val allowed = GateResult.Allowed(PlanType.PRO, SystemClock.elapsedRealtime() + OWNER_OFFLINE_MS, null)
                save(user.uid, allowed); publish(allowed)
                allowed
            } else result
        }
    }

    private suspend fun authorizeOnline(user: FirebaseUser): GateResult {
        val uid = user.uid
        ensureUserDoc(user)
        val beforeElapsed = SystemClock.elapsedRealtime()
        val serverNow = serverNowMs(uid)

        val profile = db.collection("users").document(uid).get(Source.SERVER).await()
        if (profile.getString("status") == "SUSPENDED") return GateResult.Suspended

        // OWNER: unlimited. Make sure the server profile says PRO until 2099 (the rules let only the owner do this).
        if (isOwnerAccount(user)) {
            val ownerUntil = BackendRepository.LIFETIME_UNTIL_MS
            val current = profile.getTimestamp("proUntil")?.toDate()?.time
            if (profile.getString("plan") != "PRO" || current == null || current < ownerUntil - 1000L * 60 * 60 * 24) {
                runCatching {
                    db.collection("users").document(uid).update(
                        mapOf(
                            "plan" to "PRO",
                            "proUntil" to com.google.firebase.Timestamp(java.util.Date(ownerUntil)),
                            "proStart" to com.google.firebase.Timestamp(java.util.Date(serverNow))
                        )
                    ).await()
                }
            }
            val allowed = GateResult.Allowed(PlanType.PRO, beforeElapsed + (ownerUntil - serverNow), null)
            save(uid, allowed); publish(allowed)
            _state.value = _state.value.copy(plan = PlanType.PRO, role = "OWNER")
            return allowed
        }

        val proUntil = profile.getTimestamp("proUntil")?.toDate()?.time
        if (QuotaPolicy.isProActive(profile.getString("plan"), proUntil, serverNow)) {
            proUntil!!
            val allowed = GateResult.Allowed(PlanType.PRO, beforeElapsed + (proUntil - serverNow), null)
            save(uid, allowed)
            publish(allowed)
            return allowed
        }

        // FREE quota
        val quota = db.collection("users").document(uid).collection("quota").document("free")
        val deviceRef = db.collection("devices").document(deviceId())
        val userStart = quota.get(Source.SERVER).await().getTimestamp("startedAt")?.toDate()?.time
        val deviceStart = deviceRef.get(Source.SERVER).await().getTimestamp("startedAt")?.toDate()?.time
        // The latest start of this account OR this device counts: new accounts on the same phone get no extra time.
        val existing = listOfNotNull(userStart, deviceStart).maxOrNull()
        when (val decision = QuotaPolicy.decide(serverNow, existing)) {
            is QuotaPolicy.Decision.InWindow -> {
                val allowed = GateResult.Allowed(
                    PlanType.FREE,
                    beforeElapsed + decision.remainingMs,
                    beforeElapsed + decision.untilNextStartMs
                )
                save(uid, allowed); publish(allowed)
                return allowed
            }
            is QuotaPolicy.Decision.Cooldown -> {
                _state.value = _state.value.copy(
                    limitElapsedMs = null,
                    nextFreeElapsedMs = SystemClock.elapsedRealtime() + decision.waitMs
                )
                return GateResult.Cooldown(decision.waitMs)
            }
            QuotaPolicy.Decision.StartNew -> Unit
        }

        // Start a new FREE window. The rules only accept it if >= 6h passed since the previous start.
        val startElapsed = SystemClock.elapsedRealtime()
        val startBatch = db.batch()
        startBatch.set(quota, mapOf("startedAt" to FieldValue.serverTimestamp()))
        startBatch.set(deviceRef, mapOf("startedAt" to FieldValue.serverTimestamp(), "uid" to uid))
        startBatch.commit().await()
        val allowed = GateResult.Allowed(
            PlanType.FREE,
            startElapsed + FREE_WINDOW_MS,
            startElapsed + FREE_CYCLE_MS
        )
        save(uid, allowed); publish(allowed)
        return allowed
    }

    /** English source message (no dynamic parts) for a denied gate result. */
    fun messageFor(g: GateResult): String = when (g) {
        is GateResult.NotSignedIn -> "Sign in to use FREE or PRO protection."
        is GateResult.Offline -> "Cannot reach the server. Check your internet. No free time is granted while offline."
        is GateResult.Suspended -> "This account is suspended. Contact the owner."
        is GateResult.Cooldown -> "FREE time used. Please wait for the next free session."
        is GateResult.Failed -> g.message
        is GateResult.Allowed -> ""
    }

    /** Called by the VPN service when the granted time is over. */
    fun onLimitReached() {
        val next = _state.value.nextFreeElapsedMs
        clearAnchor()
        _state.value = _state.value.copy(limitElapsedMs = null, nextFreeElapsedMs = next)
        _events.tryEmit("Protection stopped: your time is over.")
    }

    fun clearAnchor() {
        prefs.edit().clear().apply()
    }

    private fun save(uid: String, allowed: GateResult.Allowed) {
        val boot = bootCount()
        val next = allowed.nextFreeElapsedMs ?: 0L
        val sig = AnchorSigner.sign(anchorPayload(uid, boot, allowed.limitElapsedMs, next, allowed.plan.name))
        prefs.edit()
            .putString("uid", uid)
            .putInt("boot", boot)
            .putLong("limit", allowed.limitElapsedMs)
            .putLong("next", next)
            .putString("plan", allowed.plan.name)
            .putString("sig", sig)
            .apply()
    }

    private fun publish(allowed: GateResult.Allowed) {
        _state.value = _state.value.copy(
            signedIn = true,
            limitElapsedMs = allowed.limitElapsedMs,
            nextFreeElapsedMs = allowed.nextFreeElapsedMs
        )
    }

    private fun bootCount(): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)

    companion object {
        const val OWNER_OFFLINE_MS = 12L * 60L * 60L * 1000L
        const val FREE_WINDOW_MS = 60L * 60L * 1000L          // 1 hour of protection
        const val FREE_CYCLE_MS = 6L * 60L * 60L * 1000L      // 1h use + 5h wait
    }
}
