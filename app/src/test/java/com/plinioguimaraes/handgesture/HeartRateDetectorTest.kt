package com.plinioguimaraes.handgesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Testes do [HeartRateDetector] usando um sinal de aceleração sintético que
 * imita o sismocardiograma: gravidade (DC), um pulso curto por batimento e
 * ruído. Rodam na JVM (sem dependências do Android).
 */
class HeartRateDetectorTest {

    private fun runWithHeartRate(bpm: Double): Float {
        val sampleRate = 50.0
        val dtNanos = (1_000_000_000.0 / sampleRate).toLong()
        val beatPeriodMs = 60_000.0 / bpm
        val totalMs = 30_000.0
        val rng = Random(42)

        val detector = HeartRateDetector(sampleRate)
        var lastBpm = 0f
        var t = 0L
        var ms = 0.0
        while (ms < totalMs) {
            // Fase dentro do ciclo cardíaco atual, em ms.
            val phaseMs = ms % beatPeriodMs
            // Pulso: bump gaussiano estreito no início do ciclo (~complexo de contração).
            val pulse = 0.6 * exp(-((phaseMs - 40.0) * (phaseMs - 40.0)) / (2 * 25.0 * 25.0))
            // Pequena oscilação secundária + ruído.
            val secondary = 0.15 * sin(2 * PI * phaseMs / beatPeriodMs)
            val noise = rng.nextDouble(-0.05, 0.05)
            val magnitude = (9.81 + pulse + secondary + noise).toFloat()

            val result = detector.addSample(magnitude, t)
            if (result.confidence > 0.5f) lastBpm = result.bpm

            t += dtNanos
            ms += 1000.0 / sampleRate
        }
        return lastBpm
    }

    @Test
    fun detectsHeartRateAround75Bpm() {
        val bpm = runWithHeartRate(75.0)
        assertTrue("BPM estimado ($bpm) deveria estar próximo de 75", kotlin.math.abs(bpm - 75.0) < 6.0)
    }

    @Test
    fun detectsHeartRateAround120Bpm() {
        val bpm = runWithHeartRate(120.0)
        assertTrue("BPM estimado ($bpm) deveria estar próximo de 120", kotlin.math.abs(bpm - 120.0) < 8.0)
    }

    @Test
    fun magnitudeIsEuclideanNorm() {
        assertEquals(5.0f, HeartRateDetector.magnitude(3f, 4f, 0f), 1e-4f)
    }
}
