package com.plinioguimaraes.handgesture

import java.util.ArrayDeque
import kotlin.math.sqrt

/**
 * Resultado da adição de uma amostra ao detector.
 *
 * @param filtered   valor do sinal após o passa-banda (para o gráfico de forma de onda)
 * @param beat       true se um batimento foi detectado nesta amostra
 * @param bpm        estimativa atual de batimentos por minuto (0 enquanto não há estimativa)
 * @param confidence 0..1 — quão consistentes estão os intervalos entre batimentos
 */
data class DetectorSample(
    val filtered: Float,
    val beat: Boolean,
    val bpm: Float,
    val confidence: Float,
)

/**
 * Detecta batimentos cardíacos a partir da aceleração medida quando o
 * celular é apoiado sobre o peito (sismocardiografia / balistocardiografia).
 *
 * Pipeline de processamento (inspirado no algoritmo de Pan-Tompkins para ECG):
 *   1. Passa-banda (remove a gravidade/respiração e o ruído de alta frequência)
 *   2. Derivada + elevação ao quadrado (realça os picos e os torna positivos)
 *   3. Integração por janela móvel (suaviza a energia do pulso)
 *   4. Limiar adaptativo + período refratário para marcar cada batimento
 *
 * As janelas temporais são medidas em nanossegundos (não em nº de amostras),
 * então o detector tolera variações na taxa de amostragem do sensor.
 */
class HeartRateDetector(sampleRateHz: Double) {

    // --- Faixa de frequências dos batimentos: ~0,8–4 Hz => 48–240 BPM ---
    private val highPass = Biquad.highPass(sampleRateHz, HIGH_PASS_HZ)
    private val lowPass = Biquad.lowPass(sampleRateHz, LOW_PASS_HZ)

    private var lastFiltered = 0.0
    private var initialized = false

    // Janela móvel de integração (energia): guarda pares (tempo, valor).
    private val window = ArrayDeque<TimedValue>()
    private var windowSum = 0.0

    // Detecção de pico no sinal integrado.
    private var prevIntegrated = 0.0
    private var rising = false
    private var lastBeatNanos = 0L

    // Limiar adaptativo (SPKI/NPKI do Pan-Tompkins).
    private var signalPeak = 0.0
    private var noisePeak = 0.0

    // Histórico dos instantes de batimento para calcular o BPM.
    private val beatIntervalsMs = ArrayDeque<Double>()
    private var lastAcceptedBeatNanos = 0L

    private var currentBpm = 0f
    private var currentConfidence = 0f

    /**
     * Adiciona uma amostra de magnitude de aceleração.
     *
     * @param magnitude  módulo do vetor de aceleração (m/s²)
     * @param timeNanos  timestamp do evento do sensor (SensorEvent.timestamp)
     */
    fun addSample(magnitude: Float, timeNanos: Long): DetectorSample {
        // 1) Passa-banda.
        val hp = highPass.process(magnitude.toDouble())
        val filtered = lowPass.process(hp)

        // 2) Derivada + quadrado (energia do pulso).
        val derivative = filtered - lastFiltered
        lastFiltered = filtered
        val energy = derivative * derivative

        // 3) Integração por janela móvel temporal.
        window.addLast(TimedValue(timeNanos, energy))
        windowSum += energy
        val cutoff = timeNanos - INTEGRATION_WINDOW_NANOS
        while (window.isNotEmpty() && window.peekFirst().time < cutoff) {
            windowSum -= window.pollFirst().value
        }
        val integrated = if (window.isEmpty()) 0.0 else windowSum / window.size

        // Aguarda estabilizar os filtros antes de detectar picos.
        if (!initialized) {
            if (lastBeatNanos == 0L) lastBeatNanos = timeNanos
            if (timeNanos - lastBeatNanos > WARMUP_NANOS) initialized = true
            prevIntegrated = integrated
            return DetectorSample(filtered.toFloat(), false, 0f, 0f)
        }

        // 4) Detecção de pico + limiar adaptativo + período refratário.
        var beat = false
        val threshold = noisePeak + THRESHOLD_FRACTION * (signalPeak - noisePeak)

        if (integrated > prevIntegrated) {
            rising = true
        } else if (integrated < prevIntegrated && rising) {
            // prevIntegrated era um máximo local (candidato a pico).
            rising = false
            val peakValue = prevIntegrated
            val sinceLastBeat = timeNanos - lastAcceptedBeatNanos

            if (peakValue > threshold && (lastAcceptedBeatNanos == 0L || sinceLastBeat > REFRACTORY_NANOS)) {
                // Batimento válido.
                signalPeak = SPKI_ALPHA * peakValue + (1 - SPKI_ALPHA) * signalPeak
                beat = true
                registerBeat(timeNanos)
                lastAcceptedBeatNanos = timeNanos
            } else {
                // Ruído: atualiza a estimativa de ruído.
                noisePeak = NPKI_ALPHA * peakValue + (1 - NPKI_ALPHA) * noisePeak
            }
        }
        prevIntegrated = integrated

        return DetectorSample(filtered.toFloat(), beat, currentBpm, currentConfidence)
    }

    private fun registerBeat(timeNanos: Long) {
        if (lastAcceptedBeatNanos != 0L) {
            val intervalMs = (timeNanos - lastAcceptedBeatNanos) / 1_000_000.0
            if (intervalMs in MIN_INTERVAL_MS..MAX_INTERVAL_MS) {
                beatIntervalsMs.addLast(intervalMs)
                while (beatIntervalsMs.size > MAX_INTERVALS) beatIntervalsMs.pollFirst()
                updateBpm()
            }
        }
    }

    private fun updateBpm() {
        if (beatIntervalsMs.size < MIN_INTERVALS) {
            currentConfidence = 0f
            return
        }
        val sorted = beatIntervalsMs.sorted()
        val median = sorted[sorted.size / 2]
        currentBpm = (60_000.0 / median).toFloat()

        // Confiança: quanto menor a variação relativa dos intervalos, maior.
        val mean = beatIntervalsMs.average()
        val variance = beatIntervalsMs.sumOf { (it - mean) * (it - mean) } / beatIntervalsMs.size
        val cv = sqrt(variance) / mean // coeficiente de variação
        currentConfidence = (1.0 - (cv / MAX_CV)).coerceIn(0.0, 1.0).toFloat()
    }

    private data class TimedValue(val time: Long, val value: Double)

    companion object {
        private const val HIGH_PASS_HZ = 0.8
        private const val LOW_PASS_HZ = 4.0

        private const val INTEGRATION_WINDOW_NANOS = 150_000_000L // 150 ms
        private const val WARMUP_NANOS = 2_000_000_000L           // 2 s
        private const val REFRACTORY_NANOS = 300_000_000L         // 300 ms => máx 200 BPM

        private const val THRESHOLD_FRACTION = 0.35
        private const val SPKI_ALPHA = 0.125
        private const val NPKI_ALPHA = 0.125

        private const val MIN_INTERVAL_MS = 300.0  // 200 BPM
        private const val MAX_INTERVAL_MS = 1500.0 // 40 BPM
        private const val MAX_INTERVALS = 8
        private const val MIN_INTERVALS = 3
        private const val MAX_CV = 0.30            // acima disso confiança ~ 0

        /** Módulo do vetor de aceleração. */
        fun magnitude(x: Float, y: Float, z: Float): Float =
            sqrt(x * x + y * y + z * z)
    }
}
