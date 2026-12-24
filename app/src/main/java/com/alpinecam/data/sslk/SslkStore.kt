package com.alpinecam.data.sslk

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Inloggningen mot SSLK Pass. [token] är null när användaren inte är inloggad eller när
 * inloggningen har gått ut; adressen och användarnamnet finns kvar så att det går snabbt att logga in igen.
 */
data class SslkAccount(
    val baseUrl: String,
    val username: String,
    val token: String?,
    val loggedInAt: Long,
    val lastRiderSync: Long,
) {
    val loggedIn: Boolean get() = token != null
    val expiresAt: Long get() = loggedInAt + SESSION_DAYS * 86_400_000L

    companion object {
        /** SSLK Pass inloggning gäller i 30 dagar. */
        const val SESSION_DAYS = 30
    }
}

/** Sparas i appens privata inställningar (ingen säkerhetskopia, allowBackup=false). Lösenordet sparas aldrig. */
class SslkStore(context: Context) {
    private val prefs = context.getSharedPreferences("sslk", Context.MODE_PRIVATE)

    private val _account = MutableStateFlow(load())
    val account: StateFlow<SslkAccount> = _account.asStateFlow()

    private fun load() = SslkAccount(
        baseUrl = SslkRepository.normalizeUrl(prefs.getString(KEY_URL, null).orEmpty()),
        username = prefs.getString(KEY_USER, null).orEmpty(),
        token = prefs.getString(KEY_TOKEN, null),
        loggedInAt = prefs.getLong(KEY_LOGGED_IN_AT, 0),
        lastRiderSync = prefs.getLong(KEY_LAST_SYNC, 0),
    )

    fun client(): SslkClient? = account.value.token?.let { SslkClient(account.value.baseUrl, it) }

    fun saveLogin(baseUrl: String, username: String, token: String, now: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(KEY_URL, baseUrl)
            .putString(KEY_USER, username)
            .putString(KEY_TOKEN, token)
            .putLong(KEY_LOGGED_IN_AT, now)
            .apply()
        _account.value = load()
    }

    /** Loggar ut eller markerar att inloggningen har gått ut. */
    fun clearToken() {
        prefs.edit().remove(KEY_TOKEN).apply()
        _account.value = load()
    }

    fun setLastRiderSync(time: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_SYNC, time).apply()
        _account.value = load()
    }

    /** SSLK-id för hämtade pass som tränaren har raderat i appen och som inte ska hämtas igen. */
    var dismissedSessions: Set<String>
        get() = prefs.getStringSet(KEY_DISMISSED, null)?.toSet().orEmpty()
        set(value) = prefs.edit().putStringSet(KEY_DISMISSED, value).apply()

    private companion object {
        const val KEY_DISMISSED = "dismissed_sessions"
        const val KEY_URL = "base_url"
        const val KEY_USER = "username"
        const val KEY_TOKEN = "token"
        const val KEY_LOGGED_IN_AT = "logged_in_at"
        const val KEY_LAST_SYNC = "last_rider_sync"
    }
}
