package com.yannottamm.listener

import java.util.concurrent.atomic.AtomicBoolean

object ListenerState {
    private val connected = AtomicBoolean(false)

    @Volatile
    private var listener: ((Boolean) -> Unit)? = null

    fun isConnected(): Boolean = connected.get()

    fun setConnected(value: Boolean) {
        connected.set(value)
        listener?.invoke(value)
    }

    fun setCallback(callback: ((Boolean) -> Unit)?) {
        listener = callback
    }
}
