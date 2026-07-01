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
 * @param heartWaveform amostras filtradas recentes do sinal cardíaco
 * @param respWaveform  amostras filtradas recentes do sinal respiratório
 */
data class HeartRateUiState(
    val phase: MeasurementPhase = MeasurementPhase.IDLE,
    val bpm: Int = 0,
    val bpmConfidence: Float = 0f,
    val beatCount: Int = 0,
    val lastBeatAtMs: Long = 0L,
    val rpm: Int = 0,
    val rpmConfidence: Float = 0f,
    val breathCount: Int = 0,
    val lastBreathAtMs: Long = 0L,
    val heartWaveform: List<Float> = emptyList(),
    val respWaveform: List<Float> = emptyList(),
)

class HeartRateViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(HeartRateUiState())
    val uiState: StateFlow<HeartRateUiState> = _uiState.asStateFlow()

    private val heartWaveform = ArrayDeque<Float>(WAVEFORM_SIZE)
    private val respWaveform = ArrayDeque<Float>(RESP_WAVEFORM_SIZE)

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
        heartWaveform.clear()
        respWaveform.clear()
        _uiState.value = HeartRateUiState(phase = MeasurementPhase.CALIBRATING)
        sensorManager.start()
    }

    private fun stop() {
        sensorManager.stop()
        _uiState.value = _uiState.value.copy(phase = MeasurementPhase.IDLE)
    }

    private fun onSample(sample: BioSample) {
        val current = _uiState.value
        if (current.phase == MeasurementPhase.IDLE || current.phase == MeasurementPhase.NO_SENSOR) return

        val heart = sample.heart
        val resp = sample.respiration

        // Atualiza as formas de onda (buffers circulares).
        heartWaveform.addLast(heart.filtered)
        while (heartWaveform.size > WAVEFORM_SIZE) heartWaveform.removeFirst()
        respWaveform.addLast(resp.filtered)
        while (respWaveform.size > RESP_WAVEFORM_SIZE) respWaveform.removeFirst()

        // Sai da calibração assim que o detector começa a entregar sinal.
        val phase = if (heart.filtered != 0f) MeasurementPhase.MEASURING else current.phase

        _uiState.value = current.copy(
            phase = phase,
            bpm = if (heart.confidence > 0f) heart.bpm.toInt() else current.bpm,
            bpmConfidence = heart.confidence,
            beatCount = if (heart.beat) current.beatCount + 1 else current.beatCount,
            lastBeatAtMs = if (heart.beat) System.currentTimeMillis() else current.lastBeatAtMs,
            rpm = if (resp.confidence > 0f) resp.rpm.toInt() else current.rpm,
            rpmConfidence = resp.confidence,
            breathCount = if (resp.breath) current.breathCount + 1 else current.breathCount,
            lastBreathAtMs = if (resp.breath) System.currentTimeMillis() else current.lastBreathAtMs,
            heartWaveform = heartWaveform.toList(),
            respWaveform = respWaveform.toList(),
        )
    }

    override fun onCleared() {
        super.onCleared()
        sensorManager.stop()
    }

    companion object {
        private const val WAVEFORM_SIZE = 200
        private const val RESP_WAVEFORM_SIZE = 300
    }
}
