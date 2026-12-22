package com.yannottamm.listener

import android.content.Context
import org.json.JSONArray

object Prefs {
    private const val PREF_NAME = "yannottamm_listener_prefs"
    private const val KEY_API_URL = "api_url"
    private const val KEY_SECRET = "listener_secret"
    private const val KEY_ENABLED = "listener_enabled"
    private const val KEY_PACKAGES = "allowed_packages"
    private const val KEY_LOGS = "recent_logs"

    const val DEFAULT_PACKAGES = "com.gojek.resto,com.gojek.gobiz"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getApiUrl(ctx: Context): String =
        prefs(ctx).getString(KEY_API_URL, "https://api.domain-anda.com") ?: "https://api.domain-anda.com"

    fun setApiUrl(ctx: Context, url: String) {
        prefs(ctx).edit().putString(KEY_API_URL, url.trim().trimEnd('/')).apply()
    }

    fun getSecret(ctx: Context): String =
        prefs(ctx).getString(KEY_SECRET, "") ?: ""

    fun setSecret(ctx: Context, secret: String) {
        prefs(ctx).edit().putString(KEY_SECRET, secret.trim()).apply()
    }

    fun isEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getAllowedPackages(ctx: Context): Set<String> {
        val raw = prefs(ctx).getString(KEY_PACKAGES, DEFAULT_PACKAGES) ?: DEFAULT_PACKAGES
        return raw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun setAllowedPackages(ctx: Context, csv: String) {
        prefs(ctx).edit().putString(KEY_PACKAGES, csv.trim()).apply()
    }

    fun appendLog(ctx: Context, entry: String) {
        val current = getLogs(ctx).toMutableList()
        current.add(0, entry)
        val trimmed = current.take(30)
        val arr = JSONArray()
        trimmed.forEach { arr.put(it) }
        prefs(ctx).edit().putString(KEY_LOGS, arr.toString()).apply()
    }

    fun getLogs(ctx: Context): List<String> {
        val raw = prefs(ctx).getString(KEY_LOGS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
