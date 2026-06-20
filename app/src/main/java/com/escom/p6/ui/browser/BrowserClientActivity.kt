package com.escom.p6.ui.browser

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.*
import android.os.Bundle
import android.os.IBinder
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.escom.p6.MainActivity
import com.escom.p6.R
import com.escom.p6.bluetooth.BluetoothService
import com.escom.p6.databinding.ActivityBrowserClientBinding
import com.escom.p6.bluetooth.CryptoHelper
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

/**
 * Ejercicio 3 – Navegador Bluetooth: CLIENTE (Dispositivo B).
 * Este dispositivo NO tiene conexión a Internet.
 * Recibe y descomprime el contenido enviado por el servidor.
 */
class BrowserClientActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBrowserClientBinding
    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var btService: BluetoothService? = null
    private var isIncognito = false

    private val navigationHistory = mutableListOf<String>()
    private var historyIndex = -1
    private val bookmarks = mutableListOf<String>()

    // Estado de recepción de respuesta del servidor
    private val receiveChunks = mutableListOf<ByteArray>()
    private var expectedBodySize = 0          // tamaño comprimido (bytes que realmente llegan por BT)
    private var receivedBodyBytes = 0
    private var bodyIsGzip      = false
    private var bodyIsEncrypted = false
    private var expectedStatus = 200
    private var waitingForBody = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            btService = (service as BluetoothService.LocalBinder).getService()
            btService?.stateChangedCallback = { state -> runOnUiThread { updateConnectionStatus(state) } }
            btService?.dataReceivedCallback = { data -> runOnUiThread { handleResponse(data) } }
            showPairedDevices()
        }
        override fun onServiceDisconnected(name: ComponentName) { btService = null }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserClientBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.browser_client_mode)

        setupWebView()
        setupNavigationButtons()
        setupBrowserControls()
        setupDarkModeToggle()
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, BluetoothService::class.java)
        startService(intent)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        super.onStop()
        reconnectHandler.removeCallbacksAndMessages(null)
        unbindService(serviceConnection)
    }

    // ──────── WebView ────────
    private fun setupWebView() {
        binding.webView.settings.apply {
            javaScriptEnabled    = true
            domStorageEnabled    = true
            loadWithOverviewMode = true
            useWideViewPort      = true
            builtInZoomControls  = true
            displayZoomControls  = false
        }
        binding.webView.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: android.webkit.WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean {
                navigateTo(request.url.toString())
                return true
            }
        }
    }

    // ──────── Controles del navegador ────────
    private fun setupBrowserControls() {
        binding.btnGo.setOnClickListener {
            val url = binding.etAddressBar.text.toString().trim()
            if (url.isNotEmpty()) navigateTo(url)
        }
        binding.etAddressBar.setOnEditorActionListener { _, _, _ ->
            val url = binding.etAddressBar.text.toString().trim()
            if (url.isNotEmpty()) navigateTo(url)
            true
        }
        binding.btnBookmark.setOnClickListener {
            val url = binding.etAddressBar.text.toString().trim()
            if (url.isNotEmpty() && !bookmarks.contains(url)) {
                bookmarks.add(url)
                Toast.makeText(this, "Marcador guardado: $url", Toast.LENGTH_SHORT).show()
            }
        }
        binding.btnIncognito.setOnClickListener {
            isIncognito = !isIncognito
            binding.btnIncognito.text = if (isIncognito) "🕵️ ON" else "🕵️"
            Toast.makeText(this,
                if (isIncognito) "Modo incógnito activado" else "Modo incógnito desactivado",
                Toast.LENGTH_SHORT).show()
        }
        binding.btnLowData.setOnClickListener {
            Toast.makeText(this, "Modo ahorro de datos activado", Toast.LENGTH_SHORT).show()
        }
    }

    // ──────── Botones atrás / adelante ────────
    private fun setupNavigationButtons() {
        binding.btnBack.setOnClickListener {
            if (historyIndex > 0) { historyIndex--; sendRequest(navigationHistory[historyIndex]) }
        }
        binding.btnForward.setOnClickListener {
            if (historyIndex < navigationHistory.size - 1) {
                historyIndex++; sendRequest(navigationHistory[historyIndex])
            }
        }
        updateNavButtons()
    }

    // ──────── Navegación ────────
    private fun navigateTo(url: String) {
        if (btService?.connectionState != BluetoothService.STATE_CONNECTED) {
            Toast.makeText(this, "No conectado al servidor", Toast.LENGTH_SHORT).show()
            return
        }
        val normalized = if (url.startsWith("http")) url else "https://$url"

        // Advertencia HTTP
        binding.tvSecurityWarning.visibility =
            if (normalized.startsWith("http://")) View.VISIBLE else View.GONE

        // Historial (no en incógnito)
        if (!isIncognito) {
            if (historyIndex < navigationHistory.size - 1)
                navigationHistory.subList(historyIndex + 1, navigationHistory.size).clear()
            navigationHistory.add(normalized)
            historyIndex = navigationHistory.size - 1
        }

        binding.etAddressBar.setText(normalized)
        sendRequest(normalized)
        updateNavButtons()
    }

    private fun sendRequest(url: String) {
        // Reiniciar estado de recepción
        receiveChunks.clear()
        receivedBodyBytes = 0
        expectedBodySize  = 0
        waitingForBody    = false

        binding.progressLoading.visibility = View.VISIBLE
        binding.webView.loadData(
            "<html><body style='font-family:sans-serif;padding:20px'><p>⏳ Cargando…</p></body></html>",
            "text/html", "UTF-8"
        )
        btService?.send("GET:$url".toByteArray())
    }

    // ──────── Manejo de respuesta del servidor ────────
    /**
     * Protocolo:
     *   Primer paquete: "HTTP:<status>:<originalSize>:<gzip|plain>\n<bytes comprimidos...>"
     *   o bien:         "ERROR:<mensaje>"
     *   Paquetes siguientes: bytes del body (continuación)
     */
    private fun handleResponse(data: ByteArray) {
        val preview = String(data, 0, minOf(data.size, 40))

        when {
            preview.startsWith("ERROR:") -> {
                binding.progressLoading.visibility = View.GONE
                val msg = String(data).removePrefix("ERROR:")
                showErrorPage(msg)
            }

            preview.startsWith("HTTP:") -> {
                // Separar cabecera del primer chunk de body
                val newlineIdx = data.indexOfFirst { it == '\n'.code.toByte() }
                if (newlineIdx < 0) return
                val headerStr = String(data, 0, newlineIdx)
                val parts = headerStr.split(":")
                expectedStatus   = parts.getOrNull(1)?.toIntOrNull() ?: 200
                expectedBodySize = parts.getOrNull(2)?.toIntOrNull() ?: 0
                val encoding = parts.getOrNull(3)?.trim() ?: ""
                bodyIsGzip       = encoding.contains("gzip")
                bodyIsEncrypted  = encoding.contains("aes")
                waitingForBody   = true

                val bodyBytes = data.copyOfRange(newlineIdx + 1, data.size)
                if (bodyBytes.isNotEmpty()) {
                    receiveChunks.add(bodyBytes)
                    receivedBodyBytes += bodyBytes.size
                }
                tryRender()
            }

            waitingForBody -> {
                receiveChunks.add(data)
                receivedBodyBytes += data.size
                tryRender()
            }
        }
    }

    /**
     * Renderiza el HTML cuando tenemos todos los bytes esperados.
     * Si expectedBodySize == 0 (servidor no indicó tamaño), renderiza inmediatamente.
     */
    private fun tryRender() {
        val complete = expectedBodySize == 0 || receivedBodyBytes >= expectedBodySize
        if (!complete) return   // seguir acumulando chunks

        waitingForBody = false
        binding.progressLoading.visibility = View.GONE

        // Concatenar todos los chunks
        val totalBytes = receiveChunks.sumOf { it.size }
        val combined   = ByteArray(totalBytes)
        var offset = 0
        for (chunk in receiveChunks) { chunk.copyInto(combined, offset); offset += chunk.size }

        // Descomprimir si es necesario
        // 1. Descifrar AES si fue enviado cifrado
        val decrypted = if (bodyIsEncrypted) {
            try { CryptoHelper.decrypt(combined) }
            catch (_: Exception) { combined }   // fallback: usar sin descifrar
        } else combined

        // 2. Descomprimir GZIP
        val htmlBytes = if (bodyIsGzip) {
            try { GZIPInputStream(ByteArrayInputStream(decrypted)).readBytes() }
            catch (_: Exception) { decrypted }  // fallback: usar sin descomprimir
        } else decrypted

        val html = String(htmlBytes, Charsets.UTF_8)

        if (expectedStatus >= 400) {
            Toast.makeText(this, "Error HTTP $expectedStatus", Toast.LENGTH_SHORT).show()
        }

        binding.webView.loadDataWithBaseURL(
            binding.etAddressBar.text.toString(),
            html, "text/html", "UTF-8", null
        )
    }

    private fun showErrorPage(msg: String) {
        binding.webView.loadData(
            "<html><body style='font-family:sans-serif;padding:20px'>" +
            "<h3>❌ Error</h3><p>$msg</p></body></html>",
            "text/html", "UTF-8"
        )
    }

    // ──────── Dispositivos emparejados ────────
    private fun showPairedDevices() {
        val paired = bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
        if (paired.isEmpty()) {
            binding.tvDevicesHint.text =
                "No hay dispositivos emparejados.\nEmparejalos en Configuración de Android."
            return
        }
        binding.tvDevicesHint.text = "Dispositivos disponibles (toca para conectar):"
        paired.forEach { device ->
            val btn = com.google.android.material.button.MaterialButton(this)
            btn.text = "📶 ${device.name ?: device.address}"
            btn.setOnClickListener { connectToServer(device) }
            binding.layoutDevices.addView(btn)
        }
    }

    private fun connectToServer(device: BluetoothDevice) {
        lastConnectedDevice  = device
        reconnectAttempts    = 0
        btService?.connectToDevice(device, BluetoothService.UUID_BROWSER)
        binding.tvConnectionStatus.text = "Conectando a ${device.name ?: device.address}…"
    }

    // ──────── Estado de conexión ────────
    private fun updateConnectionStatus(state: Int) {
        val (text, color) = when (state) {
            BluetoothService.STATE_NONE       -> "Desconectado"           to getColor(R.color.bt_disconnected)
            BluetoothService.STATE_CONNECTING -> "Conectando…"            to getColor(R.color.sensor_warning)
            BluetoothService.STATE_CONNECTED  -> "Conectado al servidor ✓" to getColor(R.color.bt_connected)
            else -> "—" to getColor(R.color.gray_medium)
        }
        binding.tvConnectionStatus.text = text
        binding.tvConnectionStatus.setTextColor(color)

        val connected = state == BluetoothService.STATE_CONNECTED
        binding.layoutBrowser.visibility         = if (connected) View.VISIBLE else View.GONE
        binding.layoutDeviceSelection.visibility = if (connected) View.GONE    else View.VISIBLE

        when (state) {
            BluetoothService.STATE_CONNECTED ->
                Toast.makeText(this, "Conectado. Puedes navegar ahora.", Toast.LENGTH_SHORT).show()
            BluetoothService.STATE_NONE -> {
                Toast.makeText(this, "Conexión perdida", Toast.LENGTH_SHORT).show()
                scheduleReconnect()
            }
        }
    }

    private fun updateNavButtons() {
        binding.btnBack.isEnabled    = historyIndex > 0
        binding.btnForward.isEnabled = historyIndex < navigationHistory.size - 1
    }

    // ──────── Toggle modo oscuro manual ────────
    private fun setupDarkModeToggle() {
        val prefs = getSharedPreferences(MainActivity.PREF_NAME, MODE_PRIVATE)
        val isDark = prefs.getBoolean(MainActivity.PREF_DARKMODE, false)
        binding.switchDarkMode.isChecked = isDark
        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(MainActivity.PREF_DARKMODE, isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
            recreate()
        }
    }

    // ──────── Reconexión automática ────────
    private fun scheduleReconnect() {
        val device = lastConnectedDevice ?: return
        if (reconnectAttempts >= MAX_RECONNECT) {
            binding.tvConnectionStatus.text = "Sin conexión — reconexión fallida ($MAX_RECONNECT intentos)"
            return
        }
        reconnectAttempts++
        val delay = reconnectAttempts * 3000L  // 3s, 6s, 9s
        binding.tvConnectionStatus.text =
            "Reconectando en ${delay / 1000}s… (intento $reconnectAttempts/$MAX_RECONNECT)"

        reconnectHandler.postDelayed({
            if (btService?.connectionState != BluetoothService.STATE_CONNECTED) {
                btService?.connectToDevice(device, BluetoothService.UUID_BROWSER)
            }
        }, delay)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}
