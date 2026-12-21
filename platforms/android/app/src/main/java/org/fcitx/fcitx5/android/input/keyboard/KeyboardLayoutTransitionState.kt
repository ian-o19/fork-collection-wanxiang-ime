/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

/**
 * Keeps a layout fade continuous when several scheme changes arrive in quick succession.
 *
 * A newer transition keeps an already-dimmed frame, but caps a nearly opaque frame at the
 * minimum fade alpha so rapid repeated switches remain visible. Generation tokens prevent a
 * cancelled animation's completion callback from clearing the state of a newer transition.
 */
internal class KeyboardLayoutTransitionState {
    internal data class Transition(
        val generation: Long,
        val startAlpha: Float
    )

    private var generation = 0L
    private var activeGeneration: Long? = null
    val isRunning: Boolean get() = activeGeneration != null

    fun begin(currentAlpha: Float): Transition {
        val startAlpha = minOf(currentAlpha.coerceIn(0f, 1f), START_ALPHA)
        val nextGeneration = ++generation
        activeGeneration = nextGeneration
        return Transition(nextGeneration, startAlpha)
    }

    fun finish(generation: Long): Boolean {
        if (activeGeneration != generation) return false
        activeGeneration = null
        return true
    }

    fun reset() {
        generation++
        activeGeneration = null
    }

    private companion object {
        const val START_ALPHA = 0.82f
    }
}
