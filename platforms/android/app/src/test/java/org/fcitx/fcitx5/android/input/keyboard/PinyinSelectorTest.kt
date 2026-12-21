/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.fcitx.fcitx5.android.core.CandidateAction
import org.fcitx.fcitx5.android.core.CandidateTabActionContext
import org.fcitx.fcitx5.android.core.CandidateTabActionTarget
import org.fcitx.fcitx5.android.core.toAuxBarAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinSelectorTest {
    private val session = 42L
    private val symbols = AuxBarConfig.defaultCodeChoiceSymbols

    private fun parseAuxBar(json: String) = AuxBarConfig.parse(Json.parseToJsonElement(
        """{"__meta__":{"aux_bar":$json}}"""
    ))

    @Test fun selectorIsOptInAndItsDefaultSymbolsHaveTheRequestedOrder() {
        val existing = parseAuxBar("""{"position":"left","size_percent":15}""")
        assertNull(existing?.codeChoiceSymbols)
        assertFalse(requireNotNull(existing).reservesBottomRow(4))
        val selector = parseAuxBar("""{"position":"left","size_percent":15,"code_choices":{}}""")
        assertEquals(listOf("，", "。", "？", "！"), selector?.codeChoiceSymbols?.take(4))
        assertTrue(symbols.size > 4)
    }

    @Test fun theEditorStoresWidthSymbolsAndBottomRowTogether() {
        val config = AuxBarConfig(AuxBarPosition.Left, 18f, listOf("·", "——", "🙂"), fullWidthBottomRow = true)
        assertEquals(config, parseAuxBar(JsonObject(config.toJsonFields()).toString()))
        assertTrue(config.reservesBottomRow(4))
        assertFalse(config.reservesBottomRow(1))
    }

    @Test fun inactiveOrPreviousEditorShowsSymbols() {
        for (composing in listOf(null, session - 1)) {
            val items = pinyinSelectorItems(symbols, emptyArray(), composing, session)
            assertEquals(symbols, items.map { it.label })
            assertTrue(items.all { it.inputSession == session && it.target == null })
        }
    }

    @Test fun codeChoicesKeepEngineOrderAndTheExactDropDownTargets() {
        val target = CandidateTabActionTarget(CandidateTabActionContext(session, 13), 4)
        val nextTarget = target.copy(id = 8)
        val stale = target.copy(context = target.context.copy(inputSession = session - 1))
        val tabs = arrayOf(choice("zhao", target), choice("", target, true),
            choice("cao", stale), choice("chao", nextTarget), choice("zh", null))
        val items = pinyinSelectorItems(symbols, tabs, session, session)
        assertEquals(listOf("zhao", "chao"), items.map { it.label })
        assertEquals(listOf(target, nextTarget), items.map { it.target })
    }

    @Test fun activeInputWithoutAvailableChoicesLeavesTheColumnEmpty() {
        assertTrue(pinyinSelectorItems(symbols, emptyArray(), session, session).isEmpty())
    }

    @Test fun eachLayerUsesEngineProvidedLabelsAndExactTargets() {
        val target = CandidateTabActionTarget(CandidateTabActionContext(session, 13), 0)
        val roots = arrayOf(choice("mi", target), choice("ng", target.copy(id = 1)))
        val first = pinyinSelectorItems(symbols, roots, session, session)
        assertEquals(listOf("mi", "ng"), first.map { it.label })
        assertEquals(roots.map { it.tabTarget }, first.map { it.target })

        val refreshedTarget = CandidateTabActionTarget(CandidateTabActionContext(session, 14), 0)
        val refined = arrayOf(choice("unrelated-raw-code", refreshedTarget).copy(convertedCode = "mǐ"))
        val converted = pinyinSelectorItems(symbols, refined, session, session).single()
        val original = pinyinSelectorItems(symbols, refined, session, session, showOriginalCodes = true).single()
        assertEquals("mǐ", converted.label)
        assertEquals("unrelated-raw-code", original.label)
        assertEquals(refreshedTarget, converted.target)
        assertEquals(refreshedTarget, original.target)

        val tab = refined.single()
        val auxiliary = tab.toAuxBarAction(showOriginalCode = false)
        assertEquals(converted.label, auxiliary.text)
        assertEquals(refreshedTarget, auxiliary.tabTarget)
        assertEquals(original.label, tab.toAuxBarAction(showOriginalCode = true).text)
        assertEquals(roots[0].text, roots[0].toAuxBarAction(showOriginalCode = false).text)
    }

    private fun choice(text: String, target: CandidateTabActionTarget?, separator: Boolean = false) =
        CandidateAction(target?.id ?: -1, text, separator, "", false, false, target)
}
