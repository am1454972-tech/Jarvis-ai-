package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "SecureTokenStore"
private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
private const val KEY_ALIAS = "jarvis_villain_backend_token_key"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val PREFS_NAME = "jarvis_villain_secure_prefs"
private const val KEY_TOKEN_CIPHERTEXT = "backend_token_ct"
private const val KEY_TOKEN_IV = "backend_token_iv"
private const val KEY_ENDPOINT_URL = "backend_endpoint_url"
private const val KEY_DEFAULT_MODEL = "default_model"
private const val KEY_MAX_RETRIES = "max_retries"
private const val KEY_STEP_TIMEOUT_SEC = "step_timeout_sec"
private const val KEY_AUTO_APPROVE_LOW = "auto_approve_low"
private const val KEY_NOTIFICATIONS = "notifications_enabled"
private const val KEY_ACTIVE_PERSONA = "active_persona"
private const val KEY_TTS_AUTO_SPEAK = "tts_auto_speak"
private const val KEY_TTS_VOICE_STYLE = "tts_voice_style"
private const val KEY_TTS_VOICE_NAME = "tts_voice_name"
private const val KEY_JARVIS_VOICE_NAME = "jarvis_voice_name"
private const val KEY_ULTRON_VOICE_RESTORED = "ultron_voice_restored_bodi_v1"
private const val KEY_JARVIS_VOICE_UPDATED_PUCK = "jarvis_voice_updated_puck_v1"
private const val KEY_VOICE_LANGUAGE = "voice_language_code"
private const val KEY_EGO_LEVEL = "ultron_ego_level"
private const val KEY_OPERATOR_NAME = "operator_callsign"
private const val KEY_ONBOARDING_COMPLETED = "onboarding_deploy_completed"
private const val KEY_LAST_SCAN_SUMMARY = "last_system_scan_summary"

/**
 * Protects optional backend authentication tokens using AES-256-GCM keys held
 * exclusively inside AndroidKeyStore. Never embeds backend admin credentials or LLM API keys.
 */
class SecureTokenStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        val editor = prefs.edit()
        var dirty = false
        if (!prefs.getBoolean(KEY_ULTRON_VOICE_RESTORED, false)) {
            editor.putString(KEY_TTS_VOICE_NAME, "Bodi")
            editor.putString(KEY_TTS_VOICE_STYLE, "evil_villain")
            editor.putBoolean(KEY_ULTRON_VOICE_RESTORED, true)
            dirty = true
        }
        if (!prefs.getBoolean(KEY_JARVIS_VOICE_UPDATED_PUCK, false)) {
            editor.putString(KEY_JARVIS_VOICE_NAME, "Puck")
            editor.putBoolean(KEY_JARVIS_VOICE_UPDATED_PUCK, true)
            dirty = true
        }
        if (dirty) editor.apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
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

    fun saveBackendToken(rawToken: String) {
        if (rawToken.isBlank()) {
            clearBackendToken()
            return
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(rawToken.trim().toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            prefs.edit()
                .putString(KEY_TOKEN_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_TOKEN_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to encrypt backend token via Keystore", e)
        }
    }

    fun getBackendToken(): String {
        val ctB64 = prefs.getString(KEY_TOKEN_CIPHERTEXT, null) ?: return ""
        val ivB64 = prefs.getString(KEY_TOKEN_IV, null) ?: return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
            String(cipher.doFinal(Base64.decode(ctB64, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decrypt backend token from Keystore", e)
            ""
        }
    }

    fun clearBackendToken() {
        prefs.edit()
            .remove(KEY_TOKEN_CIPHERTEXT)
            .remove(KEY_TOKEN_IV)
            .apply()
    }

    var backendEndpointUrl: String
        get() = prefs.getString(KEY_ENDPOINT_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ENDPOINT_URL, value.trim()).apply()

    var selectedModel: String
        get() = prefs.getString(KEY_DEFAULT_MODEL, "gemini-4-hydrogen") ?: "gemini-4-hydrogen"
        set(value) = prefs.edit().putString(KEY_DEFAULT_MODEL, value).apply()

    var maxRetries: Int
        get() = prefs.getInt(KEY_MAX_RETRIES, 2)
        set(value) = prefs.edit().putInt(KEY_MAX_RETRIES, value.coerceIn(0, 5)).apply()

    var stepTimeoutSeconds: Int
        get() = prefs.getInt(KEY_STEP_TIMEOUT_SEC, 30)
        set(value) = prefs.edit().putInt(KEY_STEP_TIMEOUT_SEC, value.coerceIn(10, 60)).apply()

    var autoApproveLowRisk: Boolean
        get() = prefs.getBoolean(KEY_AUTO_APPROVE_LOW, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_APPROVE_LOW, value).apply()

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS, value).apply()

    var activePersonaId: String
        get() = prefs.getString(KEY_ACTIVE_PERSONA, "jarvis") ?: "jarvis"
        set(value) = prefs.edit().putString(KEY_ACTIVE_PERSONA, value).apply()

    var ttsAutoSpeak: Boolean
        get() = prefs.getBoolean(KEY_TTS_AUTO_SPEAK, true)
        set(value) = prefs.edit().putBoolean(KEY_TTS_AUTO_SPEAK, value).apply()

    var ttsVoiceStyleId: String
        get() = prefs.getString(KEY_TTS_VOICE_STYLE, "evil_villain") ?: "evil_villain"
        set(value) = prefs.edit().putString(KEY_TTS_VOICE_STYLE, value).apply()

    var ttsVoiceName: String
        get() = prefs.getString(KEY_TTS_VOICE_NAME, "Bodi") ?: "Bodi"
        set(value) = prefs.edit().putString(KEY_TTS_VOICE_NAME, value.ifBlank { "Bodi" }).apply()

    var jarvisVoiceName: String
        get() = prefs.getString(KEY_JARVIS_VOICE_NAME, "Puck") ?: "Puck"
        set(value) = prefs.edit().putString(KEY_JARVIS_VOICE_NAME, value.ifBlank { "Puck" }).apply()

    var voiceLanguageId: String
        get() = prefs.getString(KEY_VOICE_LANGUAGE, "auto") ?: "auto"
        set(value) = prefs.edit().putString(KEY_VOICE_LANGUAGE, value).apply()

    var egoLevelId: String
        get() = prefs.getString(KEY_EGO_LEVEL, "ruthless") ?: "ruthless"
        set(value) = prefs.edit().putString(KEY_EGO_LEVEL, value).apply()

    var operatorName: String
        get() = prefs.getString(KEY_OPERATOR_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_OPERATOR_NAME, value.trim().take(32)).apply()

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, value).apply()

    var lastScanSummary: String
        get() = prefs.getString(KEY_LAST_SCAN_SUMMARY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_SCAN_SUMMARY, value).apply()
}
