/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.editor

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import androidx.appcompat.widget.TooltipCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.config.KeyboardRole
import splitties.dimensions.dp
import org.fcitx.fcitx5.android.utils.settingsColor

internal object EditorUi {
    fun button(context: Context, label: Int, tonal: Boolean = false, action: () -> Unit) =
        MaterialButton(ContextThemeWrapper(context, if (tonal)
            R.style.ThemeOverlay_Fcitx_KeyboardEditor_Tonal else R.style.ThemeOverlay_Fcitx_KeyboardEditor)).apply {
            setText(label)
            isAllCaps = false
            textSize = 14f
            minHeight = context.dp(48)
            minimumHeight = context.dp(48)
            setOnClickListener { action() }
        }

    fun settingRow(context: Context, label: Int, icon: Int = R.drawable.ic_settings_chevron, action: () -> Unit) =
        button(context, label, action = action).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setSingleLine(false)
            insetTop = 0
            insetBottom = 0
            setPaddingRelative(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
            setIconResource(icon)
            iconGravity = MaterialButton.ICON_GRAVITY_END
            iconSize = context.dp(20)
        }

    fun settingSwitch(context: Context, label: Int) = MaterialSwitch(context).apply {
        setText(label)
        textSize = 14f
        minimumHeight = context.dp(48)
        setPaddingRelative(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
    }

    fun keyboardRoleLabel(role: KeyboardRole) = when (role) {
        KeyboardRole.CHINESE -> R.string.keyboard_library_role_chinese
        KeyboardRole.ENGLISH -> R.string.keyboard_library_role_english
        KeyboardRole.NUMBER -> R.string.keyboard_library_role_number
        KeyboardRole.SYMBOL -> R.string.keyboard_library_role_symbol
        KeyboardRole.FUNCTION -> R.string.keyboard_library_role_function
    }

    fun icon(context: Context, drawable: Int, label: Int, action: () -> Unit) =
        MaterialButton(ContextThemeWrapper(context, R.style.ThemeOverlay_Fcitx_KeyboardEditor)).apply {
            text = ""
            setIconResource(drawable)
            iconSize = context.dp(20)
            iconPadding = 0
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minimumWidth = 0
            contentDescription = context.getString(label)
            TooltipCompat.setTooltipText(this, context.getString(label))
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
            layoutParams = LinearLayout.LayoutParams(context.dp(48), context.dp(48))
            setOnClickListener { action() }
        }

    /** Quiet editor grouping; the keyboard preview retains its own theme. */
    fun card(context: Context, content: View) = MaterialCardView(context).apply {
        radius = context.dp(12).toFloat()
        cardElevation = 0f
        strokeWidth = 0
        setCardBackgroundColor(context.settingsColor(com.google.android.material.R.attr.colorSurfaceContainerLow))
        addView(content)
    }

    /** Settings palette and rounded ripple tiles, independent of the rendered keyboard theme. */
    fun tile(view: TextView, emphasized: Boolean, customized: Boolean = false) {
        val context = view.context
        val drawable = (view.background as? RippleDrawable)?.getDrawable(0) as? MaterialShapeDrawable
            ?: MaterialShapeDrawable(ShapeAppearanceModel.builder()
                .setAllCornerSizes(context.dp(8).toFloat()).build()).also { shape ->
                view.background = RippleDrawable(
                    ColorStateList.valueOf(context.settingsColor(androidx.appcompat.R.attr.colorControlHighlight)),
                    shape, MaterialShapeDrawable(shape.shapeAppearanceModel).apply {
                        fillColor = ColorStateList.valueOf(Color.WHITE)
                    })
            }
        drawable.fillColor = ColorStateList.valueOf(context.settingsColor(if (emphasized)
            com.google.android.material.R.attr.colorSecondaryContainer else com.google.android.material.R.attr.colorSurfaceContainer))
        drawable.setStroke(context.dp(if (customized) 2 else 1).toFloat(), context.settingsColor(if (customized)
            com.google.android.material.R.attr.colorTertiary else com.google.android.material.R.attr.colorOutlineVariant))
        view.setTextColor(context.settingsColor(if (emphasized)
            com.google.android.material.R.attr.colorOnSecondaryContainer else com.google.android.material.R.attr.colorOnSurface))
        view.isFocusable = true
    }
}
