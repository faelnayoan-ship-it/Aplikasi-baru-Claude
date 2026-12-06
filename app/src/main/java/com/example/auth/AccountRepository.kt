package com.example.auth

import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Patterns
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Context.accountDataStore: DataStore<Preferences> by preferencesDataStore(name = "adshield_accounts")

enum class AuthProvider { PASSWORD, GOOGLE }

@Serializable
data class Account(
    val id: String,
    val name: String,
    val email: String,
    val provider: String,
    val passwordHash: String? = null,
    val salt: String? = null,
    val algo: String? = null,
    val iterations: Int = 0,
    val photoUrl: String? = null,
    val createdAt: Long = 0L
) {
    val isGoogle: Boolean get() = provider == AuthProvider.GOOGLE.name
    val initials: String
        get() = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .take(2).joinToString("") { it.first().uppercaseChar().toString() }
            .ifEmpty { email.take(1).uppercase() }
}

/** Error codes; [en] is the English source text that the UI translates. */
enum class AuthError(val en: String) {
    NAME_REQUIRED("Please enter your full name"),
    INVALID_EMAIL("Invalid email address"),
    WEAK_PASSWORD("Password must be at least 6 characters"),
    PASSWORD_MISMATCH("Passwords do not match"),
    EMAIL_TAKEN("This email is already registered"),
    WRONG_CREDENTIALS("Wrong email or password"),
    NETWORK("No connection to the server. Check your internet and try again"),
    GENERIC("Something went wrong. Please try again")
}

data class AuthState(
    val loaded: Boolean = false,
    val accounts: List<Account> = emptyList(),
    val currentId: String? = null,
    val guest: Boolean = false
) {
    val current: Account? get() = accounts.firstOrNull { it.id == currentId }
    /** True when the user still has to choose between signing in or continuing as guest. */
    val needsAuth: Boolean get() = loaded && current == null && !guest
}

/**
 * Local account store. Accounts live only on this device (DataStore). Passwords are never stored in
 * plain text: they are salted and hashed with PBKDF2.
 */
class AccountRepository(private val context: Context) {

    private object Keys {
        val ACCOUNTS = stringPreferencesKey("accounts_json")
        val CURRENT = stringPreferencesKey("current_account_id")
        val GUEST = booleanPreferencesKey("guest_mode")
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val listSerializer = ListSerializer(Account.serializer())

    val authFlow: Flow<AuthState> = context.accountDataStore.data.map { prefs ->
        AuthState(
            loaded = true,
            accounts = decode(prefs[Keys.ACCOUNTS]),
            currentId = prefs[Keys.CURRENT],
            guest = prefs[Keys.GUEST] ?: false
        )
    }

    private fun decode(raw: String?): List<Account> =
        if (raw.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString(listSerializer, raw) }.getOrDefault(emptyList())

    private fun encode(list: List<Account>): String = json.encodeToString(listSerializer, list)

    // ---------------------------------------------------------------- registration & login

    suspend fun register(name: String, email: String, password: String, confirm: String): AuthError? {
        val cleanName = name.trim()
        val cleanEmail = normalizeEmail(email)
        if (cleanName.isEmpty()) return AuthError.NAME_REQUIRED
        if (!isValidEmail(cleanEmail)) return AuthError.INVALID_EMAIL
        if (password.length < MIN_PASSWORD) return AuthError.WEAK_PASSWORD
        if (password != confirm) return AuthError.PASSWORD_MISMATCH

        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val algo = preferredAlgo()
        val hash = withContext(Dispatchers.Default) { pbkdf2(password, salt, ITERATIONS, algo) }

        var error: AuthError? = null
        context.accountDataStore.edit { prefs ->
            val list = decode(prefs[Keys.ACCOUNTS])
            if (list.any { it.provider == AuthProvider.PASSWORD.name && it.email == cleanEmail }) {
                error = AuthError.EMAIL_TAKEN
                return@edit
            }
            val account = Account(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                email = cleanEmail,
                provider = AuthProvider.PASSWORD.name,
                passwordHash = Base64.encodeToString(hash, Base64.NO_WRAP),
                salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                algo = algo,
                iterations = ITERATIONS,
                createdAt = System.currentTimeMillis()
            )
            prefs[Keys.ACCOUNTS] = encode(list + account)
            prefs[Keys.CURRENT] = account.id
            prefs[Keys.GUEST] = false
        }
        return error
    }

    suspend fun login(email: String, password: String): AuthError? {
        val cleanEmail = normalizeEmail(email)
        if (!isValidEmail(cleanEmail)) return AuthError.INVALID_EMAIL
        val account = snapshot().accounts.firstOrNull {
            it.provider == AuthProvider.PASSWORD.name && it.email == cleanEmail
        } ?: return AuthError.WRONG_CREDENTIALS
        if (!verify(account, password)) return AuthError.WRONG_CREDENTIALS
        setCurrent(account.id)
        return null
    }

    /** Switch to another registered account. Password accounts need their password. */
    suspend fun switchTo(id: String, password: String?): AuthError? {
        val account = snapshot().accounts.firstOrNull { it.id == id } ?: return AuthError.WRONG_CREDENTIALS
        if (!account.isGoogle) {
            if (password == null || !verify(account, password)) return AuthError.WRONG_CREDENTIALS
        }
        setCurrent(account.id)
        return null
    }

    /** Called after Google has authenticated the user on-device (Credential Manager). */
    suspend fun signInWithGoogle(name: String, email: String, photoUrl: String?): Account {
        val cleanEmail = normalizeEmail(email)
        var result: Account? = null
        context.accountDataStore.edit { prefs ->
            val list = decode(prefs[Keys.ACCOUNTS])
            val existing = list.firstOrNull { it.provider == AuthProvider.GOOGLE.name && it.email == cleanEmail }
            val account = existing?.copy(name = name.ifBlank { existing.name }, photoUrl = photoUrl ?: existing.photoUrl)
                ?: Account(
                    id = UUID.randomUUID().toString(),
                    name = name.ifBlank { cleanEmail.substringBefore('@') },
                    email = cleanEmail,
                    provider = AuthProvider.GOOGLE.name,
                    photoUrl = photoUrl,
                    createdAt = System.currentTimeMillis()
                )
            prefs[Keys.ACCOUNTS] = encode(list.filterNot { it.id == account.id } + account)
            prefs[Keys.CURRENT] = account.id
            prefs[Keys.GUEST] = false
            result = account
        }
        return result!!
    }

    /** Mirrors an account authenticated by Firebase (Google or email/password) into the local profile list. */
    suspend fun upsertFirebaseAccount(uid: String, name: String, email: String, photoUrl: String?, google: Boolean): Account {
        val cleanEmail = normalizeEmail(email)
        val provider = if (google) AuthProvider.GOOGLE.name else PROVIDER_FIREBASE
        var result: Account? = null
        context.accountDataStore.edit { prefs ->
            val list = decode(prefs[Keys.ACCOUNTS])
            val existing = list.firstOrNull { it.email == cleanEmail && it.provider == provider }
            val base = existing ?: Account(
                id = uid,
                name = name,
                email = cleanEmail,
                provider = provider,
                createdAt = System.currentTimeMillis()
            )
            val account = base.copy(
                name = name.ifBlank { base.name.ifBlank { cleanEmail.substringBefore('@') } },
                photoUrl = photoUrl ?: base.photoUrl
            )
            prefs[Keys.ACCOUNTS] = encode(list.filterNot { it.id == account.id } + account)
            prefs[Keys.CURRENT] = account.id
            prefs[Keys.GUEST] = false
            result = account
        }
        return result!!
    }

    suspend fun makeCurrent(id: String) = setCurrent(id)

    suspend fun logout() {
        context.accountDataStore.edit { prefs ->
            prefs.remove(Keys.CURRENT)
            prefs[Keys.GUEST] = false
        }
    }

    suspend fun continueAsGuest() {
        context.accountDataStore.edit { prefs ->
            prefs.remove(Keys.CURRENT)
            prefs[Keys.GUEST] = true
        }
    }

    suspend fun delete(id: String) {
        context.accountDataStore.edit { prefs ->
            val list = decode(prefs[Keys.ACCOUNTS]).filterNot { it.id == id }
            prefs[Keys.ACCOUNTS] = encode(list)
            if (prefs[Keys.CURRENT] == id) {
                prefs.remove(Keys.CURRENT)
                prefs[Keys.GUEST] = false
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private suspend fun snapshot(): AuthState {
        val prefs = context.accountDataStore.data.first()
        return AuthState(
            loaded = true,
            accounts = decode(prefs[Keys.ACCOUNTS]),
            currentId = prefs[Keys.CURRENT],
            guest = prefs[Keys.GUEST] ?: false
        )
    }

    private suspend fun setCurrent(id: String) {
        context.accountDataStore.edit { prefs ->
            prefs[Keys.CURRENT] = id
            prefs[Keys.GUEST] = false
        }
    }

    private suspend fun verify(account: Account, password: String): Boolean {
        val hash = account.passwordHash ?: return false
        val salt = account.salt ?: return false
        val algo = account.algo ?: return false
        return withContext(Dispatchers.Default) {
            val expected = Base64.decode(hash, Base64.NO_WRAP)
            val actual = runCatching { pbkdf2(password, Base64.decode(salt, Base64.NO_WRAP), account.iterations, algo) }
                .getOrNull() ?: return@withContext false
            MessageDigest.isEqual(expected, actual)
        }
    }

    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int, algo: String): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance(algo).generateSecret(spec).encoded
    }

    private fun preferredAlgo(): String =
        if (Build.VERSION.SDK_INT >= 26) "PBKDF2WithHmacSHA256" else "PBKDF2WithHmacSHA1"

    companion object {
        const val PROVIDER_FIREBASE = "FIREBASE"
        const val MIN_PASSWORD = 6
        private const val ITERATIONS = 60_000

        fun normalizeEmail(email: String): String = email.trim().lowercase()
        fun isValidEmail(email: String): Boolean = Patterns.EMAIL_ADDRESS.matcher(email).matches()
    }
}
