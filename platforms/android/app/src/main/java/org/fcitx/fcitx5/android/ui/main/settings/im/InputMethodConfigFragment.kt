/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.im

import androidx.preference.PreferenceScreen
import androidx.fragment.app.activityViewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxAPI
import org.fcitx.fcitx5.android.core.RawConfig
import org.fcitx.fcitx5.android.ui.main.settings.FcitxPreferenceFragment
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.lazyRoute
import org.fcitx.fcitx5.android.utils.setSettingsIcon

/** Rime's remaining data-management entries reuse the existing engine descriptors. */
class InputMethodConfigFragment : FcitxPreferenceFragment() {
    val args by lazyRoute<SettingsRoute.InputMethodConfig>()
    private val mainModel: MainViewModel by activityViewModels()

    override fun getPageTitle(): String =
        if (args.uniqueName == "rime") getString(R.string.settings_rime_section_data) else args.name

    override suspend fun obtainConfig(fcitx: FcitxAPI): RawConfig =
        fcitx.getImConfig(args.uniqueName)

    override suspend fun saveConfig(fcitx: FcitxAPI, newConfig: RawConfig) {
        fcitx.setImConfig(args.uniqueName, newConfig)
    }

    override fun postDecoratePreferenceScreen(screen: PreferenceScreen) {
        if (args.uniqueName != "rime") return
        // The home owns scheme selection, deployment and engine variants.
        // Input & candidates owns PreeditMode and the password-field preference.
        screen.title = getString(R.string.settings_rime_section_data)
        val entries = (0 until screen.preferenceCount).map(screen::getPreference)
        for (preference in entries) {
            val (title, icon) = when (preference.key) {
                "UserDataDir" -> R.string.rime_data_directory to R.drawable.ic_settings_folder
                "DataDirManager" -> R.string.rime_data_directory_manager to R.drawable.ic_settings_folder_manage
                "ImportProfile" -> R.string.rime_import_profile_zip to R.drawable.ic_settings_archive_import
                "CleanDeployAction" -> R.string.rime_clean_deploy to R.drawable.ic_settings_home_deploy_24
                else -> {
                    screen.removePreference(preference)
                    continue
                }
            }
            preference.setTitle(title)
            preference.setSettingsIcon(icon)
            if (preference.key == "CleanDeployAction") {
                // Destructive maintenance is a separate, explicit action. Reuse the
                // home maintenance state so navigation cannot enqueue it twice.
                preference.setSummary(R.string.rime_clean_deploy_summary)
                preference.setOnPreferenceClickListener {
                    if (mainModel.canRunRimeMaintenance) {
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.rime_clean_deploy)
                            .setMessage(R.string.rime_clean_deploy_confirm)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                mainModel.requestRimeMaintenance(requireContext(), MainViewModel.RimeMaintenance.CleanDeploy)
                            }.show()
                    }
                    true
                }
                mainModel.rimeMaintenanceInProgress.observe(viewLifecycleOwner) { running ->
                    preference.isEnabled = running == null
                    preference.setTitle(if (running == MainViewModel.RimeMaintenance.CleanDeploy)
                        R.string.settings_home_action_deploying else R.string.rime_clean_deploy)
                }
            } else preference.widgetLayoutResource = R.layout.preference_settings_navigation
        }
    }
}
