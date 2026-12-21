/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.popup

import org.fcitx.fcitx5.android.core.Key
import org.fcitx.fcitx5.android.core.editorUnicode
import org.fcitx.fcitx5.android.input.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupKeyActionTest {

    @Test
    fun sharedMembersLeadTheDefaultAndConfiguredPopupCandidates() {
        val members = listOf("q", "w")
        val defaults = resolvePopupPresetKeys("q", null, sharedLetters = members).orEmpty()
        assertEquals(listOf("q", "w", "1", "Q"), defaults.toList())
        assertEquals(KeyAction.FcitxKeyAction("w"), popupKeyAction(defaults[1]))

        val presets = mapOf("q" to arrayOf("q", "#"), "Q W" to arrayOf("w", "@", "@"))
        val grouped = resolvePopupPresetKeys("q", presets, sharedLetters = members).orEmpty()
        assertEquals(listOf("q", "w", "@"), grouped.toList())
        val legacy = resolvePopupPresetKeys("q", presets - "Q W", sharedLetters = members).orEmpty()
        assertEquals(listOf("q", "w", "#"), legacy.toList())
    }

    @Test
    fun validSingleCodePointUsesFcitxAction() {
        assertTrue(
            popupKeyAction("é") { true } is KeyAction.FcitxKeyAction
        )
    }

    @Test
    fun multiCodePointTextUsesCommitAction() {
        val text = "👨‍💻"
        assertEquals(
            KeyAction.CommitAction(text),
            popupKeyAction(text) { true }
        )
    }

    @Test
    fun invalidSingleCodePointUsesCommitAction() {
        val text = "�"
        assertEquals(
            KeyAction.CommitAction(text),
            popupKeyAction(text) { false }
        )
    }

    @Test
    fun emptyTextUsesCommitAction() {
        assertEquals(
            KeyAction.CommitAction(""),
            popupKeyAction("") { true }
        )
    }

    @Test
    fun bundledSingleCodePointCandidatesKeepTheirLiteralFallback() {
        val candidates = PopupPreset.values.asSequence().flatMap { it.asSequence() }.distinct()
        for (text in candidates.filter { it.codePointCount(0, it.length) == 1 }) {
            when (val action = popupKeyAction(text)) {
                is KeyAction.FcitxKeyAction -> assertEquals(
                    "$text must survive an unhandled Rime key",
                    text.codePointAt(0),
                    Key.parse(action.act).keySym.editorUnicode
                )
                is KeyAction.CommitAction -> assertEquals(text, action.text)
                else -> throw AssertionError("Unexpected popup action for $text: $action")
            }
        }
    }
}
