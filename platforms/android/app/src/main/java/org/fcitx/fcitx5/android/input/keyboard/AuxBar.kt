/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull

enum class AuxBarPosition { Top, Bottom, Left, Right, AbovePreedit }

data class AuxBarConfig(
    val position: AuxBarPosition,
    val sizePercent: Float,
    val codeChoiceSymbols: List<String>? = null,
    val fullWidthBottomRow: Boolean = false,
    val symbolsOnly: Boolean = false,
) {
    companion object {
        val defaultCodeChoiceSymbols = listOf("，", "。", "？", "！", "、", "；", "：", "…", "（", "）", "「", "」")

        internal fun parse(layout: JsonElement?): AuxBarConfig? {
            val meta = (layout as? JsonObject)?.get("__meta__") as? JsonObject ?: return null
            val bar = meta["aux_bar"] as? JsonObject ?: return null
            val position = when ((bar["position"] as? JsonPrimitive)?.content) {
                "top" -> AuxBarPosition.Top
                "bottom" -> AuxBarPosition.Bottom
                "left" -> AuxBarPosition.Left
                "right" -> AuxBarPosition.Right
                "above_preedit" -> AuxBarPosition.AbovePreedit
                else -> return null
            }
            val size = if (position == AuxBarPosition.AbovePreedit) 0f else
                (bar["size_percent"] as? JsonPrimitive)?.floatOrNull
                    ?.takeIf { it.isFinite() }?.coerceIn(5f, 95f) ?: return null
            val selector = (bar["code_choices"] as? JsonObject)?.takeIf { position == AuxBarPosition.Left }
            val symbols = selector?.let {
                (it["symbols"] as? JsonArray).orEmpty()
                    .mapNotNull { item -> (item as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.content }
                    .map(String::trim).filter(String::isNotEmpty)
                    .ifEmpty { defaultCodeChoiceSymbols }
            }
            val fullWidthBottomRow = (selector?.get("full_width_bottom_row") as? JsonPrimitive)?.booleanOrNull == true
            val symbolsOnly = (selector?.get("symbols_only") as? JsonPrimitive)?.booleanOrNull == true
            return AuxBarConfig(position, size, symbols, fullWidthBottomRow, symbolsOnly)
        }
    }

    internal fun toJsonFields(): MutableMap<String, JsonElement> {
        val positionValue = when (position) {
            AuxBarPosition.Top -> "top"
            AuxBarPosition.Bottom -> "bottom"
            AuxBarPosition.Left -> "left"
            AuxBarPosition.Right -> "right"
            AuxBarPosition.AbovePreedit -> "above_preedit"
        }
        return mutableMapOf<String, JsonElement>(
            "position" to JsonPrimitive(positionValue),
            "size_percent" to JsonPrimitive(sizePercent),
        ).apply {
            codeChoiceSymbols?.let { symbols ->
                val selector = mutableMapOf<String, JsonElement>("symbols" to JsonArray(symbols.map(::JsonPrimitive)))
                if (fullWidthBottomRow) selector["full_width_bottom_row"] = JsonPrimitive(true)
                if (symbolsOnly) selector["symbols_only"] = JsonPrimitive(true)
                this["code_choices"] = JsonObject(selector)
            }
        }
    }

    internal fun reservesBottomRow(rowCount: Int): Boolean =
        position == AuxBarPosition.Left && codeChoiceSymbols != null && fullWidthBottomRow && rowCount > 1

    /**
     * 分体侧栏的百分比基准扣除设定中缝；其余位置/普通排列沿用原尺寸。
     * 侧栏与主键一起按整体宽度的 (1 - g) 缩放，保持普通排列里配好的宽度关系。
     */
    fun resolveSizeFraction(variant: LayoutVariant, splitGapFraction: Float): Float {
        val fraction = sizePercent / 100f
        if (symbolsOnly || !variant.isSplit ||
            (position != AuxBarPosition.Left && position != AuxBarPosition.Right)
        ) {
            return fraction
        }
        return fraction * (1f - splitGapFraction)
    }

    /**
     * 侧栏收窄后，主区由 (1 - p) 扩大到 (1 - p * (1 - g))。
     * 行内已有 (1 - g) 缩放，再乘此修正值，避免释放的侧栏宽度重新分给主键。
     */
    fun resolveKeyAreaScale(variant: LayoutVariant, splitGapFraction: Float): Float {
        if (!variant.isSplit || (position != AuxBarPosition.Left && position != AuxBarPosition.Right)) {
            return 1f
        }
        return (1f - sizePercent / 100f) / (1f - resolveSizeFraction(variant, splitGapFraction))
    }
}
