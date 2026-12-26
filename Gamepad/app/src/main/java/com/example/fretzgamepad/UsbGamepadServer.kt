
package com.example.fretzgamepad

import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

object UsbGamepadServer {

    private const val PORT = 5000
    private const val TAG = "FretzUSB"

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var serverThread: Thread? = null

    @Volatile
    private var clientSocket: Socket? = null

    @Volatile
    private var writer: PrintWriter? = null

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    private var connectionListener: ((Boolean) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    // Keep this executor alive so the server can restart.
    private val executor = Executors.newSingleThreadExecutor()

    fun setConnectionListener(listener: ((Boolean) -> Unit)?) {
        connectionListener = listener

        mainHandler.post {
            connectionListener?.invoke(isConnected)
        }
    }

    private fun updateConnectionState(connected: Boolean) {
        if (isConnected == connected) return

        isConnected = connected

        mainHandler.post {
            connectionListener?.invoke(connected)
        }

        Log.i(TAG, "Connection state: $connected")
    }

    @Synchronized
    fun start() {
        if (serverThread?.isAlive == true) return

        serverThread = Thread({
            runServer()
        }, "FretzUSBServer").apply {
            isDaemon = true
            start()
        }
    }

    private fun runServer() {
        var localServer: ServerSocket? = null

        try {
            val server = ServerSocket()
            localServer = server

            server.reuseAddress = true
            server.bind(
                InetSocketAddress(
                    InetAddress.getByName("127.0.0.1"),
                    PORT
                )
            )

            serverSocket = server

            Log.i(TAG, "Server listening on port $PORT")

            while (!server.isClosed) {
                var socket: Socket? = null

                try {
                    socket = server.accept()

                    Log.i(
                        TAG,
                        "Client connected: ${socket.remoteSocketAddress}"
                    )

                    clientSocket = socket

                    val out = PrintWriter(
                        socket.getOutputStream(),
                        true
                    )

                    writer = out
                    updateConnectionState(true)

                    out.println("FRETZ_READY")

                    val reader = BufferedReader(
                        InputStreamReader(socket.getInputStream())
                    )

                    while (true) {
                        val line = reader.readLine() ?: break

                        Log.i(TAG, "Received: $line")
                        out.println("RECEIVED:$line")

                        if (out.checkError()) break
                    }

                } catch (e: IOException) {
                    if (!server.isClosed) {
                        Log.i(TAG, "Client disconnected or error", e)
                    }
                } finally {
                    if (clientSocket === socket) {
                        writer = null
                        clientSocket = null
                    }

                    updateConnectionState(false)

                    try {
                        socket?.close()
                    } catch (_: IOException) {
                    }
                }
            }

        } catch (e: IOException) {
            if (localServer?.isClosed != true) {
                Log.e(TAG, "Server error", e)
            }

        } finally {
            updateConnectionState(false)

            writer = null

            try {
                clientSocket?.close()
            } catch (_: IOException) {
            }

            clientSocket = null

            try {
                localServer?.close()
            } catch (_: IOException) {
            }

            if (serverSocket === localServer) {
                serverSocket = null
            }

            synchronized(this) {
                if (serverThread === Thread.currentThread()) {
                    serverThread = null
                }
            }

            Log.i(TAG, "Server stopped")
        }
    }

    fun sendMessage(message: String) {
        executor.execute {
            try {
                val currentWriter = writer

                if (currentWriter != null && isConnected) {
                    currentWriter.println(message)

                    if (currentWriter.checkError()) {
                        Log.w(TAG, "Failed to send: $message")

                        try {
                            clientSocket?.close()
                        } catch (_: IOException) {
                        }
                    } else {
                        Log.i(TAG, "Sent: $message")
                    }

                } else {
                    Log.w(
                        TAG,
                        "No active connection. Message ignored: $message"
                    )
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error sending message: $message", e)
            }
        }
    }

    @Synchronized
    fun stop() {
        Log.i(TAG, "Stopping server...")

        updateConnectionState(false)

        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }

        try {
            clientSocket?.close()
        } catch (_: IOException) {
        }

        writer = null
        clientSocket = null

        // Do not shut down the executor.
        // It must remain available if the server starts again.
    }
}
