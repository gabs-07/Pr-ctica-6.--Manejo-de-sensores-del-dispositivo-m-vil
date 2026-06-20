package com.escom.p6.sensors

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.escom.p6.R

/**
 * Servicio de sensores en primer plano.
 * Permite que los sensores continúen funcionando cuando la app está en segundo plano.
 * Implementa gestión eficiente de batería: usa SENSOR_DELAY_NORMAL (más lento = menos energía).
 */
class SensorService : Service(), SensorEventListener {

    companion object {
        private const val NOTIF_CHANNEL = "sensor_service_channel"
        private const val NOTIF_ID      = 2001
        const val ACTION_SENSOR_UPDATE  = "com.escom.p6.SENSOR_UPDATE"
        const val EXTRA_SENSOR_TYPE     = "sensor_type"
        const val EXTRA_SENSOR_VALUES   = "sensor_values"
    }

    private lateinit var sensorManager: SensorManager

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("Monitoreando sensores"))
        registerSensors()
    }

    private fun registerSensors() {
        // Registrar con SENSOR_DELAY_NORMAL para eficiencia de batería
        listOf(
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_LIGHT,
            Sensor.TYPE_PROXIMITY
        ).forEach { type ->
            sensorManager.getDefaultSensor(type)?.let { sensor ->
                sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        // Transmitir datos del sensor a otras partes de la app
        val intent = Intent(ACTION_SENSOR_UPDATE).apply {
            putExtra(EXTRA_SENSOR_TYPE, event.sensor.type)
            putExtra(EXTRA_SENSOR_VALUES, event.values)
        }
        sendBroadcast(intent)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        super.onDestroy()
        sensorManager.unregisterListener(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIF_CHANNEL,
                "Sensores",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Monitoreo de sensores en segundo plano" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String) =
        NotificationCompat.Builder(this, NOTIF_CHANNEL)
            .setContentTitle("P6 ESCOM – Sensores")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW) // Baja prioridad = menos batería
            .build()
}
