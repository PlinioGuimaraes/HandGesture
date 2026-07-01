package com.plinioguimaraes.handgesture

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Filtro IIR biquad de 2ª ordem (fórmulas "RBJ Audio EQ Cookbook").
 *
 * Usado para montar o passa-banda que isola a faixa de frequências dos
 * batimentos cardíacos no sinal do acelerômetro. Implementado em forma
 * direta II transposta, processando uma amostra por vez em streaming.
 */
class Biquad private constructor(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
) {
    private var z1 = 0.0
    private var z2 = 0.0

    /** Processa uma amostra e devolve a saída filtrada. */
    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    /** Zera o estado interno do filtro. */
    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    companion object {
        /** Filtro passa-baixas (Butterworth por padrão com q = 0.707). */
        fun lowPass(sampleRate: Double, cutoffHz: Double, q: Double = 0.7071): Biquad {
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val b0 = (1.0 - cosW0) / 2.0
            val b1 = 1.0 - cosW0
            val b2 = (1.0 - cosW0) / 2.0
            val a0 = 1.0 + alpha
            val a1 = -2.0 * cosW0
            val a2 = 1.0 - alpha
            return Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }

        /** Filtro passa-altas (Butterworth por padrão com q = 0.707). */
        fun highPass(sampleRate: Double, cutoffHz: Double, q: Double = 0.7071): Biquad {
            val w0 = 2.0 * PI * cutoffHz / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val b0 = (1.0 + cosW0) / 2.0
            val b1 = -(1.0 + cosW0)
            val b2 = (1.0 + cosW0) / 2.0
            val a0 = 1.0 + alpha
            val a1 = -2.0 * cosW0
            val a2 = 1.0 - alpha
            return Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }
    }
}
