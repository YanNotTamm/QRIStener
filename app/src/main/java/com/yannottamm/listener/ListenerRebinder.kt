package com.yannottamm.listener

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Trik force-rebind ala Tasker/AutoNotification agar NotificationListenerService
 * langsung tersambung kembali di Huawei EMUI dan Android lama setelah install/update.
 */
object ListenerRebinder {
    fun forceRebind(context: Context): Boolean {
        val appCtx = context.applicationContext
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(appCtx)
        if (appCtx.packageName !in enabledPackages) return false

        val cn = ComponentName(appCtx, GoBizNotificationListenerService::class.java)
        val pm = appCtx.packageManager

        try {
            pm.setComponentEnabledSetting(
                cn,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            pm.setComponentEnabledSetting(
                cn,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (_: Exception) {
            // Continue to requestRebind fallback on API 24+
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                NotificationListenerService.requestRebind(cn)
            } catch (_: Exception) {
                // Ignore if system refuses rebind temporarily
            }
        }
        return true
    }
}
