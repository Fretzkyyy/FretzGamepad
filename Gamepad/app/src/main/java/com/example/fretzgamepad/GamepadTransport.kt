package com.example.fretzgamepad

import android.os.Handler
import android.os.Looper

object GamepadTransport {

    @Volatile
    private var externalListener: ((Boolean) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    val isConnected: Boolean
        get() = UsbGamepadServer.isConnected || WifiGamepadClient.isConnected

    val activeTransportName: String
        get() = when {
            WifiGamepadClient.isConnected -> "Wi-Fi (${WifiGamepadClient.connectedIp})"
            UsbGamepadServer.isConnected -> "USB ADB"
            else -> "Disconnected"
        }

    fun init() {
        UsbGamepadServer.setConnectionListener {
            notifyListener()
        }
        WifiGamepadClient.setConnectionListener {
            notifyListener()
        }
    }

    fun setConnectionListener(listener: ((Boolean) -> Unit)?) {
        externalListener = listener
        mainHandler.post {
            externalListener?.invoke(isConnected)
        }
    }

    private fun notifyListener() {
        mainHandler.post {
            externalListener?.invoke(isConnected)
        }
    }

    fun sendMessage(message: String) {
        if (WifiGamepadClient.isConnected) {
            WifiGamepadClient.sendMessage(message)
        } else {
            UsbGamepadServer.sendMessage(message)
        }
    }
}
