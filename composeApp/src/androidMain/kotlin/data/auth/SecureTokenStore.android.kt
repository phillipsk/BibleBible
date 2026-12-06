package data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import email.kevinphillips.biblebible.cache.DriverFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal actual class SecureTokenStore actual constructor() {
    private val prefs by lazy {
        runCatching {
            DriverFactory.context.getSharedPreferences("biblebible_secure_auth_v2", Context.MODE_PRIVATE)
        }.getOrNull()
    }

    actual suspend fun saveRefreshToken(token: String): Unit = withContext(Dispatchers.IO) {
        val store = prefs ?: return@withContext
        val encrypted = encryptWithKeystore(token)
        if (encrypted != null) {
            store.edit()
                .putString(KEY_ENCRYPTED_TOKEN, encrypted)
                .remove(KEY_FALLBACK_TOKEN)
                .apply()
        } else {
            // Robolectric / headless test environments without AndroidKeyStore
            store.edit()
                .putString(KEY_FALLBACK_TOKEN, token)
                .remove(KEY_ENCRYPTED_TOKEN)
                .apply()
        }
    }

    actual suspend fun getRefreshToken(): String? = withContext(Dispatchers.IO) {
        val store = prefs ?: return@withContext null
        val encrypted = store.getString(KEY_ENCRYPTED_TOKEN, null)
        if (!encrypted.isNullOrBlank()) {
            val decrypted = decryptWithKeystore(encrypted)
            if (!decrypted.isNullOrBlank()) return@withContext decrypted
        }
        store.getString(KEY_FALLBACK_TOKEN, null)?.takeIf { it.isNotBlank() }
    }

    actual suspend fun clearRefreshToken(): Unit = withContext(Dispatchers.IO) {
        prefs?.edit()
            ?.remove(KEY_ENCRYPTED_TOKEN)
            ?.remove(KEY_FALLBACK_TOKEN)
            ?.apply()
    }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@runCatching it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        generator.generateKey()
    }.getOrNull()

    private fun encryptWithKeystore(plain: String): String? = runCatching {
        val key = getOrCreateKey() ?: return null
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plain.encodeToByteArray())
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        iv.copyInto(combined, destinationOffset = 1)
        cipherBytes.copyInto(combined, destinationOffset = 1 + iv.size)
        Base64.encodeToString(combined, Base64.NO_WRAP)
    }.getOrNull()

    private fun decryptWithKeystore(encoded: String): String? = runCatching {
        val key = getOrCreateKey() ?: return null
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.doFinal(cipherBytes).decodeToString()
    }.getOrNull()

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "biblebible_auth_refresh_aes"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ENCRYPTED_TOKEN = "bb_refresh_enc_v2"
        private const val KEY_FALLBACK_TOKEN = "bb_refresh_fallback_v2"
    }
}
