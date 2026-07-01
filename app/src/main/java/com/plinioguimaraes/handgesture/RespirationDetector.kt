package com.plinioguimaraes.handgesture

import java.util.ArrayDeque
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Resultado da adição de uma amostra ao detector de respiração.
 *
 * @param filtered   sinal respiratório filtrado (para o gráfico)
 * @param breath     true se uma respiração (inspiração) foi detectada
 * @param rpm        respirações por minuto (0 enquanto não há estimativa)
 * @param confidence 0..1 — consistência dos intervalos respiratórios
 */
data class RespirationSample(
    val filtered: Float,
    val breath: Boolean,
    val rpm: Float,
    val confidence: Float,
)

/**
 * Detecta a frequência respiratória a partir do acelerômetro, com o celular
 * apoiado no peito. Enquanto os batimentos aparecem em alta frequência
 * (~0,8–4 Hz), a respiração é um movimento lento (~0,1–0,5 Hz): a caixa
 * torácica sobe e desce, inclinando levemente o aparelho e mudando como a
 * gravidade se projeta nos eixos horizontais.
 *
 * Pipeline:
 *   1. Estima a gravidade com um passa-baixas forte em cada eixo (remove
 *      batimentos e ruído, preserva o movimento respiratório).
 *   2. Calcula a inclinação do aparelho com sinal (pitch + roll, via atan2).
 *      Diferente do módulo `√(gx²+gy²)`, o ângulo com sinal preserva a
 *      frequência fundamental da respiração mesmo com o celular quase plano
 *      (o módulo retificaria o sinal, dobrando a frequência).
 *   3. Passa-banda ~0,1–0,6 Hz nesse ângulo (remove a inclinação de repouso/DC).
 *   4. Detecta picos com limiar adaptativo e período refratário longo.
 */
class RespirationDetector(sampleRateHz: Double) {

    // Passa-baixas por eixo => estimativa da gravidade (mantém a respiração).
    private val gravityX = Biquad.lowPass(sampleRateHz, GRAVITY_CUTOFF_HZ)
    private val gravityY = Biquad.lowPass(sampleRateHz, GRAVITY_CUTOFF_HZ)
    private val gravityZ = Biquad.lowPass(sampleRateHz, GRAVITY_CUTOFF_HZ)

    // Passa-banda do sinal respiratório.
    private val highPass = Biquad.highPass(sampleRateHz, HIGH_PASS_HZ)
    private val lowPass = Biquad.lowPass(sampleRateHz, LOW_PASS_HZ)

    private var initialized = false
    private var startNanos = 0L

    // Detecção de pico.
    private var prevFiltered = 0.0
    private var rising = false
    private var envelope = 0.0
    private var lastBreathNanos = 0L

    private val intervalsMs = ArrayDeque<Double>()
    private var currentRpm = 0f
    private var currentConfidence = 0f

    /**
     * Adiciona uma amostra bruta do acelerômetro.
     *
     * @param x, y, z   componentes da aceleração (m/s²)
     * @param timeNanos timestamp do evento (SensorEvent.timestamp)
     */
    fun addSample(x: Float, y: Float, z: Float, timeNanos: Long): RespirationSample {
        // 1) Gravidade em cada eixo.
        val gx = gravityX.process(x.toDouble())
        val gy = gravityY.process(y.toDouble())
        val gz = gravityZ.process(z.toDouble())

        // 2) Inclinação com sinal (pitch + roll). Preserva a frequência
        //    fundamental da respiração (o módulo retificaria).
        val pitch = atan2(gx, sqrt(gy * gy + gz * gz))
        val roll = atan2(gy, sqrt(gx * gx + gz * gz))
        val tilt = pitch + roll

        // 3) Passa-banda respiratório.
        val hp = highPass.process(tilt)
        val filtered = lowPass.process(hp)

        if (!initialized) {
            if (startNanos == 0L) startNanos = timeNanos
            if (timeNanos - startNanos > WARMUP_NANOS) initialized = true
            prevFiltered = filtered
            return RespirationSample(filtered.toFloat(), false, 0f, 0f)
        }

        // Envelope decadente para o limiar adaptativo.
        val absVal = if (filtered < 0) -filtered else filtered
        envelope = maxOf(envelope * ENVELOPE_DECAY, absVal)
        val threshold = THRESHOLD_FRACTION * envelope

        // 4) Detecção de pico (máximo local acima do limiar + refratário).
        var breath = false
        if (filtered > prevFiltered) {
            rising = true
        } else if (filtered < prevFiltered && rising) {
            rising = false
            val peak = prevFiltered
            val sinceLast = timeNanos - lastBreathNanos
            if (peak > threshold && (lastBreathNanos == 0L || sinceLast > REFRACTORY_NANOS)) {
                breath = true
                registerBreath(timeNanos)
                lastBreathNanos = timeNanos
            }
        }
        prevFiltered = filtered

        return RespirationSample(filtered.toFloat(), breath, currentRpm, currentConfidence)
    }

    private fun registerBreath(timeNanos: Long) {
        if (lastBreathNanos != 0L) {
            val intervalMs = (timeNanos - lastBreathNanos) / 1_000_000.0
            if (intervalMs in MIN_INTERVAL_MS..MAX_INTERVAL_MS) {
                intervalsMs.addLast(intervalMs)
                while (intervalsMs.size > MAX_INTERVALS) intervalsMs.pollFirst()
                updateRpm()
            }
        }
    }

    private fun updateRpm() {
        if (intervalsMs.size < MIN_INTERVALS) {
            currentConfidence = 0f
            return
        }
        val sorted = intervalsMs.sorted()
        val median = sorted[sorted.size / 2]
        currentRpm = (60_000.0 / median).toFloat()

        val mean = intervalsMs.average()
        val variance = intervalsMs.sumOf { (it - mean) * (it - mean) } / intervalsMs.size
        val cv = sqrt(variance) / mean
        currentConfidence = (1.0 - (cv / MAX_CV)).coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        private const val GRAVITY_CUTOFF_HZ = 0.7 // isola a gravidade/respiração dos batimentos
        private const val HIGH_PASS_HZ = 0.1      // 6 rpm
        private const val LOW_PASS_HZ = 0.6       // 36 rpm

        private const val WARMUP_NANOS = 4_000_000_000L   // 4 s
        private const val REFRACTORY_NANOS = 1_000_000_000L // 1 s => máx 60 rpm
        private const val ENVELOPE_DECAY = 0.995
        private const val THRESHOLD_FRACTION = 0.30

        private const val MIN_INTERVAL_MS = 1_200.0  // 50 rpm
        private const val MAX_INTERVAL_MS = 10_000.0 // 6 rpm
        private const val MAX_INTERVALS = 6
        private const val MIN_INTERVALS = 3
        private const val MAX_CV = 0.35
    }
}
