/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as MaterialR
import org.fcitx.fcitx5.android.data.prefs.SettingsUiPreferences
import org.fcitx.fcitx5.android.databinding.SettingsHomeRimeActionsBinding
import org.fcitx.fcitx5.android.utils.settingsColor

/**
 * Theme-aware depth treatment for the two floating Rime maintenance actions.
 *
 * Every hue comes from the settings theme, so manual palettes, system Monet and keyboard-derived
 * colors all use the same rendering path. Depth is created from tonal variants of that hue rather
 * than a separately hard-coded accent color.
 */
internal object SettingsHomeRimeActionStyle {
    data class Palette(
        val primary: Int,
        val onPrimary: Int,
        val syncLabel: Int,
        val deployTop: Int,
        val deployMid: Int,
        val deployBottom: Int,
        val syncTop: Int,
        val syncMid: Int,
        val syncBottom: Int
    )

    fun resolve(context: Context): Palette {
        val primary = context.settingsColor(android.R.attr.colorAccent)
        val onPrimary = context.settingsColor(MaterialR.attr.colorOnPrimary)
        val primaryContainer = context.settingsColor(MaterialR.attr.colorPrimaryContainer)
        val surface = context.settingsColor(MaterialR.attr.colorSurface)
        val surfaceBright = context.settingsColor(MaterialR.attr.colorSurfaceBright)
        val surfaceContainerLow = context.settingsColor(MaterialR.attr.colorSurfaceContainerLow)
        val onSurfaceVariant = context.settingsColor(MaterialR.attr.colorOnSurfaceVariant)
        val dark = SettingsUiPreferences.isDark(context)

        val deployTop = ColorUtils.blendARGB(primary, Color.WHITE, if (dark) 0.16f else 0.28f)
        val deployBottom = ColorUtils.blendARGB(primary, Color.BLACK, if (dark) 0.24f else 0.20f)
        val syncTop = ColorUtils.blendARGB(surfaceBright, primaryContainer, if (dark) 0.30f else 0.22f)
        val syncMid = ColorUtils.blendARGB(surface, primaryContainer, if (dark) 0.42f else 0.28f)
        val syncBottom = ColorUtils.blendARGB(surfaceContainerLow, primaryContainer, if (dark) 0.58f else 0.48f)

        return Palette(
            primary = primary,
            onPrimary = onPrimary,
            syncLabel = ColorUtils.blendARGB(primary, onSurfaceVariant, 0.16f),
            deployTop = deployTop,
            deployMid = primary,
            deployBottom = deployBottom,
            syncTop = syncTop,
            syncMid = syncMid,
            syncBottom = syncBottom
        )
    }

    fun apply(context: Context, actions: SettingsHomeRimeActionsBinding) {
        val palette = resolve(context)
        val dark = SettingsUiPreferences.isDark(context)
        actions.settingsRimeRedeployCircle.background = circleSurface(context,
            intArrayOf(palette.deployTop, palette.deployMid, palette.deployBottom),
            ColorUtils.setAlphaComponent(Color.WHITE, if (dark) 0x70 else 0xA0),
            ColorUtils.setAlphaComponent(palette.onPrimary, 0x35),
            if (dark) 0x28 else 0x42
        )
        actions.settingsRimeSyncCircle.background = circleSurface(context,
            intArrayOf(palette.syncTop, palette.syncMid, palette.syncBottom),
            ColorUtils.setAlphaComponent(Color.WHITE, if (dark) 0x48 else 0xC0),
            ColorUtils.setAlphaComponent(palette.primary, 0x45),
            if (dark) 0x14 else 0x2A
        )
        actions.settingsRimeRedeployIcon.imageTintList =
            android.content.res.ColorStateList.valueOf(palette.onPrimary)
        actions.settingsRimeSyncIcon.imageTintList =
            android.content.res.ColorStateList.valueOf(palette.primary)
        actions.settingsRimeRedeployLabel.setTextColor(palette.primary)
        actions.settingsRimeSyncLabel.setTextColor(palette.syncLabel)

        setColoredShadow(actions.settingsRimeRedeployCircle, palette.primary, dark)
        setColoredShadow(actions.settingsRimeSyncCircle, palette.primary, dark)
    }

    private fun circleSurface(
        context: Context,
        colors: IntArray,
        stroke: Int,
        rim: Int,
        glossAlpha: Int
    ): LayerDrawable {
        val base = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(context, 1f), stroke)
        }
        // A translucent upper sheen gives the circle a glass-like light source without a bitmap.
        val gloss = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                ColorUtils.setAlphaComponent(Color.WHITE, glossAlpha),
                ColorUtils.setAlphaComponent(Color.WHITE, glossAlpha / 3),
                Color.TRANSPARENT
            )
        ).apply {
            shape = GradientDrawable.OVAL
        }
        // The thin inner rim keeps the edge readable against both bright and dark surfaces.
        val innerRim = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(dp(context, 1f), rim)
        }
        return LayerDrawable(arrayOf(base, gloss, innerRim))
    }

    private fun setColoredShadow(view: android.view.View, primary: Int, dark: Boolean) {
        view.outlineAmbientShadowColor = ColorUtils.setAlphaComponent(primary, if (dark) 0x50 else 0x38)
        view.outlineSpotShadowColor = ColorUtils.setAlphaComponent(
            ColorUtils.blendARGB(primary, Color.BLACK, if (dark) 0.22f else 0.32f),
            if (dark) 0x70 else 0x58
        )
    }

    private fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()
}
