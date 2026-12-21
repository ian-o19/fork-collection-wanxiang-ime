/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutTransitionStateTest {
    @Test
    fun firstTransitionStartsAtDimmedAlpha() {
        val state = KeyboardLayoutTransitionState()

        val transition = state.begin(1f)

        assertEquals(0.82f, transition.startAlpha, 0.001f)
        assertTrue(state.finish(transition.generation))
    }

    @Test
    fun rapidSwitchNearCompletionRestartsVisibleFadeAndRejectsStaleCompletion() {
        val state = KeyboardLayoutTransitionState()
        val first = state.begin(1f)

        val second = state.begin(0.91f)

        assertEquals(0.82f, second.startAlpha, 0.001f)
        assertFalse(state.finish(first.generation))
        assertTrue(state.isRunning)
        assertTrue(state.finish(second.generation))
        assertFalse(state.isRunning)
    }

    @Test
    fun rapidSwitchAlreadyBelowMinimumKeepsTheDeeperFade() {
        val state = KeyboardLayoutTransitionState()

        val transition = state.begin(0.64f)

        assertEquals(0.64f, transition.startAlpha, 0.001f)
        assertTrue(state.finish(transition.generation))
    }

    @Test
    fun rapidSwitchBeforeFirstFrameKeepsTheInitialFade() {
        val state = KeyboardLayoutTransitionState()
        val first = state.begin(1f)

        val second = state.begin(first.startAlpha)

        assertEquals(first.startAlpha, second.startAlpha, 0.001f)
        assertFalse(state.finish(first.generation))
        assertTrue(state.finish(second.generation))
    }

    @Test
    fun resetInvalidatesPendingCompletionAndAllowsFreshTransition() {
        val state = KeyboardLayoutTransitionState()
        val first = state.begin(1f)

        state.reset()

        assertFalse(state.finish(first.generation))
        val next = state.begin(1f)
        assertEquals(0.82f, next.startAlpha, 0.001f)
        assertTrue(state.finish(next.generation))
    }
}
