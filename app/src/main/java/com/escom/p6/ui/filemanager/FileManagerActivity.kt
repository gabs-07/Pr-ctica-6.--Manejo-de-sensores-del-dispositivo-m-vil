package com.escom.p6.ui.filemanager

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.escom.p6.databinding.ActivityFileManagerBinding
import com.escom.p6.sensors.SensorManagerWrapper
import java.io.File

/**
 * Ejercicio 1: Gestor de Archivos con Sensores.
 *
 * Sensores implementados:
 * - Acelerómetro: detecta agitación para ordenar archivos automáticamente
 * - Luz ambiental: muestra nivel de luz en tiempo real
 * - Proximidad: muestra si hay un objeto cerca del dispositivo
 *
 * Características:
 * - Autenticación biométrica para carpetas protegidas
 * - Visualización en tiempo real de datos de sensores
 * - Habilitación/deshabilitación de sensores individuales
 */
class FileManagerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFileManagerBinding
    private lateinit var sensorWrapper: SensorManagerWrapper
    private lateinit var fileAdapter: FileAdapter

    private var currentPath: File = Environment.getExternalStorageDirectory()
    private var isSortedByName = true

    // Resultado del permiso de almacenamiento
    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted) loadFiles(currentPath)
        else Toast.makeText(this, getString(com.escom.p6.R.string.permission_denied), Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFileManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(com.escom.p6.R.string.file_manager_title)

        sensorWrapper = SensorManagerWrapper(this)
        setupRecyclerView()
        setupSensorToggles()
        setupSensorObservers()
        setupProtectedFolderButton()
        setupDarkModeToggle()
        requestStoragePermission()
    }

    // ──────── RecyclerView de archivos ────────
    private fun setupRecyclerView() {
        fileAdapter = FileAdapter { file ->
            if (file.isDirectory) {
                if (file.name == "Protegida") {
                    // Requiere biometría
                    launchBiometricAuth { loadFiles(file) }
                } else {
                    loadFiles(file)
                }
            } else {
                Toast.makeText(this, "Archivo: ${file.name}", Toast.LENGTH_SHORT).show()
            }
        }
        binding.rvFiles.layoutManager = LinearLayoutManager(this)
        binding.rvFiles.adapter = fileAdapter
    }

    // ──────── Carga de archivos ────────
    private fun loadFiles(directory: File) {
        currentPath = directory
        binding.tvCurrentPath.text = directory.absolutePath

        val files = directory.listFiles()?.toMutableList() ?: mutableListOf()

        // Ordenar: si isSortedByName, ordena por nombre; sino por fecha
        val sorted = if (isSortedByName) {
            files.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        } else {
            files.sortedWith(compareByDescending { it.lastModified() })
        }

        fileAdapter.submitList(sorted)
        binding.tvFileCount.text = "${sorted.size} elementos"
    }

    // ──────── Sensores – Toggles ────────
    private fun setupSensorToggles() {
        binding.switchAccelerometer.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) sensorWrapper.enableSensor(Sensor.TYPE_ACCELEROMETER)
            else {
                sensorWrapper.disableSensor(Sensor.TYPE_ACCELEROMETER)
                binding.tvAccelData.text = "—"
            }
            // Verificar disponibilidad
            if (!sensorWrapper.isSensorAvailable(Sensor.TYPE_ACCELEROMETER)) {
                binding.switchAccelerometer.isEnabled = false
                binding.tvAccelData.text = getString(com.escom.p6.R.string.sensor_not_available)
            }
        }

        binding.switchLight.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) sensorWrapper.enableSensor(Sensor.TYPE_LIGHT)
            else {
                sensorWrapper.disableSensor(Sensor.TYPE_LIGHT)
                binding.tvLightData.text = "—"
            }
            if (!sensorWrapper.isSensorAvailable(Sensor.TYPE_LIGHT)) {
                binding.switchLight.isEnabled = false
                binding.tvLightData.text = getString(com.escom.p6.R.string.sensor_not_available)
            }
        }

        binding.switchProximity.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) sensorWrapper.enableSensor(Sensor.TYPE_PROXIMITY)
            else {
                sensorWrapper.disableSensor(Sensor.TYPE_PROXIMITY)
                binding.tvProximityData.text = "—"
            }
            if (!sensorWrapper.isSensorAvailable(Sensor.TYPE_PROXIMITY)) {
                binding.switchProximity.isEnabled = false
                binding.tvProximityData.text = getString(com.escom.p6.R.string.sensor_not_available)
            }
        }

        // Activar todos al inicio
        binding.switchAccelerometer.isChecked = true
        binding.switchLight.isChecked = true
        binding.switchProximity.isChecked = true
    }

    // ──────── Sensores – Observadores LiveData ────────
    private fun setupSensorObservers() {
        // Acelerómetro
        sensorWrapper.accelerometerData.observe(this) { values ->
            binding.tvAccelData.text =
                "X: ${"%.2f".format(values[0])}  Y: ${"%.2f".format(values[1])}  Z: ${"%.2f".format(values[2])} m/s²"
        }

        // Agitación detectada → ordenar archivos
        sensorWrapper.shakeDetected.observe(this) { detected ->
            if (detected) {
                isSortedByName = !isSortedByName
                loadFiles(currentPath)
                val msg = if (isSortedByName) "Ordenado por nombre" else "Ordenado por fecha"
                binding.tvShakeStatus.text = "🔀 $msg"
                binding.tvShakeStatus.visibility = View.VISIBLE
                binding.tvShakeStatus.postDelayed({
                    binding.tvShakeStatus.visibility = View.GONE
                }, 2000)
            }
        }

        // Luz ambiental
        sensorWrapper.lightData.observe(this) { lux ->
            val desc = sensorWrapper.lightLevelDescription(lux)
            binding.tvLightData.text = "${"%.1f".format(lux)} lux – $desc"
        }

        // Proximidad
        sensorWrapper.proximityData.observe(this) { cm ->
            binding.tvProximityData.text = if (cm < 5f) "Cerca (${cm}cm)" else "Lejos (${cm}cm)"
        }
    }

    // ──────── Botón de carpeta protegida ────────
    private fun setupProtectedFolderButton() {
        binding.btnCreateProtected.setOnClickListener {
            launchBiometricAuth {
                // Crear carpeta protegida en almacenamiento interno
                val protectedDir = File(filesDir, "Protegida")
                if (!protectedDir.exists()) protectedDir.mkdirs()
                Toast.makeText(this, "Acceso concedido a carpeta protegida", Toast.LENGTH_SHORT).show()
                loadFiles(protectedDir)
            }
        }
    }

    // ──────── Autenticación Biométrica ────────
    private fun launchBiometricAuth(onSuccess: () -> Unit) {
        val biometricManager = BiometricManager.from(this)
        when (biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                showBiometricPrompt(onSuccess)
            }
            else -> {
                // Dispositivo sin biometría: acceso directo (fallback)
                Toast.makeText(this, "Biometría no disponible, acceso directo", Toast.LENGTH_SHORT).show()
                onSuccess()
            }
        }
    }

    private fun showBiometricPrompt(onSuccess: () -> Unit) {
        val executor = ContextCompat.getMainExecutor(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                runOnUiThread {
                    Toast.makeText(
                        this@FileManagerActivity,
                        getString(com.escom.p6.R.string.biometric_success),
                        Toast.LENGTH_SHORT
                    ).show()
                    onSuccess()
                }
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                runOnUiThread {
                    Toast.makeText(this@FileManagerActivity, "$errString", Toast.LENGTH_SHORT).show()
                }
            }
            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                runOnUiThread {
                    Toast.makeText(
                        this@FileManagerActivity,
                        getString(com.escom.p6.R.string.biometric_error),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        val prompt = BiometricPrompt(this, executor, callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(com.escom.p6.R.string.biometric_prompt_title))
            .setSubtitle(getString(com.escom.p6.R.string.biometric_prompt_subtitle))
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        prompt.authenticate(promptInfo)
    }


    // ──────── Toggle modo oscuro manual ────────
    private fun setupDarkModeToggle() {
        val prefs = getSharedPreferences(com.escom.p6.MainActivity.PREF_NAME, MODE_PRIVATE)
        val isDark = prefs.getBoolean(com.escom.p6.MainActivity.PREF_DARKMODE, false)
        binding.switchDarkMode.isChecked = isDark
        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(com.escom.p6.MainActivity.PREF_DARKMODE, isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
            recreate()
        }
    }

    // ──────── Permisos ────────
    private fun requestStoragePermission() {
        val permissions = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val allGranted = permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

        if (allGranted) loadFiles(currentPath)
        else storagePermissionLauncher.launch(permissions)
    }

    // ──────── Lifecycle ────────
    override fun onResume() {
        super.onResume()
        sensorWrapper.registerAll()
    }

    override fun onPause() {
        super.onPause()
        sensorWrapper.unregisterAll() // Liberar sensores para ahorrar batería
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}
