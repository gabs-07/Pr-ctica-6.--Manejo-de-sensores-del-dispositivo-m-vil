package com.escom.p6.bluetooth

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.escom.p6.R
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Servicio en primer plano para manejar conexiones Bluetooth.
 *
 * Arquitectura cliente-servidor:
 * - Servidor: acepta conexiones entrantes (AcceptThread)
 * - Cliente: conecta a un servidor (ConnectThread)
 * - Comunicación bidireccional: ConnectedThread lee/escribe datos
 *
 * Usado por Ejercicio 2 (transferencia de archivos) y Ejercicio 3 (navegador).
 */
class BluetoothService : Service() {

    companion object {
        private const val TAG = "BluetoothService"
        const val APP_NAME = "P6_ESCOM_BT"

        // UUID únicos para la aplicación (generados aleatoriamente)
        val UUID_TRANSFER: UUID = UUID.fromString("fa87c0d0-afac-11de-8a39-0800200c9a66")
        val UUID_BROWSER:  UUID = UUID.fromString("8ce255c0-200a-11e0-ac64-0800200c9a77")

        // Mensajes broadcast
        const val ACTION_STATE_CHANGED    = "com.escom.p6.BT_STATE"
        const val ACTION_DATA_RECEIVED    = "com.escom.p6.BT_DATA"
        const val ACTION_CONNECTION_ERROR = "com.escom.p6.BT_ERROR"
        const val EXTRA_STATE   = "state"
        const val EXTRA_DATA    = "data"
        const val EXTRA_MESSAGE = "message"

        // Estados
        const val STATE_NONE        = 0
        const val STATE_LISTEN      = 1
        const val STATE_CONNECTING  = 2
        const val STATE_CONNECTED   = 3

        private const val NOTIF_CHANNEL = "bt_service_channel"
        private const val NOTIF_ID      = 1001
    }

    private val binder = LocalBinder()
    private val bluetoothAdapter = BluetoothAdapter.getDefaultAdapter()

    private var acceptThread:    AcceptThread?    = null
    private var connectThread:   ConnectThread?   = null
    private var connectedThread: ConnectedThread? = null

    var connectionState = STATE_NONE
        private set

    var dataReceivedCallback: ((ByteArray) -> Unit)? = null
    var stateChangedCallback: ((Int) -> Unit)? = null

    // ──────── Binder ────────
    inner class LocalBinder : Binder() {
        fun getService(): BluetoothService = this@BluetoothService
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("Servicio Bluetooth activo"))
    }

    // ──────── API pública ────────

    /** Inicia modo servidor: espera conexión entrante */
    @Synchronized
    fun startServer(serviceUUID: UUID = UUID_TRANSFER) {
        cancelAllThreads()
        acceptThread = AcceptThread(serviceUUID).also { it.start() }
        setState(STATE_LISTEN)
        updateNotification("Esperando conexión…")
    }

    /** Inicia conexión hacia un dispositivo remoto */
    @Synchronized
    fun connectToDevice(device: BluetoothDevice, serviceUUID: UUID = UUID_TRANSFER) {
        cancelAllThreads()
        connectThread = ConnectThread(device, serviceUUID).also { it.start() }
        setState(STATE_CONNECTING)
        updateNotification("Conectando a ${device.name}…")
    }

    /** Envía datos al dispositivo conectado */
    fun send(data: ByteArray) {
        connectedThread?.write(data) ?: Log.w(TAG, "No hay conexión activa")
    }

    /** Cierra todas las conexiones */
    @Synchronized
    fun stopAll() {
        cancelAllThreads()
        setState(STATE_NONE)
    }

    // ──────── Manejo de conexión establecida ────────
    @Synchronized
    private fun onConnected(socket: BluetoothSocket, deviceName: String) {
        cancelAllThreads()
        connectedThread = ConnectedThread(socket).also { it.start() }
        setState(STATE_CONNECTED)
        updateNotification("Conectado a $deviceName")
    }

    private fun setState(state: Int) {
        connectionState = state
        stateChangedCallback?.invoke(state)
        sendBroadcast(Intent(ACTION_STATE_CHANGED).putExtra(EXTRA_STATE, state))
    }

    private fun cancelAllThreads() {
        acceptThread?.cancel();    acceptThread    = null
        connectThread?.cancel();   connectThread   = null
        connectedThread?.cancel(); connectedThread = null
    }

    // ──────── Hilo: Servidor ────────
    private inner class AcceptThread(serviceUUID: UUID) : Thread() {
        private val serverSocket: BluetoothServerSocket? by lazy {
            try {
                bluetoothAdapter?.listenUsingRfcommWithServiceRecord(APP_NAME, serviceUUID)
            } catch (e: IOException) {
                Log.e(TAG, "AcceptThread socket failed", e)
                null
            }
        }

        override fun run() {
            var socket: BluetoothSocket?
            while (connectionState != STATE_CONNECTED) {
                socket = try {
                    serverSocket?.accept()
                } catch (e: IOException) {
                    Log.e(TAG, "AcceptThread accept failed", e)
                    break
                }
                socket?.let {
                    synchronized(this@BluetoothService) {
                        when (connectionState) {
                            STATE_LISTEN, STATE_CONNECTING ->
                                onConnected(it, it.remoteDevice.name ?: "Desconocido")
                            STATE_NONE, STATE_CONNECTED -> {
                                try { it.close() } catch (e: IOException) { }
                            }
                        }
                    }
                }
            }
        }

        fun cancel() {
            try { serverSocket?.close() } catch (e: IOException) { Log.e(TAG, "AcceptThread close failed", e) }
        }
    }

    // ──────── Hilo: Cliente ────────
    private inner class ConnectThread(
        private val device: BluetoothDevice,
        serviceUUID: UUID
    ) : Thread() {
        private val socket: BluetoothSocket? by lazy {
            try {
                device.createRfcommSocketToServiceRecord(serviceUUID)
            } catch (e: IOException) {
                Log.e(TAG, "ConnectThread socket failed", e)
                null
            }
        }

        override fun run() {
            bluetoothAdapter?.cancelDiscovery()
            try {
                socket?.connect()
            } catch (e: IOException) {
                try { socket?.close() } catch (e2: IOException) { }
                sendBroadcast(
                    Intent(ACTION_CONNECTION_ERROR)
                        .putExtra(EXTRA_MESSAGE, "No se pudo conectar a ${device.name}")
                )
                setState(STATE_NONE)
                return
            }
            onConnected(socket!!, device.name ?: "Desconocido")
        }

        fun cancel() {
            try { socket?.close() } catch (e: IOException) { Log.e(TAG, "ConnectThread close failed", e) }
        }
    }

    // ──────── Hilo: Comunicación bidireccional ────────
    private inner class ConnectedThread(private val socket: BluetoothSocket) : Thread() {
        private val inputStream: InputStream  = socket.inputStream
        private val outputStream: OutputStream = socket.outputStream

        override fun run() {
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (true) {
                bytesRead = try {
                    inputStream.read(buffer)
                } catch (e: IOException) {
                    Log.e(TAG, "Disconnected", e)
                    setState(STATE_NONE)
                    sendBroadcast(Intent(ACTION_CONNECTION_ERROR).putExtra(EXTRA_MESSAGE, "Conexión perdida"))
                    updateNotification("Desconectado")
                    break
                }
                val data = buffer.copyOf(bytesRead)
                dataReceivedCallback?.invoke(data)
                sendBroadcast(Intent(ACTION_DATA_RECEIVED).putExtra(EXTRA_DATA, data))
            }
        }

        fun write(bytes: ByteArray) {
            try {
                outputStream.write(bytes)
                outputStream.flush()
            } catch (e: IOException) {
                Log.e(TAG, "Write failed", e)
            }
        }

        fun cancel() {
            try { socket.close() } catch (e: IOException) { Log.e(TAG, "ConnectedThread close failed", e) }
        }
    }

    // ──────── Notificación de primer plano ────────
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIF_CHANNEL,
                "Bluetooth Service",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String) =
        NotificationCompat.Builder(this, NOTIF_CHANNEL)
            .setContentTitle("P6 ESCOM – Bluetooth")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildNotification(text))
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAll()
    }
}
