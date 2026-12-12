package com.example.autoiprotator.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class OpenVpnCredentialStatus(
    val hasCredentials: Boolean,
    val maskedUsername: String
)

/**
 * Android Keystore-backed encrypted credential storage.
 * Passwords are NEVER returned to UI layers, NEVER logged, and NEVER embedded in source/resources.
 */
class CredentialManager(context: Context) {

    private val appContext = context.applicationContext

    private val encryptedPrefs: SharedPreferences? by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrNull()
    }

    @Synchronized
    fun saveOpenVpnCredentials(username: String, password: String): Result<OpenVpnCredentialStatus> =
        runCatching {
            val cleanUser = username.trim()
            val cleanPass = password.trim()
            require(cleanUser.isNotBlank()) { "Username cannot be empty." }
            require(cleanPass.isNotBlank()) { "Password cannot be empty." }
            val prefs = checkNotNull(encryptedPrefs) {
                "Android Keystore encrypted storage is unavailable on this device."
            }
            prefs.edit()
                .putString(KEY_OVPN_USER, cleanUser)
                .putString(KEY_OVPN_PASS, cleanPass)
                .apply()
            getOpenVpnCredentialStatus()
        }

    @Synchronized
    fun importFromCredentialText(rawText: String): Result<OpenVpnCredentialStatus> =
        runCatching {
            val parsed = parseCredentialsText(rawText)
                ?: throw IllegalArgumentException(
                    "Invalid credential format. Expected username/password lines."
                )
            saveOpenVpnCredentials(parsed.first, parsed.second).getOrThrow()
        }

    @Synchronized
    fun getOpenVpnCredentialsInternal(): Pair<String, String>? {
        val prefs = encryptedPrefs ?: return null
        val user = prefs.getString(KEY_OVPN_USER, null)?.trim().orEmpty()
        val pass = prefs.getString(KEY_OVPN_PASS, null)?.trim().orEmpty()
        if (user.isBlank() || pass.isBlank()) return null
        return user to pass
    }

    @Synchronized
    fun getOpenVpnCredentialStatus(): OpenVpnCredentialStatus {
        val creds = getOpenVpnCredentialsInternal() ?: return OpenVpnCredentialStatus(
            hasCredentials = false,
            maskedUsername = ""
        )
        return OpenVpnCredentialStatus(
            hasCredentials = true,
            maskedUsername = maskUsername(creds.first)
        )
    }

    @Synchronized
    fun clearOpenVpnCredentials(): OpenVpnCredentialStatus {
        encryptedPrefs?.edit()
            ?.remove(KEY_OVPN_USER)
            ?.remove(KEY_OVPN_PASS)
            ?.apply()
        return OpenVpnCredentialStatus(hasCredentials = false, maskedUsername = "")
    }

    @Synchronized
    fun saveWorkerBearerToken(token: String) {
        val prefs = encryptedPrefs ?: return
        val clean = token.trim()
        if (clean.isBlank()) {
            prefs.edit().remove(KEY_WORKER_TOKEN).apply()
        } else {
            prefs.edit().putString(KEY_WORKER_TOKEN, clean).apply()
        }
    }

    @Synchronized
    fun getWorkerBearerToken(): String =
        encryptedPrefs?.getString(KEY_WORKER_TOKEN, "")?.trim().orEmpty()

    companion object {
        private const val PREFS_FILE = "ultra_vpn_keystore_secrets"
        private const val KEY_OVPN_USER = "ovpn_username"
        private const val KEY_OVPN_PASS = "ovpn_password"
        private const val KEY_WORKER_TOKEN = "worker_bearer_token"

        fun maskUsername(username: String): String {
            if (username.length <= 2) return "**"
            return username.take(2) + "*".repeat((username.length - 2).coerceAtMost(6))
        }

        /**
         * Parses credential files formatted as:
         * 1) `username-xxx` / `password-yyy` (repository openbook id pass.txt format)
         * 2) `username=xxx` / `password=yyy` or `username: xxx` / `password: yyy`
         * 3) Standard 2-line OpenVPN auth-user-pass file
         */
        fun parseCredentialsText(rawText: String): Pair<String, String>? {
            val lines = rawText.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
            if (lines.isEmpty()) return null

            var username: String? = null
            var password: String? = null

            for (line in lines) {
                when {
                    line.startsWith("username-", ignoreCase = true) ->
                        username = line.substringAfter("-").trim()
                    line.startsWith("password-", ignoreCase = true) ->
                        password = line.substringAfter("-").trim()
                    line.startsWith("username=", ignoreCase = true) ->
                        username = line.substringAfter("=").trim()
                    line.startsWith("password=", ignoreCase = true) ->
                        password = line.substringAfter("=").trim()
                    line.startsWith("username:", ignoreCase = true) ->
                        username = line.substringAfter(":").trim()
                    line.startsWith("password:", ignoreCase = true) ->
                        password = line.substringAfter(":").trim()
                }
            }

            if (!username.isNullOrBlank() && !password.isNullOrBlank()) {
                return username to password
            }

            if (lines.size >= 2 &&
                !lines[0].contains(" ") &&
                !lines[1].contains(" ")
            ) {
                return lines[0] to lines[1]
            }

            return null
        }
    }
}
