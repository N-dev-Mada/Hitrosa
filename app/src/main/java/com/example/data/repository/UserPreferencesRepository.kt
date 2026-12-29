package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.crypto.CryptoSecurity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "carnet_pro_preferences")

data class SecurityPreferences(
    val isPinEnabled: Boolean = false,
    val pinStoredValue: String = "",
    val isFingerprintEnabled: Boolean = false,
    val isFaceAuthEnabled: Boolean = false,
    val faceTemplateSerialized: String = "",
    val isPinConfigured: Boolean = false,
    val pinLength: Int = 4
) {
    val isFaceConfigured: Boolean
        get() = faceTemplateSerialized.isNotBlank()
}

class UserPreferencesRepository(private val context: Context) {

    companion object {
        val KEY_SHOP_NAME = stringPreferencesKey("key_shop_name")
        val KEY_CURRENCY = stringPreferencesKey("key_currency")
        val KEY_SHOP_PHONE = stringPreferencesKey("key_shop_phone")
        val KEY_SHOP_FACEBOOK = stringPreferencesKey("key_shop_facebook")
        val KEY_SHOP_LOGO_URI = stringPreferencesKey("key_shop_logo_uri")
        val KEY_SECURITY_PIN_ENABLED = booleanPreferencesKey("key_security_pin_enabled")
        val KEY_SECURITY_PIN = stringPreferencesKey("key_security_pin")
        val KEY_SECURITY_PIN_HASH = stringPreferencesKey("key_security_pin_hash")
        val KEY_SECURITY_PIN_LENGTH = intPreferencesKey("key_security_pin_length")
        val KEY_FINGERPRINT_ENABLED = booleanPreferencesKey("key_fingerprint_enabled")
        val KEY_FACE_AUTH_ENABLED = booleanPreferencesKey("key_face_auth_enabled")
        val KEY_FACE_TEMPLATE = stringPreferencesKey("key_face_template")
        val KEY_DARK_MODE = booleanPreferencesKey("key_dark_mode")
        val KEY_INITIAL_CLEAN_DONE = booleanPreferencesKey("key_initial_clean_done_v2")
        val KEY_CIN_REQUIRED = booleanPreferencesKey("key_cin_required")

        const val DEFAULT_SHOP_NAME = "Hitrosako"
        const val DEFAULT_CURRENCY = "Ar"
        private const val THEME_CACHE_PREFS = "hitrosa_theme_cache"
        private const val THEME_CACHE_KEY = "theme_mode"

        fun readCachedDarkMode(context: Context): Boolean? {
            return when (
                context.getSharedPreferences(THEME_CACHE_PREFS, Context.MODE_PRIVATE)
                    .getString(THEME_CACHE_KEY, null)
            ) {
                "dark" -> true
                "light" -> false
                else -> null
            }
        }
    }

    private val dataStore = context.dataStore

    val shopName: Flow<String> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[KEY_SHOP_NAME]?.takeIf { it.isNotBlank() } ?: DEFAULT_SHOP_NAME
        }

    val currency: Flow<String> = flowOf(DEFAULT_CURRENCY)

    val shopPhone: Flow<String> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[KEY_SHOP_PHONE] ?: ""
        }

    val shopFacebook: Flow<String> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[KEY_SHOP_FACEBOOK] ?: ""
        }

    val shopLogoUri: Flow<String?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[KEY_SHOP_LOGO_URI]
        }

    val isDarkMode: Flow<Boolean?> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[KEY_DARK_MODE]
        }

    val isCinRequired: Flow<Boolean> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[KEY_CIN_REQUIRED] ?: true
        }

    val securityPreferences: Flow<SecurityPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val hash = preferences[KEY_SECURITY_PIN_HASH].orEmpty()
            val legacyPin = preferences[KEY_SECURITY_PIN].orEmpty()
            val stored = hash.ifBlank { legacyPin }
            val configured = hash.length == 64 || legacyPin.length in 4..6
            val storedLength = preferences[KEY_SECURITY_PIN_LENGTH]
            val pinLength = when {
                storedLength != null && storedLength in 4..6 -> storedLength
                legacyPin.length in 4..6 -> legacyPin.length
                else -> 4
            }
            val enabled = (preferences[KEY_SECURITY_PIN_ENABLED] ?: false) && configured
            val faceTemplate = preferences[KEY_FACE_TEMPLATE].orEmpty()
            val faceEnabled = (preferences[KEY_FACE_AUTH_ENABLED] ?: false) && enabled && faceTemplate.isNotBlank()
            val fingerprintEnabled = (preferences[KEY_FINGERPRINT_ENABLED] ?: false) && enabled
            SecurityPreferences(
                isPinEnabled = enabled,
                pinStoredValue = stored,
                isFingerprintEnabled = fingerprintEnabled,
                isFaceAuthEnabled = faceEnabled,
                faceTemplateSerialized = faceTemplate,
                isPinConfigured = configured,
                pinLength = pinLength
            )
        }

    val isSecurityPinEnabled: Flow<Boolean> = securityPreferences.map { it.isPinEnabled }

    val securityPin: Flow<String> = securityPreferences.map { it.pinStoredValue }

    val isInitialCleanDone: Flow<Boolean> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[KEY_INITIAL_CLEAN_DONE] ?: false
        }

    suspend fun markInitialCleanDone() {
        dataStore.edit { preferences ->
            preferences[KEY_INITIAL_CLEAN_DONE] = true
        }
    }

    suspend fun updateShopSettings(name: String, phone: String, facebook: String = "") {
        dataStore.edit { preferences ->
            val trimmedName = name.trim()
            if (trimmedName.isEmpty()) {
                preferences.remove(KEY_SHOP_NAME)
            } else {
                preferences[KEY_SHOP_NAME] = trimmedName
            }
            preferences.remove(KEY_CURRENCY)
            preferences[KEY_SHOP_PHONE] = phone.trim()
            preferences[KEY_SHOP_FACEBOOK] = facebook.trim()
        }
    }

    suspend fun updateShopLogo(logoUri: String?) {
        dataStore.edit { preferences ->
            if (logoUri != null) {
                preferences[KEY_SHOP_LOGO_URI] = logoUri
            } else {
                preferences.remove(KEY_SHOP_LOGO_URI)
            }
        }
    }

    suspend fun setSecurityPin(pin: String) {
        dataStore.edit { preferences ->
            if (pin.isNotBlank()) {
                preferences[KEY_SECURITY_PIN_HASH] = CryptoSecurity.hashPin(pin)
                preferences[KEY_SECURITY_PIN_LENGTH] = pin.length.coerceIn(4, 6)
                preferences.remove(KEY_SECURITY_PIN)
                preferences[KEY_SECURITY_PIN_ENABLED] = true
            } else {
                preferences.remove(KEY_SECURITY_PIN_HASH)
                preferences.remove(KEY_SECURITY_PIN)
                preferences.remove(KEY_SECURITY_PIN_LENGTH)
                preferences[KEY_SECURITY_PIN_ENABLED] = false
                preferences[KEY_FINGERPRINT_ENABLED] = false
                preferences[KEY_FACE_AUTH_ENABLED] = false
            }
        }
    }

    suspend fun setSecurityPinEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_SECURITY_PIN_ENABLED] = enabled
            if (!enabled) {
                preferences[KEY_FINGERPRINT_ENABLED] = false
                preferences[KEY_FACE_AUTH_ENABLED] = false
            }
        }
    }

    suspend fun enrollFaceTemplate(templateSerialized: String) {
        dataStore.edit { preferences ->
            if (templateSerialized.isNotBlank()) {
                preferences[KEY_FACE_TEMPLATE] = templateSerialized
                preferences[KEY_FACE_AUTH_ENABLED] = true
            }
        }
    }

    suspend fun setFaceAuthEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_FACE_AUTH_ENABLED] = enabled
        }
    }

    suspend fun setFingerprintEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_FINGERPRINT_ENABLED] = enabled
        }
    }

    suspend fun clearFaceTemplate() {
        dataStore.edit { preferences ->
            preferences.remove(KEY_FACE_TEMPLATE)
            preferences[KEY_FACE_AUTH_ENABLED] = false
        }
    }

    suspend fun setDarkMode(dark: Boolean) {
        context.getSharedPreferences(THEME_CACHE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(THEME_CACHE_KEY, if (dark) "dark" else "light")
            .apply()
        dataStore.edit { preferences ->
            preferences[KEY_DARK_MODE] = dark
        }
    }

    suspend fun setCinRequired(required: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_CIN_REQUIRED] = required
        }
    }

    suspend fun clearAllPreferences() {
        context.getSharedPreferences(THEME_CACHE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(THEME_CACHE_KEY)
            .apply()
        dataStore.edit { preferences ->
            preferences.clear()
            preferences[KEY_INITIAL_CLEAN_DONE] = true
        }
    }
}
