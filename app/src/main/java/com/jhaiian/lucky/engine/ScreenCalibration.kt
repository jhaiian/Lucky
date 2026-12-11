package com.jhaiian.lucky.engine

import kotlin.math.pow

data class ScreenCalibration(val black: Int = 0, val white: Int = 0, val gamma: Int = 0) {
    val isNeutral: Boolean get() = black == 0 && white == 0 && gamma == 0

    val blackLift: Float get() = lift(black)

    val whiteLift: Float get() = lift(white)

    val gammaShift: Float get() = gamma.coerceIn(-STEPS, STEPS) * GAMMA_STEP

    fun apply(value: Float): Float {
        if (isNeutral) return value.coerceIn(0f, 1f)
        var v = value.coerceIn(0f, 1f).pow(1f + gammaShift)
        v += blackLift * v * (1f - v).pow(12)
        v -= whiteLift * (1f - v) * v.pow(12)
        return v.coerceIn(0f, 1f)
    }

    companion object {
        const val STEPS = 10
        private const val LIFT_STEP = 0.25f
        private const val DROP_STEP = 0.06f
        private const val GAMMA_STEP = 0.02f

        private fun lift(step: Int): Float {
            val clamped = step.coerceIn(-STEPS, STEPS)
            return if (clamped > 0) clamped * LIFT_STEP else clamped * DROP_STEP
        }
    }
}
