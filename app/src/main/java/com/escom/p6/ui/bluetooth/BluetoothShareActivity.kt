package com.escom.p6.ui.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.escom.p6.MainActivity
import com.escom.p6.R
import com.escom.p6.bluetooth.BluetoothService
import com.escom.p6.bluetooth.CryptoHelper
import com.escom.p6.databinding.ActivityBluetoothShareBinding

/**
 * Ejercicio 2: Compartir Archivos vía Bluetooth.
 *
 * Novedades vs versión anterior:
 *  - Cifrado AES-128-CBC opcional al enviar archivos
 *  - Verificación de integridad SHA-256 al finalizar cada transferencia
 *  - Toggle de modo oscuro manual
 */
class BluetoothShareActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBluetoothShareBinding
    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var btService: BluetoothService? = null

    private val transferHistory = mutableListOf<TransferRecord>()
    private lateinit var historyAdapter: TransferHistoryAdapter
    private lateinit var deviceAdapter: DeviceAdapter

    private var selectedFileUri: Uri? = null
    private var isTransferring    = false
    private var transferCancelled = false
    private var encryptEnabled    = false   // Toggle cifrado

    // ──────── Launchers ────────
    private val btPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.all { it }) setupBluetooth()
        else Toast.makeText(this, getString(R.string.permission_denied), Toast.LENGTH_LONG).show()
    }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            selectedFileUri = it
            binding.tvSelectedFile.text = "📎 ${getFileName(it)}"
            binding.btnSendFile.isEnabled =
                btService?.connectionState == BluetoothService.STATE_CONNECTED
        }
    }

    // ──────── BroadcastReceiver ────────
    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        else
                            @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    device?.let { deviceAdapter.addDevice(it) }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    binding.btnScan.text = getString(R.string.bt_scan)
                    binding.progressScanning.visibility = View.GONE
                }
            }
        }
    }

    // ──────── ServiceConnection ────────
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            btService = (service as BluetoothService.LocalBinder).getService()
            btService?.stateChangedCallback = { state -> runOnUiThread { onStateChanged(state) } }
            btService?.dataReceivedCallback = { data -> runOnUiThread { onDataReceived(data) } }
        }
        override fun onServiceDisconnected(name: ComponentName) { btService = null }
    }

    // ──────── Lifecycle ────────
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBluetoothShareBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.bt_share_title)

        setupRecyclerViews()
        setupDarkModeToggle()
        setupEncryptToggle()
        checkPermissionsAndSetup()
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, BluetoothService::class.java)
        startService(intent)
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(btReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(btReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        bluetoothAdapter?.cancelDiscovery()
        try { unbindService(serviceConnection) } catch (_: IllegalArgumentException) {}
        try { unregisterReceiver(btReceiver) }   catch (_: IllegalArgumentException) {}
    }

    // ──────── Setup ────────
    private fun setupRecyclerViews() {
        deviceAdapter = DeviceAdapter { device ->
            btService?.connectToDevice(device)
            Toast.makeText(this, "Conectando a ${device.name ?: device.address}…", Toast.LENGTH_SHORT).show()
        }
        binding.rvDevices.layoutManager = LinearLayoutManager(this)
        binding.rvDevices.adapter = deviceAdapter

        historyAdapter = TransferHistoryAdapter(transferHistory)
        binding.rvHistory.layoutManager = LinearLayoutManager(this)
        binding.rvHistory.adapter = historyAdapter
    }

    private fun setupEncryptToggle() {
        binding.switchEncrypt.setOnCheckedChangeListener { _, isChecked ->
            encryptEnabled = isChecked
            val msg = if (isChecked) "🔒 Cifrado AES activado" else "🔓 Cifrado desactivado"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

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

    private fun checkPermissionsAndSetup() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }
        if (perms.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED })
            setupBluetooth()
        else btPermissionLauncher.launch(perms)
    }

    private fun setupBluetooth() {
        if (bluetoothAdapter == null) {
            binding.tvBtStatus.text = getString(R.string.bt_not_supported); return
        }
        if (!bluetoothAdapter.isEnabled) {
            binding.tvBtStatus.text = "Bluetooth desactivado"
            binding.btnEnableBt.visibility = View.VISIBLE
        } else {
            onBluetoothEnabled()
        }

        binding.btnEnableBt.setOnClickListener {
            @Suppress("DEPRECATION")
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
        binding.btnScan.setOnClickListener { startDiscovery() }
        binding.btnPickFile.setOnClickListener { filePickerLauncher.launch("*/*") }
        binding.btnPickFile.isEnabled = true
        binding.btnSendFile.isEnabled = false
        binding.btnSendFile.setOnClickListener { sendSelectedFile() }
        binding.btnCancelTransfer.setOnClickListener {
            transferCancelled = true
            isTransferring = false
            binding.layoutTransferProgress.visibility = View.GONE
            Toast.makeText(this, getString(R.string.bt_transfer_cancelled), Toast.LENGTH_SHORT).show()
        }
        binding.btnStartServer.setOnClickListener {
            btService?.startServer()
            binding.tvBtStatus.text = "Esperando conexión entrante…"
        }
    }

    private fun onBluetoothEnabled() {
        binding.btnEnableBt.visibility = View.GONE
        binding.tvBtStatus.text = getString(R.string.bt_disconnected)
        bluetoothAdapter?.bondedDevices?.forEach { deviceAdapter.addDevice(it) }
    }

    private fun startDiscovery() {
        deviceAdapter.clearDevices()
        bluetoothAdapter?.bondedDevices?.forEach { deviceAdapter.addDevice(it) }
        bluetoothAdapter?.startDiscovery()
        binding.btnScan.text = "Buscando…"
        binding.progressScanning.visibility = View.VISIBLE
    }

    // ──────── Envío con cifrado + hash ────────
    /**
     * Protocolo de envío:
     *   Cabecera: "FILE:<nombre>:<tamaño_original>:<sha256>:<encrypted:true|false>\n"
     *   Cuerpo:   bytes (cifrados si encryptEnabled, tal como llegaron si no)
     */
    private fun sendSelectedFile() {
        val uri = selectedFileUri ?: return
        if (btService?.connectionState != BluetoothService.STATE_CONNECTED) {
            Toast.makeText(this, "No hay dispositivo conectado", Toast.LENGTH_SHORT).show(); return
        }
        if (isTransferring) {
            Toast.makeText(this, "Ya hay una transferencia en curso", Toast.LENGTH_SHORT).show(); return
        }

        isTransferring    = true
        transferCancelled = false
        binding.layoutTransferProgress.visibility = View.VISIBLE
        binding.progressTransfer.progress = 0

        Thread {
            try {
                val inputStream = contentResolver.openInputStream(uri)
                    ?: throw Exception("No se pudo abrir el archivo")

                val fileName     = getFileName(uri)
                val rawBytes     = inputStream.readBytes()
                inputStream.close()
                val originalSize = rawBytes.size.toLong()

                // Calcular hash ANTES de cifrar (hash del contenido original)
                val hash = CryptoHelper.sha256(rawBytes)

                // Cifrar si está habilitado
                val payloadBytes = if (encryptEnabled) CryptoHelper.encrypt(rawBytes) else rawBytes

                // Cabecera
                val header = "FILE:$fileName:$originalSize:$hash:${encryptEnabled}\n"
                btService?.send(header.toByteArray())

                // Enviar payload en chunks para mostrar progreso
                val chunkSize = 4096
                var offset    = 0
                while (offset < payloadBytes.size && !transferCancelled) {
                    val end   = minOf(offset + chunkSize, payloadBytes.size)
                    val chunk = payloadBytes.copyOfRange(offset, end)
                    btService?.send(chunk)
                    offset += chunk.size

                    val progress = ((offset.toLong() * 100) / payloadBytes.size).toInt()
                    runOnUiThread {
                        binding.progressTransfer.progress = progress
                        binding.tvTransferStatus.text = getString(R.string.bt_transfer_progress, progress)
                    }
                }

                val status = if (transferCancelled) TransferRecord.Status.CANCELLED
                             else TransferRecord.Status.SENT
                runOnUiThread {
                    binding.layoutTransferProgress.visibility = View.GONE
                    isTransferring = false
                    addToHistory(TransferRecord(fileName, originalSize, status))
                    val encMsg = if (encryptEnabled) " (cifrado AES ✅)" else ""
                    Toast.makeText(
                        this,
                        if (transferCancelled) getString(R.string.bt_transfer_cancelled)
                        else "${getString(R.string.bt_transfer_complete)}$encMsg",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    binding.layoutTransferProgress.visibility = View.GONE
                    isTransferring = false
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    // ──────── Recepción con descifrado + verificación ────────
    /**
     * Al recibir, la primera línea es la cabecera FILE:...
     * El resto son los bytes del archivo (cifrados o no, según la cabecera).
     * Verifica el hash SHA-256 al terminar.
     */
    private var receiveHeader: String?  = null
    private val receiveChunks = mutableListOf<ByteArray>()
    private var expectedBytes = 0L
    private var receivedBytes = 0L

    private fun onDataReceived(data: ByteArray) {
        val text = String(data)

        if (text.startsWith("FILE:")) {
            // Parsear cabecera
            val newlineIdx = data.indexOfFirst { it == '\n'.code.toByte() }
            receiveHeader = if (newlineIdx >= 0) String(data, 0, newlineIdx) else text.trimEnd()

            val parts = receiveHeader!!.split(":")
            // FILE : nombre : tamaño_original : hash : encrypted
            val name      = parts.getOrNull(1) ?: "archivo"
            val size      = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            val encrypted = parts.getOrNull(4)?.trim()?.toBoolean() ?: false

            expectedBytes = size
            receivedBytes = 0
            receiveChunks.clear()

            val encLabel = if (encrypted) " 🔒" else ""
            binding.tvBtStatus.text = "📥 Recibiendo: $name$encLabel"

            // Si hay bytes del body en este mismo paquete
            if (newlineIdx >= 0 && newlineIdx + 1 < data.size) {
                val body = data.copyOfRange(newlineIdx + 1, data.size)
                receiveChunks.add(body)
                receivedBytes += body.size
            }
            tryFinalizeReceive(name, size)
            return
        }

        if (receiveHeader != null) {
            receiveChunks.add(data)
            receivedBytes += data.size
            val parts = receiveHeader!!.split(":")
            tryFinalizeReceive(parts.getOrNull(1) ?: "archivo", expectedBytes)
        }
    }

    private fun tryFinalizeReceive(name: String, originalSize: Long) {
        // Verificar si ya recibimos suficientes bytes para el archivo original
        // (con cifrado los bytes son un poco más por el padding AES)
        if (receivedBytes < originalSize) return

        val parts     = receiveHeader!!.split(":")
        val hash      = parts.getOrNull(3) ?: ""
        val encrypted = parts.getOrNull(4)?.trim()?.toBoolean() ?: false

        // Concatenar todos los chunks
        val total = receiveChunks.sumOf { it.size }
        val combined = ByteArray(total)
        var offset = 0
        for (chunk in receiveChunks) { chunk.copyInto(combined, offset); offset += chunk.size }

        // Descifrar si fue enviado cifrado
        val rawBytes = if (encrypted) {
            try { CryptoHelper.decrypt(combined) }
            catch (e: Exception) {
                Toast.makeText(this, "❌ Error al descifrar: ${e.message}", Toast.LENGTH_LONG).show()
                addToHistory(TransferRecord(name, originalSize, TransferRecord.Status.FAILED))
                receiveHeader = null
                return
            }
        } else combined

        // Verificar integridad
        val hashOk = CryptoHelper.verify(rawBytes, hash)
        val status = if (hashOk) TransferRecord.Status.RECEIVED else TransferRecord.Status.FAILED
        addToHistory(TransferRecord(name, originalSize, status))

        val msg = if (hashOk)
            "✅ Recibido: $name${if (encrypted) " (descifrado)" else ""} — integridad OK"
        else
            "⚠️ Recibido: $name — HASH INVÁLIDO (archivo corrupto)"

        binding.tvBtStatus.text = msg
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        receiveHeader = null
    }

    // ──────── Estado de conexión ────────
    private fun onStateChanged(state: Int) {
        binding.tvBtStatus.text = when (state) {
            BluetoothService.STATE_NONE       -> getString(R.string.bt_disconnected)
            BluetoothService.STATE_LISTEN     -> getString(R.string.browser_server_waiting)
            BluetoothService.STATE_CONNECTING -> getString(R.string.bt_connecting)
            BluetoothService.STATE_CONNECTED  -> getString(R.string.bt_connected)
            else -> "—"
        }
        val connected = state == BluetoothService.STATE_CONNECTED
        binding.btnSendFile.isEnabled = connected && selectedFileUri != null
    }

    private fun addToHistory(record: TransferRecord) {
        transferHistory.add(0, record)
        historyAdapter.notifyItemInserted(0)
        binding.rvHistory.scrollToPosition(0)
        binding.tvNoHistory.visibility = View.GONE
    }

    // ──────── Utilidades ────────
    private fun getFileName(uri: Uri): String {
        var name = "archivo_desconocido"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && col >= 0) name = cursor.getString(col)
        }
        return name
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed(); return true
    }
}
