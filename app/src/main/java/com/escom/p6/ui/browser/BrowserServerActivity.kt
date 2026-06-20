package com.escom.p6.ui.browser

import android.content.*
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.escom.p6.R
import com.escom.p6.bluetooth.BluetoothService
import com.escom.p6.databinding.ActivityBrowserServerBinding
import com.escom.p6.bluetooth.CryptoHelper
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPOutputStream

/**
 * Ejercicio 3 – Navegador Bluetooth: SERVIDOR (Dispositivo A).
 * Comparte Internet con el cliente vía Bluetooth.
 * Implementa caché y compresión GZIP real.
 */
class BrowserServerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBrowserServerBinding
    private var btService: BluetoothService? = null
    private val responseCache = mutableMapOf<String, ByteArray>()

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            btService = (service as BluetoothService.LocalBinder).getService()
            btService?.stateChangedCallback = { state -> runOnUiThread { updateConnectionStatus(state) } }
            btService?.dataReceivedCallback = { data -> handleClientRequest(data) }
            btService?.startServer(BluetoothService.UUID_BROWSER)
        }
        override fun onServiceDisconnected(name: ComponentName) { btService = null }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserServerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.browser_server_mode)

        setupButtons()
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, BluetoothService::class.java)
        startService(intent)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        super.onStop()
        unbindService(serviceConnection)
    }

    private fun setupButtons() {
        binding.btnStartListening.setOnClickListener {
            btService?.startServer(BluetoothService.UUID_BROWSER)
            binding.tvServerStatus.text = getString(R.string.browser_server_waiting)
            binding.btnStartListening.isEnabled = false
        }
        binding.btnClearCache.setOnClickListener {
            responseCache.clear()
            logActivity("Caché limpiado")
            binding.tvCacheCount.text = "Caché: 0 entradas"
        }
    }

    private fun handleClientRequest(data: ByteArray) {
        val request = String(data).trim()
        if (!request.startsWith("GET:")) return

        val url = request.removePrefix("GET:").trim()
        runOnUiThread { logActivity("Solicitud: $url") }

        // Servir desde caché si existe
        responseCache[url]?.let { cached ->
            runOnUiThread { logActivity("Desde caché: $url (${cached.size} bytes)") }
            btService?.send(cached)
            return
        }

        Thread {
            val response = fetchUrl(url)
            runOnUiThread { logActivity("Respuesta: ${response.size} bytes → enviando") }

            // Guardar en caché (máx 20 entradas)
            if (responseCache.size >= 20) responseCache.remove(responseCache.keys.first())
            responseCache[url] = response
            runOnUiThread { binding.tvCacheCount.text = "Caché: ${responseCache.size} entradas" }

            btService?.send(response)
        }.start()
    }

    /**
     * Descarga la URL y comprime la respuesta con GZIP para reducir
     * el volumen de datos transferidos por Bluetooth.
     */
    private fun fetchUrl(urlString: String): ByteArray {
        return try {
            val normalized = if (urlString.startsWith("http")) urlString else "https://$urlString"
            val conn = URL(normalized).openConnection() as HttpURLConnection
            conn.apply {
                requestMethod   = "GET"
                connectTimeout  = 10_000
                readTimeout     = 15_000
                setRequestProperty("Accept", "text/html,text/plain")
                setRequestProperty("User-Agent", "P6-ESCOM-Browser/1.0")
                instanceFollowRedirects = true
            }

            val statusCode = conn.responseCode
            val rawContent = conn.inputStream.readBytes()
            conn.disconnect()

            // Comprimir con GZIP antes de enviar
            val compressed = gzip(rawContent)
            // Cifrar con AES después de comprimir
            val encrypted = CryptoHelper.encrypt(compressed)
            val header = "HTTP:$statusCode:${encrypted.size}:gzip+aes\n".toByteArray()
            runOnUiThread {
                logActivity("Compresión+cifrado: ${rawContent.size}B → ${encrypted.size}B " +
                    "(${"%.0f".format((1 - encrypted.size.toFloat() / rawContent.size) * 100)}% reducción neta)")
            }
            header + encrypted

        } catch (e: Exception) {
            runOnUiThread { logActivity("Error: ${e.message}") }
            "ERROR:${e.message ?: "Error desconocido"}".toByteArray()
        }
    }

    private fun gzip(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    private fun updateConnectionStatus(state: Int) {
        val (text, color) = when (state) {
            BluetoothService.STATE_NONE       -> "Desconectado"      to getColor(R.color.bt_disconnected)
            BluetoothService.STATE_LISTEN     -> "Esperando cliente…" to getColor(R.color.sensor_warning)
            BluetoothService.STATE_CONNECTING -> "Conectando…"        to getColor(R.color.sensor_warning)
            BluetoothService.STATE_CONNECTED  -> {
                binding.btnStartListening.isEnabled = false
                "Cliente conectado ✓" to getColor(R.color.bt_connected)
            }
            else -> "—" to getColor(R.color.gray_medium)
        }
        binding.tvServerStatus.text = text
        binding.tvServerStatus.setTextColor(color)

        when (state) {
            BluetoothService.STATE_CONNECTED ->
                Toast.makeText(this, "¡Cliente conectado! Listo para procesar solicitudes.", Toast.LENGTH_SHORT).show()
            BluetoothService.STATE_NONE ->
                Toast.makeText(this, "Cliente desconectado", Toast.LENGTH_SHORT).show()
        }
    }

    private fun logActivity(message: String) {
        val ts = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date())
        val current = binding.tvActivityLog.text.toString()
        binding.tvActivityLog.text = "[$ts] $message\n$current"
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}
