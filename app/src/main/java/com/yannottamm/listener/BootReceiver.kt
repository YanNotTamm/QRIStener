package com.yannottamm.listener

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val appCtx = context.applicationContext
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(appCtx)
        if (appCtx.packageName in enabledPackages && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(appCtx, GoBizNotificationListenerService::class.java)
                )
            } catch (_: Exception) {
                // Ignore OEM-specific refusals
            }
        }

        if (Prefs.isEnabled(appCtx) && Prefs.isKeepAliveEnabled(appCtx)) {
            KeepAliveService.sync(appCtx)
        }
    }
}
