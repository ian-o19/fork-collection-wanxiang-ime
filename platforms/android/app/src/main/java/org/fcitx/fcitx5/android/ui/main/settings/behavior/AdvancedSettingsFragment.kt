/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior

import androidx.preference.PreferenceScreen
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceFragment
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.addPreference
import org.fcitx.fcitx5.android.utils.setSettingsIcon
import org.fcitx.fcitx5.android.utils.navigateWithAnim

/** Android input/window compatibility preferences; Rime is configured from its own page. */
class AdvancedSettingsFragment : ManagedPreferenceFragment(AppPrefs.getInstance().advanced) {
    override fun onPreferenceUiCreated(screen: PreferenceScreen) {
        for (index in 0 until screen.preferenceCount) {
            val preference = screen.getPreference(index)
            val icon = when (preference.key) {
                "ignore_system_cursor" -> R.drawable.ic_cursor_move
                "disable_animation" -> R.drawable.ic_baseline_stop_24
                "vivo_keypress_workaround" -> R.drawable.ic_settings_touch
                "ignore_system_window_insets" -> R.drawable.ic_settings_resize
                "keyboard_height_percent_base" -> R.drawable.ic_baseline_keyboard_24
                else -> continue
            }
            preference.setSettingsIcon(icon)
        }
        screen.addPreference(R.string.developer, icon = R.drawable.ic_baseline_code_24) {
            navigateWithAnim(SettingsRoute.Developer)
        }
    }
}
