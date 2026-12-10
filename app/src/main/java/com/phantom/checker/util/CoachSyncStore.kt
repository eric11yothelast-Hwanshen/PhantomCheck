package com.phantom.checker.util

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Stores the opt-in communication-coach connection and cursor on-device. */
object CoachSyncStore {
    private const val PREFS_NAME = "communication_coach_sync_secure"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_TOKEN = "access_token"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_SOURCES = "selected_sources"
    private const val KEY_CURSOR = "message_cursor"
    @Volatile private var cachedPrefs: SharedPreferences? = null

    @Suppress("DEPRECATION")
    private fun prefs(context: Context): SharedPreferences {
        cachedPrefs?.let { return it }
        return synchronized(this) {
            cachedPrefs ?: run {
                val appContext = context.applicationContext
                val masterKey = MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appContext,
                    PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                ).also { cachedPrefs = it }
            }
        }
    }

    fun baseUrl(context: Context): String = runCatching { prefs(context).getString(KEY_BASE_URL, "") ?: "" }.getOrDefault("")
    fun accessToken(context: Context): String = runCatching { prefs(context).getString(KEY_TOKEN, "") ?: "" }.getOrDefault("")
    fun isEnabled(context: Context): Boolean = runCatching { prefs(context).getBoolean(KEY_ENABLED, false) }.getOrDefault(false)
    fun selectedSources(context: Context): Set<String> = runCatching { prefs(context).getStringSet(KEY_SOURCES, emptySet())?.toSet() ?: emptySet() }.getOrDefault(emptySet())
    fun cursor(context: Context): Long = runCatching { prefs(context).getLong(KEY_CURSOR, 0L) }.getOrDefault(0L)

    fun setConnection(context: Context, url: String, token: String) {
        prefs(context).edit().putString(KEY_BASE_URL, url.trim().trimEnd('/'))
            .putString(KEY_TOKEN, token).putBoolean(KEY_ENABLED, false).apply()
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setSelectedSources(context: Context, sources: Set<String>) {
        prefs(context).edit().putStringSet(KEY_SOURCES, sources.toSet()).apply()
    }

    @Synchronized
    fun setCursor(context: Context, cursor: Long) {
        val securePrefs = prefs(context)
        securePrefs.edit().putLong(KEY_CURSOR, maxOf(securePrefs.getLong(KEY_CURSOR, 0L), cursor)).apply()
    }

    fun disconnect(context: Context) {
        prefs(context).edit().remove(KEY_TOKEN).remove(KEY_CURSOR).remove(KEY_SOURCES)
            .putBoolean(KEY_ENABLED, false).apply()
    }

    fun sourceKey(packageName: String, conversationKey: String): String = "$packageName\u001f$conversationKey"
}
