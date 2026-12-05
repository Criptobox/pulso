package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class PaperApiCredentials(
    val baseUrl: String,
    val apiKeyId: String,
    val apiSecret: String
)

data class VaultSummary(
    val isConfigured: Boolean = false,
    val useExternalBrokerApi: Boolean = false,
    val isLiveMode: Boolean = false,
    val baseUrl: String = DEFAULT_LIVE_URL,
    val maskedKeyId: String = "",
    val hasSecret: Boolean = false
) {
    companion object {
        const val DEFAULT_LIVE_URL = "https://api.alpaca.markets/"
        const val DEFAULT_PAPER_URL = "https://paper-api.alpaca.markets/"
    }
}

/**
 * Stores user-provided Broker API credentials encrypted with Android Keystore (AES-256-GCM).
 * Zero credentials are ever stored in source code, Room, or plaintext preferences.
 */
class SecureKeyVault(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _summary = MutableStateFlow(loadSummary())
    val summary: StateFlow<VaultSummary> = _summary.asStateFlow()

    companion object {
        private const val PREFS_NAME = "pulso_secure_vault"
        private const val KEY_ALIAS = "pulso_lab_aes_key_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val PREF_BASE_URL = "paper_base_url"
        private const val PREF_KEY_ENC = "paper_key_enc"
        private const val PREF_SECRET_ENC = "paper_secret_enc"
        private const val PREF_USE_EXTERNAL = "use_external_paper_api"
        private const val PREF_IS_LIVE_MODE = "is_live_broker_mode"

        fun validateBrokerUrl(rawUrl: String): Result<String> {
            val trimmed = rawUrl.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true)) {
                return Result.failure(
                    IllegalArgumentException("Por seguridad, el endpoint del bróker debe usar HTTPS.")
                )
            }
            val hostPart = trimmed.removePrefix("https://").substringBefore("/")
            if (hostPart.isBlank() || !hostPart.contains(".")) {
                return Result.failure(
                    IllegalArgumentException("Ingresa un dominio HTTPS válido (ej. https://api.alpaca.markets/).")
                )
            }
            val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            return Result.success(normalized)
        }

        fun detectLiveEndpoint(url: String): Boolean {
            val lower = url.lowercase()
            return !lower.contains("paper") && !lower.contains("sandbox") && !lower.contains("demo")
        }

        fun maskSecret(value: String): String {
            if (value.isBlank()) return ""
            val tail = if (value.length > 4) value.takeLast(4) else value
            return "••••••••$tail"
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivSize = combined[0].toInt()
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val cipherBytes = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun saveCredentials(
        baseUrl: String,
        apiKeyId: String,
        apiSecret: String,
        useExternal: Boolean,
        isLiveMode: Boolean = detectLiveEndpoint(baseUrl)
    ): Result<VaultSummary> {
        val urlResult = validateBrokerUrl(baseUrl)
        if (urlResult.isFailure) return Result.failure(urlResult.exceptionOrNull()!!)

        val cleanKey = apiKeyId.trim()
        val cleanSecret = apiSecret.trim()
        val existingSummary = loadSummary()
        val hasKeysAfterSave = (cleanKey.isNotEmpty() || existingSummary.maskedKeyId.isNotEmpty()) &&
            (cleanSecret.isNotEmpty() || existingSummary.hasSecret)

        if (useExternal && !hasKeysAfterSave) {
            return Result.failure(
                IllegalArgumentException("Ingresa API Key ID y Secret Key para activar el conector del bróker.")
            )
        }

        prefs.edit()
            .putString(PREF_BASE_URL, urlResult.getOrThrow())
            .putString(PREF_KEY_ENC, if (cleanKey.isNotEmpty()) encrypt(cleanKey) else prefs.getString(PREF_KEY_ENC, ""))
            .putString(PREF_SECRET_ENC, if (cleanSecret.isNotEmpty()) encrypt(cleanSecret) else prefs.getString(PREF_SECRET_ENC, ""))
            .putBoolean(PREF_USE_EXTERNAL, useExternal)
            .putBoolean(PREF_IS_LIVE_MODE, isLiveMode)
            .apply()

        val updated = loadSummary()
        _summary.value = updated
        return Result.success(updated)
    }

    fun setUseExternalBrokerApi(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_USE_EXTERNAL, enabled).apply()
        _summary.value = loadSummary()
    }

    fun getDecryptedCredentials(): PaperApiCredentials? {
        val baseUrl = prefs.getString(PREF_BASE_URL, VaultSummary.DEFAULT_LIVE_URL) ?: VaultSummary.DEFAULT_LIVE_URL
        val keyId = decrypt(prefs.getString(PREF_KEY_ENC, "").orEmpty())
        val secret = decrypt(prefs.getString(PREF_SECRET_ENC, "").orEmpty())
        if (keyId.isBlank() || secret.isBlank()) return null
        return PaperApiCredentials(baseUrl = baseUrl, apiKeyId = keyId, apiSecret = secret)
    }

    fun clearCredentials() {
        prefs.edit().clear().apply()
        _summary.value = loadSummary()
    }

    private fun loadSummary(): VaultSummary {
        val baseUrl = prefs.getString(PREF_BASE_URL, VaultSummary.DEFAULT_LIVE_URL) ?: VaultSummary.DEFAULT_LIVE_URL
        val keyDec = decrypt(prefs.getString(PREF_KEY_ENC, "").orEmpty())
        val secretDec = decrypt(prefs.getString(PREF_SECRET_ENC, "").orEmpty())
        val useExternal = prefs.getBoolean(PREF_USE_EXTERNAL, false)
        val isLive = prefs.getBoolean(PREF_IS_LIVE_MODE, detectLiveEndpoint(baseUrl))
        return VaultSummary(
            isConfigured = keyDec.isNotBlank() && secretDec.isNotBlank(),
            useExternalBrokerApi = useExternal && keyDec.isNotBlank() && secretDec.isNotBlank(),
            isLiveMode = isLive,
            baseUrl = baseUrl,
            maskedKeyId = maskSecret(keyDec),
            hasSecret = secretDec.isNotBlank()
        )
    }
}
