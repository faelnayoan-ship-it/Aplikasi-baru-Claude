package com.example.plan

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * Signs the locally cached "protection allowed until" anchor with a hardware/Keystore-backed HMAC key.
 * Editing the preferences file, restoring a backup or copying it to another device invalidates the signature,
 * so the app falls back to asking the server again instead of trusting a tampered value.
 */
internal object AnchorSigner {
    private const val ALIAS = "adshield_plan_anchor_v1"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).build())
        return gen.generateKey()
    }

    fun sign(payload: String): String? = runCatching {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key())
        Base64.encodeToString(mac.doFinal(payload.toByteArray()), Base64.NO_WRAP)
    }.getOrNull()

    fun verify(payload: String, signature: String?): Boolean {
        if (signature == null) return false
        val expected = sign(payload) ?: return false
        return MessageDigest.isEqual(expected.toByteArray(), signature.toByteArray())
    }
}
