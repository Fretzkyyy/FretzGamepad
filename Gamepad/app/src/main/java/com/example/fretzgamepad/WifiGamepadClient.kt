package com.example.fretzgamepad

import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

object WifiGamepadClient {

    private const val TAG = "FretzWifi"

    @Volatile
    private var clientSocket: Socket? = null

    @Volatile
    private var writer: PrintWriter? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    var connectedIp: String? = null
        private set

    @Volatile
    private var connectionListener: ((Boolean) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    fun setConnectionListener(listener: ((Boolean) -> Unit)?) {
        connectionListener = listener
        mainHandler.post {
            connectionListener?.invoke(isConnected)
        }
    }

    private fun updateConnectionState(connected: Boolean, ip: String? = null) {
        if (isConnected == connected && connectedIp == ip) return

        isConnected = connected
        connectedIp = if (connected) ip else null

        mainHandler.post {
            connectionListener?.invoke(connected)
        }

        Log.i(TAG, "Wi-Fi Connection state: $connected (IP: $connectedIp)")
    }

    fun connect(ip: String, port: Int = 5000, onResult: ((Boolean, String?) -> Unit)? = null) {
        disconnect()

        executor.execute {
            try {
                Log.i(TAG, "Connecting to Wi-Fi receiver at $ip:$port...")
                val socket = Socket()
                socket.connect(InetSocketAddress(ip, port), 4000)

                val out = PrintWriter(socket.getOutputStream(), true)
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))

                val greeting = reader.readLine()
                if (greeting != null && greeting.startsWith("FRETZ_READY")) {
                    clientSocket = socket
                    writer = out
                    updateConnectionState(true, ip)

                    mainHandler.post {
                        onResult?.invoke(true, null)
                    }

                    // Reader loop to observe disconnects
                    Thread({
                        try {
                            while (isConnected && !socket.isClosed) {
                                val line = reader.readLine() ?: break
                                Log.i(TAG, "Wi-Fi Received: $line")
                            }
                        } catch (e: Exception) {
                            Log.i(TAG, "Wi-Fi Client read exception: ${e.message}")
                        } finally {
                            disconnect()
                        }
                    }, "FretzWifiReader").start()

                } else {
                    socket.close()
                    mainHandler.post {
                        onResult?.invoke(false, "Invalid greeting from receiver")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Wi-Fi connection failed to $ip:$port", e)
                mainHandler.post {
                    onResult?.invoke(false, e.message ?: "Connection failed")
                }
            }
        }
    }

    fun sendMessage(message: String) {
        executor.execute {
            try {
                val currentWriter = writer
                if (currentWriter != null && isConnected) {
                    currentWriter.println(message)
                    if (currentWriter.checkError()) {
                        Log.w(TAG, "Wi-Fi Failed to send: $message")
                        disconnect()
                    } else {
                        Log.i(TAG, "Wi-Fi Sent: $message")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error sending Wi-Fi message: $message", e)
                disconnect()
            }
        }
    }

    fun disconnect() {
        if (!isConnected && clientSocket == null) return
        Log.i(TAG, "Disconnecting Wi-Fi client...")

        updateConnectionState(false, null)

        try {
            clientSocket?.close()
        } catch (_: IOException) {}

        writer = null
        clientSocket = null
    }
}
