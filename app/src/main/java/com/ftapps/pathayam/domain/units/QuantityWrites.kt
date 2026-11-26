package com.ftapps.pathayam.domain.units

sealed interface QuantityWrite {
    data class Increment(val delta: Double) : QuantityWrite
    data class Assign(val value: Double) : QuantityWrite
}

object QuantityWrites {

    fun forDelta(stored: Double, delta: Double): QuantityWrite {
        val shown = stored.coerceAtLeast(0.0)
        val after = shown + delta
        return when {
            after <= 0.0 -> QuantityWrite.Assign(0.0)
            stored < 0.0 -> QuantityWrite.Assign(after)
            else -> QuantityWrite.Increment(delta)
        }
    }

    fun forTarget(stored: Double, target: Double): QuantityWrite {
        val shown = stored.coerceAtLeast(0.0)
        return when {
            target <= 0.0 -> QuantityWrite.Assign(0.0)
            stored < 0.0 -> QuantityWrite.Assign(target)
            else -> QuantityWrite.Increment(target - shown)
        }
    }
}
