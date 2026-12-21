/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.picker

import android.icu.lang.UCharacter
import android.icu.lang.UCharacter.EastAsianWidth
import android.icu.lang.UProperty
import androidx.annotation.StringRes
import org.fcitx.fcitx5.android.R

/** Width of the text a symbol key commits, independent of the selected keyboard font. */
internal enum class SymbolWidth(@StringRes val mark: Int, @StringRes val description: Int) {
    Full(R.string.symbol_panel_width_full_short, R.string.symbol_panel_width_full),
    Half(R.string.symbol_panel_width_half_short, R.string.symbol_panel_width_half),
    Mixed(R.string.symbol_panel_width_mixed_short, R.string.symbol_panel_width_mixed);

    companion object {
        // These ambiguous characters are used as Chinese punctuation in the built-in catalog.
        private val chinesePunctuation = "·—‘’“”…".map { it.code }.toSet()

        fun of(text: String): SymbolWidth {
            var width: SymbolWidth? = null
            var offset = 0
            while (offset < text.length) {
                val point = text.codePointAt(offset)
                offset += Character.charCount(point)
                when (Character.getType(point)) {
                    Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
                    Character.ENCLOSING_MARK.toInt(), Character.FORMAT.toInt(),
                    Character.CONTROL.toInt() -> continue
                }
                val emojiPresentation = text.getOrNull(offset) == '\uFE0F' &&
                    UCharacter.hasBinaryProperty(point, UProperty.EMOJI)
                val eastAsianWidth = UCharacter.getIntPropertyValue(point, UProperty.EAST_ASIAN_WIDTH)
                val wide = emojiPresentation || when (eastAsianWidth) {
                    EastAsianWidth.FULLWIDTH, EastAsianWidth.WIDE -> true
                    EastAsianWidth.AMBIGUOUS -> point in chinesePunctuation
                    else -> false
                }
                val current = if (wide) Full else Half
                if (width != null && width != current) return Mixed
                width = current
            }
            return width ?: Half
        }
    }
}
