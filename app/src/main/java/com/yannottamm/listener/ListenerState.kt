package com.yannottamm.listener

import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

object ListenerState {
    private val connected = AtomicBoolean(false)

    @Volatile
    private var serviceRef: WeakReference<GoBizNotificationListenerService>? = null

    @Volatile
    private var listener: ((Boolean) -> Unit)? = null

    fun isConnected(): Boolean = connected.get()

    fun setConnected(value: Boolean) {
        connected.set(value)
        listener?.invoke(value)
    }

    fun attachService(service: GoBizNotificationListenerService) {
        serviceRef = WeakReference(service)
    }

    fun detachService(service: GoBizNotificationListenerService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
        }
    }

    fun getActiveService(): GoBizNotificationListenerService? = serviceRef?.get()

    fun setCallback(callback: ((Boolean) -> Unit)?) {
        listener = callback
    }
}
