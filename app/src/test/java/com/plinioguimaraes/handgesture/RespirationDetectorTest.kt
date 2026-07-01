package com.plinioguimaraes.handgesture

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Testes do [RespirationDetector] com um sinal sintético: o celular deitado
 * no peito inclina lentamente com a respiração (gravidade projetada nos
 * eixos), somada a uma pequena perturbação de batimentos e ruído.
 */
class RespirationDetectorTest {

    private fun runWithRate(rpm: Double, heartBpm: Double = 70.0): Float {
        val sampleRate = 50.0
        val dtNanos = (1_000_000_000.0 / sampleRate).toLong()
        val fBreath = rpm / 60.0
        val fHeart = heartBpm / 60.0
        val totalMs = 60_000.0
        val rng = Random(7)
        val g = 9.81
        val tiltAmp = 0.06 // rad (~3.4°)

        val detector = RespirationDetector(sampleRate)
        var lastRpm = 0f
        var t = 0L
        var ms = 0.0
        while (ms < totalMs) {
            val sec = ms / 1000.0
            // Inclinação respiratória em torno do eixo y: rotaciona a gravidade
            // no plano x-z.
            val theta = tiltAmp * sin(2 * PI * fBreath * sec)
            val gx = g * sin(theta)
            val gz = g * cos(theta)
            // Pequena perturbação de batimentos (alta frequência) + ruído.
            val beat = 0.05 * sin(2 * PI * fHeart * sec)
            val noise = rng.nextDouble(-0.03, 0.03)
            val x = (gx + beat + noise).toFloat()
            val y = (0.0 + noise).toFloat()
            val z = (gz + beat + noise).toFloat()

            val r = detector.addSample(x, y, z, t)
            if (r.confidence > 0.5f) lastRpm = r.rpm

            t += dtNanos
            ms += 1000.0 / sampleRate
        }
        return lastRpm
    }

    @Test
    fun detectsRespirationAround15Rpm() {
        val rpm = runWithRate(15.0)
        assertTrue("RPM estimado ($rpm) deveria estar próximo de 15", kotlin.math.abs(rpm - 15.0) < 3.0)
    }

    @Test
    fun detectsRespirationAround24Rpm() {
        val rpm = runWithRate(24.0)
        assertTrue("RPM estimado ($rpm) deveria estar próximo de 24", kotlin.math.abs(rpm - 24.0) < 4.0)
    }
}
