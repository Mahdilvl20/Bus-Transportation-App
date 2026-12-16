package com.example.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredWalletSession(
    val mobile: String = "",
    val fullName: String = "",
    val firstName: String = "",
    val nationalCode: String = "",
    val uniqueCode: String = "",
    val appToken: String = "",
    val refreshToken: String = "",
    val icaJwt: String = ""
) {
    val isSignedIn: Boolean get() = refreshToken.isNotBlank()
}

/**
 * Hardware-backed AndroidKeyStore AES/GCM token vault over SharedPreferences.
 * Avoids deprecated Jetpack Security dependencies while keeping tokens encrypted at rest.
 */
class TokenVault(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveSession(session: StoredWalletSession) {
        val json = JSONObject()
            .put("mobile", session.mobile)
            .put("fullName", session.fullName)
            .put("firstName", session.firstName)
            .put("nationalCode", session.nationalCode)
            .put("uniqueCode", session.uniqueCode)
            .put("appToken", session.appToken)
            .put("refreshToken", session.refreshToken)
            .put("icaJwt", session.icaJwt)
            .toString()

        val encoded = runCatching { encrypt(json.toByteArray(Charsets.UTF_8)) }.getOrNull() ?: return
        prefs.edit().putString(KEY_SESSION, encoded).apply()
    }

    fun loadSession(): StoredWalletSession? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        val plain = runCatching { decrypt(raw).toString(Charsets.UTF_8) }.getOrNull() ?: return null
        return runCatching {
            val obj = JSONObject(plain)
            StoredWalletSession(
                mobile = obj.optString("mobile", ""),
                fullName = obj.optString("fullName", ""),
                firstName = obj.optString("firstName", ""),
                nationalCode = obj.optString("nationalCode", ""),
                uniqueCode = obj.optString("uniqueCode", ""),
                appToken = obj.optString("appToken", ""),
                refreshToken = obj.optString("refreshToken", ""),
                icaJwt = obj.optString("icaJwt", "")
            ).takeIf { it.isSignedIn }
        }.getOrNull()
    }

    fun clearSession() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainBytes: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainBytes)
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): ByteArray {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        private const val PREFS_NAME = "wallet_vault"
        private const val KEY_SESSION = "sso_session_v1"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "isfahan_wallet_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
