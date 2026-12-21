/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.data.prefs

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager

/** Motion belongs to the settings shell, independently of keyboard animation preferences. */
object SettingsUiMotionPreferences {
    const val KEY_ENTER = "settings_ui_motion_enter"
    const val KEY_RETURN = "settings_ui_motion_return"
    const val KEY_DURATION = "settings_ui_motion_duration"
    const val KEY_PREDICTIVE = "settings_ui_motion_predictive"
    const val DURATION_FAST = 180L
    const val DURATION_STANDARD = 240L
    const val DURATION_SLOW = 320L

    enum class Style(val value: String) {
        FOLLOW("follow"), HORIZONTAL("horizontal"), VERTICAL("vertical"),
        SCALE("scale"), FADE("fade"), NONE("none");

        companion object {
            fun fromValue(value: String?, fallback: Style): Style =
                entries.firstOrNull { it.value == value } ?: fallback
        }
    }

    data class Selection(
        val enter: Style = Style.FADE,
        val returning: Style = Style.FOLLOW,
        val durationMillis: Long = DURATION_FAST,
        val predictiveBack: Boolean = false
    ) {
        val returnStyle: Style get() = if (returning == Style.FOLLOW) enter else returning
        val hasAnimation: Boolean get() = enter != Style.NONE || returnStyle != Style.NONE
    }

    fun read(context: Context): Selection {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val enter = Style.fromValue(prefs.getString(KEY_ENTER, null), Style.FADE)
            .takeUnless { it == Style.FOLLOW } ?: Style.FADE
        return Selection(
            enter = enter,
            returning = Style.fromValue(prefs.getString(KEY_RETURN, null), Style.FOLLOW),
            // Preserve the selected speed tier from the original 180/300/450 ms settings.
            durationMillis = when (prefs.getString(KEY_DURATION, null)?.toLongOrNull()) {
                350L, DURATION_FAST -> DURATION_FAST
                450L, 650L, DURATION_SLOW -> DURATION_SLOW
                300L, DURATION_STANDARD -> DURATION_STANDARD
                else -> DURATION_FAST
            },
            predictiveBack = prefs.getBoolean(KEY_PREDICTIVE, false)
        )
    }

    fun save(context: Context, selection: Selection) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString(KEY_ENTER, selection.enter.value)
            putString(KEY_RETURN, selection.returning.value)
            putString(KEY_DURATION, selection.durationMillis.toString())
            putBoolean(KEY_PREDICTIVE, selection.predictiveBack)
        }
    }
}
