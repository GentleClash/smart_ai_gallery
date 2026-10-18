package com.smartgallery.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.vaultDataStore by preferencesDataStore(name = "smart_gallery_vault_prefs")

/**
 * Biometric Private Vault Authentication Manager (FR-1.5).
 *
 * Supports hardware Fingerprint / 3D Face unlock via AndroidX BiometricPrompt
 * alongside a SHA-256 salted fallback PIN stored in DataStore.
 */
class VaultAuthManager(private val context: Context) {

    companion object {
        private val KEY_PIN_HASH = stringPreferencesKey("vault_pin_sha256")
        private const val PIN_SALT = "SmartAIGallery_OneUI_Vault_Salt_v1"
        private const val DEFAULT_FALLBACK_PIN = "2580"
    }

    val isCustomPinConfigured: Flow<Boolean> = context.vaultDataStore.data.map { prefs ->
        prefs[KEY_PIN_HASH] != null
    }

    fun canUseBiometrics(): Boolean {
        val biometricManager = BiometricManager.from(context)
        val result = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptBiometricUnlock(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFallbackToPin: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onFallbackToPin(errString.toString())
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Vault (.nomedia)")
            .setSubtitle("Verify identity to access zero-reindex private media & clusters")
            .setNegativeButtonText("Use Vault PIN")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            .build()

        BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
    }

    suspend fun verifyPin(inputPin: String): Boolean {
        val storedHash = context.vaultDataStore.data.first()[KEY_PIN_HASH]
            ?: hashPin(DEFAULT_FALLBACK_PIN)
        return hashPin(inputPin.trim()) == storedHash
    }

    suspend fun updateVaultPin(newPin: String) {
        if (newPin.length < 4) return
        context.vaultDataStore.edit { prefs ->
            prefs[KEY_PIN_HASH] = hashPin(newPin.trim())
        }
    }

    private fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$PIN_SALT:$pin".encodeToByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
