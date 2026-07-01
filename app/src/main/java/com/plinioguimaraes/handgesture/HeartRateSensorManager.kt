package com.plinioguimaraes.handgesture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Amostra combinada de biometria: batimentos + respiração, obtidos do mesmo
 * fluxo do acelerômetro em bandas de frequência diferentes.
 */
data class BioSample(
    val heart: DetectorSample,
    val respiration: RespirationSample,
)

/**
 * Encapsula o acesso ao acelerômetro e conecta as amostras aos detectores de
 * batimentos ([HeartRateDetector]) e de respiração ([RespirationDetector]).
 *
 * Ao iniciar, mede a taxa de amostragem real do sensor durante uma breve
 * calibração (as taxas nominais do Android são apenas sugestões) e só então
 * cria os detectores com a frequência correta para o projeto dos filtros.
 */
class HeartRateSensorManager(
    context: Context,
    private val onSample: (BioSample) -> Unit,
) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val hasAccelerometer: Boolean get() = accelerometer != null

    private var heartDetector: HeartRateDetector? = null
    private var respirationDetector: RespirationDetector? = null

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
        heartDetector = null
        respirationDetector = null
        calibrating = true
        calibrationCount = 0
        firstTimeNanos = 0L
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = HeartRateDetector.magnitude(x, y, z)
        val time = event.timestamp

        if (calibrating) {
            if (firstTimeNanos == 0L) firstTimeNanos = time
            calibrationCount++
            val elapsed = time - firstTimeNanos
            if (calibrationCount >= CALIBRATION_MIN_SAMPLES && elapsed > 0) {
                val sampleRate = (calibrationCount * 1_000_000_000.0 / elapsed).coerceIn(20.0, 200.0)
                heartDetector = HeartRateDetector(sampleRate)
                respirationDetector = RespirationDetector(sampleRate)
                calibrating = false
            } else {
                onSample(BioSample(EMPTY_HEART, EMPTY_RESP))
                return
            }
        }

        val heart = heartDetector?.addSample(magnitude, time) ?: return
        val respiration = respirationDetector?.addSample(x, y, z, time) ?: return
        onSample(BioSample(heart, respiration))
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { /* não usado */ }

    companion object {
        private const val CALIBRATION_MIN_SAMPLES = 40
        private val EMPTY_HEART = DetectorSample(0f, false, 0f, 0f)
        private val EMPTY_RESP = RespirationSample(0f, false, 0f, 0f)
    }
}
