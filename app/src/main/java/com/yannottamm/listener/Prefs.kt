package com.yannottamm.listener

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

object Prefs {
    const val PREF_NAME = "yannottamm_listener_prefs"
    const val KEY_LOGS = "recent_logs"
    private const val KEY_API_URL = "api_url"
    private const val KEY_SECRET = "listener_secret"
    private const val KEY_ENABLED = "listener_enabled"
    private const val KEY_STRICT_FILTER = "strict_payment_filter"
    private const val KEY_KEEP_ALIVE = "keep_alive_enabled"
    private const val KEY_PACKAGES = "allowed_packages"
    private const val KEY_SEEN_HASHES = "seen_event_hashes"

    const val DEFAULT_API_URL = "https://api.domain-anda.com"
    const val DEFAULT_PACKAGES = "com.gojek.resto,com.gojek.gobiz,com.gojek.gopaymerchant,id.dana"
    private const val MAX_LOGS = 40
    private const val MAX_SEEN_HASHES = 50

    private val lock = Any()

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getApiUrl(ctx: Context): String =
        prefs(ctx).getString(KEY_API_URL, DEFAULT_API_URL) ?: DEFAULT_API_URL

    fun setApiUrl(ctx: Context, url: String) {
        prefs(ctx).edit().putString(KEY_API_URL, url.trim().trimEnd('/')).apply()
    }

    fun getSecret(ctx: Context): String {
        val raw = prefs(ctx).getString(KEY_SECRET, "") ?: ""
        if (raw.isEmpty()) return ""
        val plain = SecretCrypto.decrypt(ctx, raw)
        if (plain.isNotEmpty() && !SecretCrypto.isEncryptedFormat(raw)) {
            setSecret(ctx, plain)
        }
        return plain
    }

    fun setSecret(ctx: Context, secret: String) {
        val clean = secret.trim()
        val stored = if (clean.isEmpty()) "" else SecretCrypto.encrypt(ctx, clean)
        prefs(ctx).edit().putString(KEY_SECRET, stored).apply()
    }

    fun isEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isStrictFilterEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_STRICT_FILTER, true)

    fun setStrictFilterEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_STRICT_FILTER, enabled).apply()
    }

    fun isKeepAliveEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_KEEP_ALIVE, false)

    fun setKeepAliveEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
    }

    fun getAllowedPackages(ctx: Context): Set<String> {
        val raw = prefs(ctx).getString(KEY_PACKAGES, DEFAULT_PACKAGES) ?: DEFAULT_PACKAGES
        return raw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun setAllowedPackages(ctx: Context, csv: String) {
        val normalized = csv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(",")
        prefs(ctx).edit().putString(KEY_PACKAGES, normalized).apply()
    }

    fun appendLog(ctx: Context, entry: String) {
        synchronized(lock) {
            val current = getLogsUnsafe(ctx).toMutableList()
            current.add(0, entry)
            val trimmed = current.take(MAX_LOGS)
            val arr = JSONArray()
            trimmed.forEach { arr.put(it) }
            prefs(ctx).edit().putString(KEY_LOGS, arr.toString()).apply()
        }
    }

    fun getLogs(ctx: Context): List<String> {
        synchronized(lock) {
            return getLogsUnsafe(ctx)
        }
    }

    fun clearLogs(ctx: Context) {
        synchronized(lock) {
            prefs(ctx).edit().putString(KEY_LOGS, "[]").apply()
        }
    }

    /**
     * Menyimpan event_hash ke ring buffer lokal (50 entri terakhir) dan mengembalikan true jika baru.
     */
    fun markHashSeenIfNew(ctx: Context, hash: String): Boolean {
        synchronized(lock) {
            val raw = prefs(ctx).getString(KEY_SEEN_HASHES, "[]") ?: "[]"
            val list = try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }.toMutableList()
            } catch (_: Exception) {
                mutableListOf()
            }
            if (hash in list) return false
            list.add(0, hash)
            val trimmed = list.take(MAX_SEEN_HASHES)
            val out = JSONArray()
            trimmed.forEach { out.put(it) }
            prefs(ctx).edit().putString(KEY_SEEN_HASHES, out.toString()).apply()
            return true
        }
    }

    fun registerOnChangeListener(ctx: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(ctx).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterOnChangeListener(ctx: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(ctx).unregisterOnSharedPreferenceChangeListener(listener)
    }

    private fun getLogsUnsafe(ctx: Context): List<String> {
        val raw = prefs(ctx).getString(KEY_LOGS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
