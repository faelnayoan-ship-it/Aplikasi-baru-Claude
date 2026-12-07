package com.example.plan

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await

data class PlanOption(val days: Int, val price: Long, val enabled: Boolean)

data class PaymentConfig(
    val danaNumber: String = "",
    val danaName: String = "",
    val gopayNumber: String = "",
    val gopayName: String = ""
)

data class AppConfig(val announcement: String = "", val maintenance: String = "")

data class PaymentRecord(
    val id: String,
    val uid: String,
    val email: String,
    val days: Int,
    val amount: Long,
    val method: String,
    val status: String,
    val reason: String?,
    val createdAtMs: Long,
    val reviewedAtMs: Long?,
    val reviewedBy: String?
)

data class AdminUser(
    val uid: String,
    val email: String,
    val name: String,
    val plan: String,
    val status: String,
    val proUntilMs: Long?,
    val proStartMs: Long?,
    val createdAtMs: Long?,
    val lastSeenMs: Long?
) {
    fun isProNow(now: Long = System.currentTimeMillis()): Boolean =
        plan == "PRO" && proUntilMs != null && proUntilMs > now
}

data class StaffEntry(val uid: String, val email: String, val role: String, val grantedBy: String, val grantedAtMs: Long)

data class AuditEntry(val actor: String, val action: String, val target: String, val reason: String, val atMs: Long)

data class OwnerStats(
    val totalUsers: Long,
    val freeUsers: Long,
    val proUsers: Long,
    val activeUsers24h: Long,
    val newUsers7d: Long,
    val totalPayments: Long,
    val pendingPayments: Long,
    val revenueApproved: Long,
    val expiringSoon: Long
)

/**
 * All Firestore access for plans, manual payments and the Owner Panel.
 * The UI only decides what to show; every permission is enforced by firestore.rules on the server.
 */
class BackendRepository {

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    val currentUid: String? get() = auth.currentUser?.uid
    val currentEmail: String? get() = auth.currentUser?.email

    /** UI hint only. The real check is in the security rules (verified Google email). */
    fun looksLikeOwner(): Boolean {
        val u = auth.currentUser ?: return false
        return u.email.equals(OWNER_EMAIL, ignoreCase = true) && u.isEmailVerified
    }

    /** Human readable reason for a failed backend call (shown in the Owner Panel and the payment screen). */
    fun friendly(e: Throwable): String {
        val code = (e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code
        return when (code) {
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Ditolak server (PERMISSION_DENIED). Penyebab paling umum: aturan Firestore terbaru belum dipublikasikan, atau akun ini tidak punya izin. Buka Owner Panel > Pengaturan > Salin aturan Firestore, lalu tempel di Firebase Console > Firestore > Rules > Publish."
            com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE,
            com.google.firebase.firestore.FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Server tidak dapat dihubungi. Periksa internet lalu coba lagi."
            else -> e.message ?: "Terjadi kesalahan."
        }
    }

    fun whoAmI(): String {
        val u = auth.currentUser ?: return "Belum masuk"
        return "${u.email} (terverifikasi: ${if (u.isEmailVerified) "ya" else "tidak"}) uid ${u.uid.take(8)}..."
    }

    // ------------------------------------------------------------------ owner: staff roles
    suspend fun listStaff(): List<StaffEntry> =
        db.collection("staff").get(Source.SERVER).await().documents.map {
            StaffEntry(it.id, it.getString("email").orEmpty(), it.getString("role").orEmpty(), it.getString("grantedBy").orEmpty(), ms(it, "grantedAt") ?: 0L)
        }

    /** role = "ADMIN" | "FINANCE", or null to remove the role. Only the owner can do this (rules). */
    suspend fun setStaffRole(uid: String, email: String, role: String?, reason: String) {
        val ref = db.collection("staff").document(uid)
        val batch = db.batch()
        if (role == null) batch.delete(ref)
        else batch.set(ref, mapOf("email" to email, "role" to role, "grantedBy" to currentEmail.orEmpty(), "grantedAt" to FieldValue.serverTimestamp()))
        batch.set(db.collection("audit").document(), auditMap(if (role == null) "ROLE_REMOVED" else "ROLE_$role", email, reason))
        batch.commit().await()
    }

    private fun ms(d: DocumentSnapshot, f: String): Long? = d.getTimestamp(f)?.toDate()?.time

    // ------------------------------------------------------------------ config

    suspend fun loadPlans(): List<PlanOption> {
        val snap = db.collection("config").document("plans").get(Source.SERVER).await()
        @Suppress("UNCHECKED_CAST")
        val options = snap.get("options") as? Map<String, Map<String, Any?>> ?: return emptyList()
        return options.mapNotNull { (k, v) ->
            val days = k.toIntOrNull() ?: return@mapNotNull null
            PlanOption(days, (v["price"] as? Number)?.toLong() ?: 0L, v["enabled"] == true)
        }.sortedBy { it.days }
    }

    suspend fun savePlans(options: List<PlanOption>, reason: String) {
        val map = options.associate { it.days.toString() to mapOf("price" to it.price, "enabled" to it.enabled) }
        db.collection("config").document("plans").set(mapOf("options" to map)).await()
        audit("PLANS_UPDATED", "config/plans", reason)
    }

    suspend fun loadPaymentConfig(): PaymentConfig {
        val s = db.collection("config").document("payment").get(Source.SERVER).await()
        return PaymentConfig(
            danaNumber = s.getString("danaNumber").orEmpty(),
            danaName = s.getString("danaName").orEmpty(),
            gopayNumber = s.getString("gopayNumber").orEmpty(),
            gopayName = s.getString("gopayName").orEmpty()
        )
    }

    suspend fun savePaymentConfig(c: PaymentConfig, reason: String) {
        db.collection("config").document("payment").set(
            mapOf(
                "danaNumber" to c.danaNumber.trim(),
                "danaName" to c.danaName.trim(),
                "gopayNumber" to c.gopayNumber.trim(),
                "gopayName" to c.gopayName.trim()
            )
        ).await()
        audit("PAYMENT_CONFIG_UPDATED", "config/payment", reason)
    }

    suspend fun loadAppConfig(): AppConfig {
        val s = db.collection("config").document("app").get(Source.SERVER).await()
        return AppConfig(s.getString("announcement").orEmpty(), s.getString("maintenance").orEmpty())
    }

    suspend fun saveAppConfig(c: AppConfig, reason: String) {
        db.collection("config").document("app").set(
            mapOf("announcement" to c.announcement.trim(), "maintenance" to c.maintenance.trim())
        ).await()
        audit("APP_CONFIG_UPDATED", "config/app", reason)
    }

    // ------------------------------------------------------------------ user payments

    /** Creates the proof and the PENDING payment atomically. PRO is NOT activated here. */
    suspend fun submitPayment(days: Int, amount: Long, method: String, proofBase64: String): String {
        val user = auth.currentUser ?: throw IllegalStateException("Not signed in")
        val ref = db.collection("payments").document()
        val batch = db.batch()
        batch.set(
            db.collection("proofs").document(ref.id),
            mapOf("uid" to user.uid, "data" to proofBase64, "createdAt" to FieldValue.serverTimestamp())
        )
        batch.set(
            ref,
            mapOf(
                "uid" to user.uid,
                "email" to user.email.orEmpty(),
                "days" to days,
                "amount" to amount,
                "method" to method,
                "status" to "PENDING",
                "createdAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        return ref.id
    }

    suspend fun myPayments(): List<PaymentRecord> {
        val uid = currentUid ?: return emptyList()
        val q = db.collection("payments").whereEqualTo("uid", uid).get(Source.SERVER).await()
        return q.documents.map(::toPayment).sortedByDescending { it.createdAtMs }
    }

    private fun toPayment(d: DocumentSnapshot) = PaymentRecord(
        id = d.id,
        uid = d.getString("uid").orEmpty(),
        email = d.getString("email").orEmpty(),
        days = (d.getLong("days") ?: 0L).toInt(),
        amount = d.getLong("amount") ?: 0L,
        method = d.getString("method").orEmpty(),
        status = d.getString("status").orEmpty(),
        reason = d.getString("reason"),
        createdAtMs = ms(d, "createdAt") ?: 0L,
        reviewedAtMs = ms(d, "reviewedAt"),
        reviewedBy = d.getString("reviewedBy")
    )

    // ------------------------------------------------------------------ owner: payments

    suspend fun pendingPayments(): List<PaymentRecord> =
        db.collection("payments").whereEqualTo("status", "PENDING").get(Source.SERVER).await()
            .documents.map(::toPayment).sortedBy { it.createdAtMs }

    suspend fun recentPayments(limit: Long = 200): List<PaymentRecord> =
        db.collection("payments").orderBy("createdAt", Query.Direction.DESCENDING).limit(limit)
            .get(Source.SERVER).await().documents.map(::toPayment)

    suspend fun loadProof(paymentId: String): String? =
        db.collection("proofs").document(paymentId).get(Source.SERVER).await().getString("data")

    /** Approve: payment PENDING->APPROVED and user PRO extended, in ONE atomic batch. A second approval fails. */
    suspend fun approvePayment(p: PaymentRecord) {
        val email = currentEmail ?: throw IllegalStateException("Not signed in")
        val userRef = db.collection("users").document(p.uid)
        val user = userRef.get(Source.SERVER).await()
        val now = System.currentTimeMillis()
        val currentUntil = ms(user, "proUntil")?.takeIf { it > now && user.getString("plan") == "PRO" }
        val base = currentUntil ?: now
        val newUntil = base + p.days * DAY_MS
        val batch = db.batch()
        batch.update(
            db.collection("payments").document(p.id),
            mapOf("status" to "APPROVED", "reviewedAt" to FieldValue.serverTimestamp(), "reviewedBy" to email)
        )
        val userUpdate = mutableMapOf<String, Any>("plan" to "PRO", "proUntil" to Timestamp(java.util.Date(newUntil)))
        if (currentUntil == null) userUpdate["proStart"] = Timestamp(java.util.Date(now))
        batch.update(userRef, userUpdate)
        batch.set(
            db.collection("audit").document(),
            auditMap("PAYMENT_APPROVED", "${p.id} (${p.email}, ${p.days}d, Rp${p.amount})", "")
        )
        batch.commit().await()
    }

    suspend fun rejectPayment(p: PaymentRecord, reason: String) {
        val email = currentEmail ?: throw IllegalStateException("Not signed in")
        val batch = db.batch()
        batch.update(
            db.collection("payments").document(p.id),
            mapOf(
                "status" to "REJECTED",
                "reason" to reason,
                "reviewedAt" to FieldValue.serverTimestamp(),
                "reviewedBy" to email
            )
        )
        batch.set(db.collection("audit").document(), auditMap("PAYMENT_REJECTED", "${p.id} (${p.email})", reason))
        batch.commit().await()
    }

    suspend fun expirePayment(p: PaymentRecord, reason: String) {
        val email = currentEmail ?: throw IllegalStateException("Not signed in")
        val batch = db.batch()
        batch.update(
            db.collection("payments").document(p.id),
            mapOf(
                "status" to "EXPIRED",
                "reason" to reason,
                "reviewedAt" to FieldValue.serverTimestamp(),
                "reviewedBy" to email
            )
        )
        batch.set(db.collection("audit").document(), auditMap("PAYMENT_EXPIRED", "${p.id} (${p.email})", reason))
        batch.commit().await()
    }

    // ------------------------------------------------------------------ owner: users

    suspend fun listUsers(limit: Long = 200): List<AdminUser> =
        db.collection("users").orderBy("createdAt", Query.Direction.DESCENDING).limit(limit)
            .get(Source.SERVER).await().documents.map { d ->
                AdminUser(
                    uid = d.id,
                    email = d.getString("email").orEmpty(),
                    name = d.getString("name").orEmpty(),
                    plan = d.getString("plan") ?: "FREE",
                    status = d.getString("status") ?: "ACTIVE",
                    proUntilMs = ms(d, "proUntil"),
                    proStartMs = ms(d, "proStart"),
                    createdAtMs = ms(d, "createdAt"),
                    lastSeenMs = ms(d, "lastSeen")
                )
            }

    /** Grant PRO for [days] (extends when already PRO). Used for manual activation, extension and free PRO. */
    suspend fun grantPro(u: AdminUser, days: Int, reason: String, lifetime: Boolean = false) {
        val now = System.currentTimeMillis()
        val currentUntil = u.proUntilMs?.takeIf { it > now && u.plan == "PRO" }
        val newUntil = if (lifetime) LIFETIME_UNTIL_MS else (currentUntil ?: now) + days * DAY_MS
        val update = mutableMapOf<String, Any>("plan" to "PRO", "proUntil" to Timestamp(java.util.Date(newUntil)))
        if (currentUntil == null) update["proStart"] = Timestamp(java.util.Date(now))
        val batch = db.batch()
        batch.update(db.collection("users").document(u.uid), update)
        batch.set(db.collection("audit").document(), auditMap("PRO_GRANTED", "${u.email} ${if (lifetime) "selamanya" else "+${days}d"}", reason))
        batch.commit().await()
    }

    suspend fun revertToFree(u: AdminUser, reason: String) {
        val batch = db.batch()
        batch.update(
            db.collection("users").document(u.uid),
            mapOf("plan" to "FREE", "proUntil" to FieldValue.delete(), "proStart" to FieldValue.delete())
        )
        batch.set(db.collection("audit").document(), auditMap("REVERTED_TO_FREE", u.email, reason))
        batch.commit().await()
    }

    suspend fun setSuspended(u: AdminUser, suspended: Boolean, reason: String) {
        val batch = db.batch()
        batch.update(db.collection("users").document(u.uid), mapOf("status" to if (suspended) "SUSPENDED" else "ACTIVE"))
        batch.set(
            db.collection("audit").document(),
            auditMap(if (suspended) "ACCOUNT_SUSPENDED" else "ACCOUNT_REACTIVATED", u.email, reason)
        )
        batch.commit().await()
    }

    // ------------------------------------------------------------------ owner: dashboard + audit

    suspend fun stats(): OwnerStats {
        val now = System.currentTimeMillis()
        fun ts(t: Long) = Timestamp(java.util.Date(t))
        val users = db.collection("users")
        val payments = db.collection("payments")
        val total = users.count().get(AggregateSource.SERVER).await().count
        val pro = users.whereGreaterThan("proUntil", ts(now)).count().get(AggregateSource.SERVER).await().count
        val active = users.whereGreaterThan("lastSeen", ts(now - DAY_MS)).count().get(AggregateSource.SERVER).await().count
        val fresh = users.whereGreaterThan("createdAt", ts(now - 7 * DAY_MS)).count().get(AggregateSource.SERVER).await().count
        val expiring = users.whereGreaterThan("proUntil", ts(now)).whereLessThan("proUntil", ts(now + 7 * DAY_MS))
            .count().get(AggregateSource.SERVER).await().count
        val totalPay = payments.count().get(AggregateSource.SERVER).await().count
        val pending = payments.whereEqualTo("status", "PENDING").count().get(AggregateSource.SERVER).await().count
        val approved = payments.whereEqualTo("status", "APPROVED").limit(1000).get(Source.SERVER).await()
        val revenue = approved.documents.sumOf { it.getLong("amount") ?: 0L }
        return OwnerStats(total, (total - pro).coerceAtLeast(0), pro, active, fresh, totalPay, pending, revenue, expiring)
    }

    suspend fun recentAudit(limit: Long = 100): List<AuditEntry> =
        db.collection("audit").orderBy("at", Query.Direction.DESCENDING).limit(limit)
            .get(Source.SERVER).await().documents.map {
                AuditEntry(
                    actor = it.getString("actor").orEmpty(),
                    action = it.getString("action").orEmpty(),
                    target = it.getString("target").orEmpty(),
                    reason = it.getString("reason").orEmpty(),
                    atMs = ms(it, "at") ?: 0L
                )
            }

    private fun auditMap(action: String, target: String, reason: String): Map<String, Any> = mapOf(
        "actor" to currentEmail.orEmpty(),
        "action" to action,
        "target" to target,
        "reason" to reason,
        "at" to FieldValue.serverTimestamp()
    )

    private suspend fun audit(action: String, target: String, reason: String) {
        db.collection("audit").document().set(auditMap(action, target, reason)).await()
    }

    companion object {
        const val OWNER_EMAIL = "faelnayoan@gmail.com"
        const val DAY_MS = 24L * 60L * 60L * 1000L
        /** 2099-12-31: "lifetime" PRO and the owner's unlimited access. */
        const val LIFETIME_UNTIL_MS = 4_102_358_400_000L
    }
}
