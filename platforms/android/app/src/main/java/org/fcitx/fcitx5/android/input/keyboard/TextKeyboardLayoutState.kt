/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import kotlinx.serialization.json.JsonObject
import org.fcitx.fcitx5.android.core.InputMethodEntry

/**
 * Layout state owned by one [TextKeyboard] instance.
 *
 * Layout resolution used to read the shared `TextKeyboard.ime` companion field, so any
 * instance receiving an input method update — notably the keyboard previews in settings —
 * replaced the layout context of the real keyboard. Every keyboard now resolves its layout
 * and its aux bar from its own state, while the companion field keeps mirroring the real
 * input method for window-level callers such as keyboard height resolution.
 */
internal class TextKeyboardLayoutState(
    var ime: InputMethodEntry? = null,
    val previewUppercaseLetters: Boolean? = null,
    val previewLayout: JsonObject? = null,
    val previewLayoutId: String? = null,
) {
    // Editor instances can render different drafts under the same layout name.
    val draftKeyDefs = previewLayout?.let { mutableMapOf<String, List<List<KeyDef>>>() }

    /**
     * 本次布局要用的排列（普通 / 分体），由 [BaseKeyboard] 每趟布局开始时写入，
     * 见 `BaseKeyboard.reloadLayout`。
     *
     * 放在实例状态里而不是读全局：设置页的预览键盘可能被强制成另一种排列（用户正在编辑
     * 的正是那一份），它绝不能顺手把真实键盘的排列也改掉。
     */
    var variant: LayoutVariant = LayoutVariant.Docked

    /** Key shared by parsed KeyDefs and the matching row views. */
    var rowCacheKey: String = ""

    /** Null means letter casing follows the current input mode. */
    var uppercaseLetters: Boolean? = null

    /** Aux bar config resolved by the last layout pass of this keyboard. */
    var auxBarConfig: AuxBarConfig? = null

    /** Raw aux bar keys resolved by the last layout pass of this keyboard. */
    var auxBarKeys: List<Map<String, Any?>> = emptyList()

    private data class AuxBarKeyDefsCacheKey(
        val keys: List<Map<String, Any?>>,
        val schemaId: String,
        val subModeLabel: String,
        val subModeName: String,
        val legacySwipeTargetIsUp: Boolean
    )

    private val auxBarKeyDefsCache =
        java.util.LinkedHashMap<AuxBarKeyDefsCacheKey, List<KeyDef>>(8, 0.75f, true)

    fun getLayout(variant: LayoutVariant): List<List<KeyDef>> {
        this.variant = variant
        return TextKeyboard.getLayout(this)
    }

    /**
     * Keep KeyDef identities stable while raw definitions and their IME-dependent
     * label/swipe context are unchanged. BaseKeyboard relies on those identities to
     * retain the corresponding auxiliary-key views across layout reloads.
     */
    fun getAuxBarKeyDefs(): List<KeyDef> {
        val currentIme = ime
        val cacheKey = AuxBarKeyDefsCacheKey(
            keys = auxBarKeys.map { it.toMap() },
            schemaId = TextKeyboard.layoutSchemaId(currentIme),
            subModeLabel = currentIme?.subMode?.label.orEmpty(),
            subModeName = currentIme?.subMode?.name.orEmpty(),
            legacySwipeTargetIsUp = TextKeyboard.legacySwipeTargetIsUp()
        )
        auxBarKeyDefsCache[cacheKey]?.let { return it }
        val parsed = TextKeyboard.getAuxBarKeyDefs(this)
        auxBarKeyDefsCache[cacheKey] = parsed
        if (auxBarKeyDefsCache.size > 8) {
            val eldest = auxBarKeyDefsCache.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            }
        }
        return parsed
    }
}
