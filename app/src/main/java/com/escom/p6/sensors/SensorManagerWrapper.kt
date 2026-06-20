package com.escom.p6.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import kotlin.math.sqrt

/**
 * Gestor centralizado de sensores del dispositivo.
 * Expone LiveData para cada sensor para facilitar la observación desde la UI.
 *
 * Sensores soportados:
 *   TYPE_ACCELEROMETER   – movimiento y detección de agitación
 *   TYPE_GYROSCOPE       – velocidad angular (rad/s)
 *   TYPE_LIGHT           – nivel de iluminación (lux)
 *   TYPE_PROXIMITY       – distancia al objeto (cm)
 *   TYPE_MAGNETIC_FIELD  – campo magnético (µT)
 *   TYPE_PRESSURE        – presión atmosférica (hPa)
 */
class SensorManagerWrapper(context: Context) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    // ──────── LiveData pública ────────
    private val _accelerometerData = MutableLiveData<FloatArray>()
    val accelerometerData: LiveData<FloatArray> = _accelerometerData

    private val _gyroscopeData = MutableLiveData<FloatArray>()
    val gyroscopeData: LiveData<FloatArray> = _gyroscopeData

    private val _lightData = MutableLiveData<Float>()
    val lightData: LiveData<Float> = _lightData

    private val _proximityData = MutableLiveData<Float>()
    val proximityData: LiveData<Float> = _proximityData

    private val _magnetometerData = MutableLiveData<FloatArray>()
    val magnetometerData: LiveData<FloatArray> = _magnetometerData

    private val _barometerData = MutableLiveData<Float>()
    val barometerData: LiveData<Float> = _barometerData

    private val _shakeDetected = MutableLiveData<Boolean>()
    val shakeDetected: LiveData<Boolean> = _shakeDetected

    // ──────── Control de habilitación por tipo ────────
    private val enabledSensors = mutableSetOf<Int>()

    // ──────── Detección de agitación ────────
    private var lastShakeTime = 0L
    private val SHAKE_THRESHOLD_MS  = 1_000L   // cooldown entre shakes
    // Umbral: gravedad (~9.8) + delta mínimo de agitación (12 m/s²)
    private val SHAKE_FORCE_THRESHOLD = 9.8f + 12f

    // ──────── API pública ────────

    /** @return true si el dispositivo tiene el sensor especificado */
    fun isSensorAvailable(sensorType: Int): Boolean =
        sensorManager.getDefaultSensor(sensorType) != null

    /** Registra todos los sensores previamente habilitados (llamar en onResume) */
    fun registerAll() = enabledSensors.forEach { registerSensor(it) }

    /** Activa y comienza a escuchar un sensor */
    fun enableSensor(sensorType: Int) {
        enabledSensors.add(sensorType)
        registerSensor(sensorType)
    }

    /** Detiene la escucha de un sensor sin eliminarlo del set de habilitados permanentemente */
    fun disableSensor(sensorType: Int) {
        enabledSensors.remove(sensorType)
        sensorManager.getDefaultSensor(sensorType)?.let {
            sensorManager.unregisterListener(this, it)
        }
    }

    /** Libera todos los sensores — llamar en onPause para ahorrar batería */
    fun unregisterAll() = sensorManager.unregisterListener(this)

    private fun registerSensor(sensorType: Int) {
        sensorManager.getDefaultSensor(sensorType)?.let { sensor ->
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    // ──────── Callbacks del sistema ────────
    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER  -> {
                val v = event.values.clone()
                _accelerometerData.postValue(v)
                detectShake(v)
            }
            Sensor.TYPE_GYROSCOPE      -> _gyroscopeData.postValue(event.values.clone())
            Sensor.TYPE_LIGHT          -> _lightData.postValue(event.values[0])
            Sensor.TYPE_PROXIMITY      -> _proximityData.postValue(event.values[0])
            Sensor.TYPE_MAGNETIC_FIELD -> _magnetometerData.postValue(event.values.clone())
            Sensor.TYPE_PRESSURE       -> _barometerData.postValue(event.values[0])
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { /* no-op */ }

    // ──────── Detección de agitación ────────
    private fun detectShake(values: FloatArray) {
        val magnitude = sqrt(
            values[0] * values[0] +
            values[1] * values[1] +
            values[2] * values[2]
        )
        if (magnitude > SHAKE_FORCE_THRESHOLD) {
            val now = System.currentTimeMillis()
            if (now - lastShakeTime > SHAKE_THRESHOLD_MS) {
                lastShakeTime = now
                _shakeDetected.postValue(true)
            }
        }
    }

    // ──────── Utilidades ────────

    /** Descripción legible del nivel de luz en lux */
    fun lightLevelDescription(lux: Float): String = when {
        lux < 10f    -> "Oscuro"
        lux < 100f   -> "Interior tenue"
        lux < 1_000f -> "Interior iluminado"
        lux < 10_000f -> "Exterior nublado"
        else          -> "Luz solar directa"
    }

    /** Lista con los nombres de todos los sensores disponibles en el dispositivo */
    fun getAvailableSensorsList(): List<String> =
        sensorManager.getSensorList(Sensor.TYPE_ALL)
            .map { "${it.name} (v${it.version})" }
}
