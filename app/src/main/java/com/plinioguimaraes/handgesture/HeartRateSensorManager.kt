package com.plinioguimaraes.handgesture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Encapsula o acesso ao acelerômetro e conecta as amostras ao
 * [HeartRateDetector].
 *
 * Ao iniciar, mede a taxa de amostragem real do sensor durante uma breve
 * calibração (as taxas nominais do Android são apenas sugestões) e só então
 * cria o detector com a frequência correta para o projeto dos filtros.
 */
class HeartRateSensorManager(
    context: Context,
    private val onSample: (DetectorSample) -> Unit,
) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val hasAccelerometer: Boolean get() = accelerometer != null

    private var detector: HeartRateDetector? = null

    // Calibração da taxa de amostragem.
    private var calibrating = true
    private var calibrationCount = 0
    private var firstTimeNanos = 0L

    fun start(): Boolean {
        val sensor = accelerometer ?: return false
        reset()
        // SENSOR_DELAY_GAME ~ 50 Hz: bom compromisso entre resolução e ruído.
        return sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    private fun reset() {
        detector = null
        calibrating = true
        calibrationCount = 0
        firstTimeNanos = 0L
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        val magnitude = HeartRateDetector.magnitude(event.values[0], event.values[1], event.values[2])
        val time = event.timestamp

        if (calibrating) {
            if (firstTimeNanos == 0L) firstTimeNanos = time
            calibrationCount++
            val elapsed = time - firstTimeNanos
            if (calibrationCount >= CALIBRATION_MIN_SAMPLES && elapsed > 0) {
                val sampleRate = calibrationCount * 1_000_000_000.0 / elapsed
                detector = HeartRateDetector(sampleRate.coerceIn(20.0, 200.0))
                calibrating = false
            } else {
                onSample(DetectorSample(0f, false, 0f, 0f))
                return
            }
        }

        val result = detector?.addSample(magnitude, time) ?: return
        onSample(result)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { /* não usado */ }

    companion object {
        private const val CALIBRATION_MIN_SAMPLES = 40
    }
}
