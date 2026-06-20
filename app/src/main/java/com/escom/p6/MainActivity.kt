package com.escom.p6

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.escom.p6.databinding.ActivityMainBinding
import com.escom.p6.ui.bluetooth.BluetoothShareActivity
import com.escom.p6.ui.browser.BrowserServerActivity
import com.escom.p6.ui.browser.BrowserClientActivity
import com.escom.p6.ui.filemanager.FileManagerActivity

/**
 * Actividad principal: punto de entrada de la aplicación.
 * Permite seleccionar tema y acceder a cada módulo de la práctica.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: SharedPreferences

    companion object {
        const val PREF_NAME     = "p6_prefs"
        const val PREF_THEME    = "selected_theme"
        const val PREF_DARKMODE = "dark_mode"
        const val THEME_GUINDA  = "guinda"
        const val THEME_AZUL    = "azul"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE)
        applyThemeFromPrefs()

        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        setupDarkModeToggle()
        setupThemeButtons()
        setupModuleButtons()
    }

    /** Aplica el tema guardado en SharedPreferences antes de inflar la vista */
    private fun applyThemeFromPrefs() {
        val theme = prefs.getString(PREF_THEME, THEME_GUINDA)
        setTheme(
            if (theme == THEME_AZUL) R.style.Theme_P6Azul
            else R.style.Theme_P6Guinda
        )
        val darkMode = prefs.getBoolean(PREF_DARKMODE, false)
        AppCompatDelegate.setDefaultNightMode(
            if (darkMode) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        )
    }

    private fun setupDarkModeToggle() {
        val isDark = prefs.getBoolean(PREF_DARKMODE, false)
        binding.switchDarkMode.isChecked = isDark
        updateDarkModeLabel(isDark)

        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(PREF_DARKMODE, isChecked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            )
            updateDarkModeLabel(isChecked)
            recreate() // Recrea para aplicar tema inmediatamente
        }
    }

    private fun updateDarkModeLabel(isDark: Boolean) {
        binding.tvDarkModeLabel.text = if (isDark)
            getString(R.string.dark_mode)
        else
            getString(R.string.light_mode)
    }

    private fun setupThemeButtons() {
        val currentTheme = prefs.getString(PREF_THEME, THEME_GUINDA)
        updateThemeButtonStates(currentTheme ?: THEME_GUINDA)

        binding.btnThemeGuinda.setOnClickListener {
            switchTheme(THEME_GUINDA)
        }
        binding.btnThemeAzul.setOnClickListener {
            switchTheme(THEME_AZUL)
        }
    }

    private fun switchTheme(theme: String) {
        prefs.edit().putString(PREF_THEME, theme).apply()
        recreate()
    }

    private fun updateThemeButtonStates(theme: String) {
        binding.btnThemeGuinda.isSelected = theme == THEME_GUINDA
        binding.btnThemeAzul.isSelected   = theme == THEME_AZUL
    }

    private fun setupModuleButtons() {
        // Ejercicio 1: Gestor de Archivos con Sensores
        binding.cardFileManager.setOnClickListener {
            startActivity(Intent(this, FileManagerActivity::class.java))
        }

        // Ejercicio 2: Compartir Archivos vía Bluetooth
        binding.cardBluetoothShare.setOnClickListener {
            startActivity(Intent(this, BluetoothShareActivity::class.java))
        }

        // Ejercicio 3: Navegador BT – elegir rol
        binding.cardBtBrowserServer.setOnClickListener {
            startActivity(Intent(this, BrowserServerActivity::class.java))
        }
        binding.cardBtBrowserClient.setOnClickListener {
            startActivity(Intent(this, BrowserClientActivity::class.java))
        }
    }
}
