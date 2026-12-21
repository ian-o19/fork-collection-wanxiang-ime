/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxKeyMapping
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.picker.PickerWindow
import org.fcitx.fcitx5.android.input.popup.PopupAction
import splitties.views.imageResource

@SuppressLint("ViewConstructor")
class NumberKeyboard(
    context: Context,
    theme: Theme,
) : BaseKeyboard(context, theme, { Layout }, { OperatorBar }, fitLabelsToKeyHeight = true) {

    override fun currentLayoutSignature(): String = Name

    companion object {
        const val Name = "Number"

        private const val SIDE_WIDTH = 0.17f
        private const val GRID_SIDE_WIDTH = SIDE_WIDTH / (1f - SIDE_WIDTH)

        private val OperatorBar = AuxBarConfig(
            position = AuxBarPosition.Left,
            sizePercent = SIDE_WIDTH * 100f,
            codeChoiceSymbols = listOf(
                "%", "+", "-", "/", "*", "=", "×", "÷", "(", ")", "^", "√", "±", "<", ">", "≈", ",",
            ),
            fullWidthBottomRow = true,
            symbolsOnly = true,
        )

        private fun digit(value: Int) =
            NumPadKey(value.toString(), FcitxKeyMapping.FcitxKey_KP_0 + value, 30f, 0f)

        val Layout: List<List<KeyDef>> = listOf(
            listOf(digit(1), digit(2), digit(3), BackspaceKey(GRID_SIDE_WIDTH)),
            listOf(
                digit(4), digit(5), digit(6),
                NumPadKey(
                    "@", FcitxKeyMapping.FcitxKey_at, 23f, GRID_SIDE_WIDTH, KeyDef.Appearance.Variant.Alternative,
                )
            ),
            listOf(
                digit(7), digit(8), digit(9),
                NumPadKey(
                    ".", FcitxKeyMapping.FcitxKey_KP_Decimal, 23f, GRID_SIDE_WIDTH, KeyDef.Appearance.Variant.Alternative,
                )
            ),
            listOf(
                LayoutSwitchKey("符号", PickerWindow.Key.Symbol.name, SIDE_WIDTH, iconSlot = "keys.symbols"),
                LayoutSwitchKey("←", TextKeyboard.Name, 0f, iconSlot = "system.back"),
                digit(0),
                MiniSpaceKey(0f),
                ReturnKey(SIDE_WIDTH)
            ),
        ).also { rows -> rows.forEach { row -> row.first().splitRowDisabled = true } }
    }

    val backspace: ImageKeyView? get() = findKeyViewById(R.id.button_backspace)
    val space: ImageKeyView? get() = findKeyViewById(R.id.button_mini_space)
    val `return`: ImageKeyView? get() = findKeyViewById(R.id.button_return)

    override fun onReturnDrawableUpdate(returnDrawable: Int) {
        `return`?.img?.imageResource = returnDrawable
    }

    override fun onReturnDrawableOverride(drawable: Drawable?) {
        if (drawable != null) {
            `return`?.img?.setImageDrawable(drawable)
        }
    }

    @SuppressLint("MissingSuperCall")
    override fun onPopupAction(action: PopupAction) {
        // leave empty on purpose to disable popup in NumberKeyboard
    }

}
