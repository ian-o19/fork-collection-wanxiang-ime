/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.main.settings

import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import org.fcitx.fcitx5.android.ui.main.settings.group.SettingsGroupSpecs

/** Older engine settings shortcuts now open Input & candidates. */
class LegacyEngineSettingsFragment : Fragment() {
    override fun onStart() {
        super.onStart()
        val controller = findNavController()
        val legacyDestination = controller.currentDestination?.id ?: return
        controller.navigate(SettingsRoute.SettingsGroup(SettingsGroupSpecs.ID_INPUT)) {
            popUpTo(legacyDestination) { inclusive = true }
            launchSingleTop = true
        }
    }
}
