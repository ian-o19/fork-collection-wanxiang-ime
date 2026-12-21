/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.core.CandidateAction
import org.fcitx.fcitx5.android.core.CandidateTabActionTarget
import org.fcitx.fcitx5.android.core.codeChoiceLabel

internal data class PinyinSelectorItem(
    val label: String,
    val inputSession: Long,
    val target: CandidateTabActionTarget? = null,
)

internal fun pinyinSelectorItems(
    symbols: List<String>,
    tabs: Array<CandidateAction>,
    composingSession: Long?,
    inputSession: Long,
    showOriginalCodes: Boolean = false,
): List<PinyinSelectorItem> {
    if (composingSession != inputSession) {
        return symbols.map { PinyinSelectorItem(it, inputSession) }
    }
    return tabs.mapNotNull { tab ->
        val target = tab.tabTarget ?: return@mapNotNull null
        if (tab.isSeparator || tab.text.isBlank() ||
            target.context.inputSession != inputSession) return@mapNotNull null
        PinyinSelectorItem(tab.codeChoiceLabel(showOriginalCodes), inputSession, target)
    }
}
