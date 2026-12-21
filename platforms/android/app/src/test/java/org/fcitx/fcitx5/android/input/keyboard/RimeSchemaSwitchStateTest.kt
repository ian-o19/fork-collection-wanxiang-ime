/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RimeSchemaSwitchStateTest {
    @Test
    fun anEarlierCompletionCannotClearANewerRequestInTheSameEditor() {
        val state = RimeSchemaSwitchState()
        val first = state.begin(7)
        val second = state.begin(7)

        assertFalse(state.finish(first))
        assertTrue(state.isPending(7))
        assertTrue(state.finish(second))
        assertFalse(state.isPending(7))
    }

    @Test
    fun anOldEditorRequestIsHiddenAndCannotClearTheNewEditorRequest() {
        val state = RimeSchemaSwitchState()
        val previous = state.begin(7)
        assertFalse(state.isPending(8))

        val current = state.begin(8)
        assertFalse(state.finish(previous))
        assertTrue(state.isPending(8))
        assertTrue(state.finish(current))
        assertFalse(state.isPending(8))
    }
}
