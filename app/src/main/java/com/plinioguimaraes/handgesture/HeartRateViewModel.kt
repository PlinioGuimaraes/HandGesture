package com.plinioguimaraes.handgesture

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Fases da medição para orientar a interface. */
enum class MeasurementPhase { IDLE, CALIBRATING, MEASURING, NO_SENSOR }

/**
 * Estado observável pela UI.
 *
 * @param waveform amostras filtradas recentes para desenhar a forma de onda
 */
data class HeartRateUiState(
    val phase: MeasurementPhase = MeasurementPhase.IDLE,
    val bpm: Int = 0,
    val confidence: Float = 0f,
    val beatCount: Int = 0,
    val lastBeatAtMs: Long = 0L,
    val waveform: List<Float> = emptyList(),
)

class HeartRateViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(HeartRateUiState())
    val uiState: StateFlow<HeartRateUiState> = _uiState.asStateFlow()

    private val waveform = ArrayDeque<Float>(WAVEFORM_SIZE)

    private val sensorManager = HeartRateSensorManager(app) { sample ->
        onSample(sample)
    }

    fun toggleMeasuring() {
        when (_uiState.value.phase) {
            MeasurementPhase.MEASURING, MeasurementPhase.CALIBRATING -> stop()
            else -> start()
        }
    }

    private fun start() {
        if (!sensorManager.hasAccelerometer) {
            _uiState.value = _uiState.value.copy(phase = MeasurementPhase.NO_SENSOR)
            return
        }
        waveform.clear()
        _uiState.value = HeartRateUiState(phase = MeasurementPhase.CALIBRATING)
        sensorManager.start()
    }

    private fun stop() {
        sensorManager.stop()
        _uiState.value = _uiState.value.copy(phase = MeasurementPhase.IDLE)
    }

    private fun onSample(sample: DetectorSample) {
        val current = _uiState.value
        if (current.phase == MeasurementPhase.IDLE || current.phase == MeasurementPhase.NO_SENSOR) return

        // Atualiza a forma de onda (buffer circular).
        waveform.addLast(sample.filtered)
        while (waveform.size > WAVEFORM_SIZE) waveform.removeFirst()

        // Sai da calibração assim que o detector começa a entregar sinal filtrado.
        val phase = if (sample.filtered != 0f) MeasurementPhase.MEASURING else current.phase

        _uiState.value = current.copy(
            phase = phase,
            bpm = if (sample.confidence > 0f) sample.bpm.toInt() else current.bpm,
            confidence = sample.confidence,
            beatCount = if (sample.beat) current.beatCount + 1 else current.beatCount,
            lastBeatAtMs = if (sample.beat) System.currentTimeMillis() else current.lastBeatAtMs,
            waveform = waveform.toList(),
        )
    }

    override fun onCleared() {
        super.onCleared()
        sensorManager.stop()
    }

    companion object {
        private const val WAVEFORM_SIZE = 200
    }
}
