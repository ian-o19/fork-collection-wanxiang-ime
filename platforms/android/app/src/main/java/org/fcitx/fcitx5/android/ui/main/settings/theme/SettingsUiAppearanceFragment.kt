/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.theme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import kotlin.math.roundToInt
import androidx.fragment.app.activityViewModels
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceViewHolder
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.SettingsUiPreferences
import org.fcitx.fcitx5.android.data.prefs.SettingsUiPreferences.Selection
import org.fcitx.fcitx5.android.ui.common.PaddingPreferenceFragment
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.ui.main.settings.search.scrollToPendingPreference
import org.fcitx.fcitx5.android.utils.navigateWithAnim
import org.fcitx.fcitx5.android.utils.setSettingsIcon
import org.fcitx.fcitx5.android.utils.settingsColor

/**
 * Appearance controls use the same preference rows as other settings.
 *
 * Each row is saved and applied on the spot: mode, theme resource, dynamic colors, the AMOLED
 * overlay and the keyboard palette are all decided in [org.fcitx.fcitx5.android.ui.common.SettingsUiActivity.onCreate],
 * so a change becomes visible through one rebuild of the page itself.
 */
class SettingsUiAppearanceFragment : PaddingPreferenceFragment() {
    private val viewModel: MainViewModel by activityViewModels()
    private var selection = Selection()
    private var rebuildScheduled = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val rebuildRunnable = Runnable {
        rebuildScheduled = false
        val activity = activity ?: return@Runnable
        if (!isAdded || activity.isFinishing || activity.isDestroyed) return@Runnable
        // A closing preference dialog removes its fragment through a queued transaction; run it
        // first so the rebuild does not restore the dialog the user just dismissed.
        if (!parentFragmentManager.isStateSaved) parentFragmentManager.executePendingTransactions()
        activity.recreate()
    }
    private lateinit var mode: ListPreference
    private lateinit var pureBlack: SwitchPreferenceCompat
    private lateinit var colorSource: ColorSourcePreference
    private lateinit var palettes: PalettePreference

    private val paletteOptions = listOf(
        SettingsUiPreferences.PALETTE_COMPAT to R.string.settings_ui_palette_compat,
        SettingsUiPreferences.PALETTE_SEA_SALT to R.string.settings_ui_palette_sea_salt,
        SettingsUiPreferences.PALETTE_PINE to R.string.settings_ui_palette_pine,
        SettingsUiPreferences.PALETTE_BERRY to R.string.settings_ui_palette_berry,
        SettingsUiPreferences.PALETTE_AMBER to R.string.settings_ui_palette_amber,
        SettingsUiPreferences.PALETTE_WISTERIA to R.string.settings_ui_palette_wisteria,
        SettingsUiPreferences.PALETTE_GRAPHITE to R.string.settings_ui_palette_graphite,
        SettingsUiPreferences.PALETTE_MORANDI to R.string.settings_ui_palette_morandi
    )

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        selection = SettingsUiPreferences.read(requireContext())
        preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())

        category(R.string.settings_ui_display)
        mode = choice("settings_ui_mode", R.string.settings_ui_mode_title, listOf(
            SettingsUiPreferences.MODE_SYSTEM to R.string.settings_ui_mode_system,
            SettingsUiPreferences.MODE_LIGHT to R.string.settings_ui_mode_light,
            SettingsUiPreferences.MODE_DARK to R.string.settings_ui_mode_dark
        )) { commit(selection.copy(mode = it)) }
        pureBlack = toggle(SettingsUiPreferences.KEY_PURE_BLACK,
            R.string.settings_ui_pure_black, R.string.settings_ui_pure_black_summary
        ) { commit(selection.copy(pureBlack = it)) }

        category(R.string.settings_ui_color_title)
        colorSource = ColorSourcePreference(requireContext()).apply {
            setOnPreferenceChangeListener { _, value ->
                val source = value as String
                if (!SettingsUiPreferences.isColorSourceAvailable(source)) false
                else {
                    commit(SettingsUiPreferences.withColorSource(selection, source))
                    true
                }
            }
        }.also { preferenceScreen.addPreference(it) }
        palettes = PalettePreference(requireContext(), paletteOptions) { value ->
            if (SettingsUiPreferences.colorSource(selection) == SettingsUiPreferences.COLOR_SOURCE_MANUAL) {
                commit(selection.copy(palette = value, manualPalette = value, followKeyboardTheme = false))
            }
        }.also { preferenceScreen.addPreference(it) }

        category(R.string.settings_ui_interaction)
        preferenceScreen.addPreference(Preference(requireContext()).apply {
            setTitle(R.string.settings_ui_motion_title)
            setSummary(R.string.settings_ui_motion_summary)
            setSettingsIcon(R.drawable.ic_baseline_swap_horiz_24)
            widgetLayoutResource = R.layout.preference_settings_navigation
            setOnPreferenceClickListener { navigateWithAnim(SettingsRoute.SettingsUiMotion); true }
        })
        preferenceScreen.addPreference(Preference(requireContext()).apply {
            setTitle(R.string.settings_ui_restore_default)
            setSettingsIcon(R.drawable.ic_baseline_settings_backup_restore_24)
            // Reset touches seven values at once and cannot be undone from this page, so it keeps
            // a confirmation step that the single-value rows deliberately do not have.
            setOnPreferenceClickListener {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.settings_ui_restore_default)
                    .setMessage(R.string.settings_ui_restore_default_message)
                    .setPositiveButton(R.string.reset) { _, _ ->
                        commit(SettingsUiPreferences.defaultSelection())
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
                true
            }
        })
        preferenceScreen.addPreference(Preference(requireContext()).apply {
            setSummary(R.string.settings_ui_intro)
            setSettingsIcon(R.drawable.ic_baseline_info_24)
            isSelectable = false
        })
        render()
    }

    private fun category(title: Int) {
        preferenceScreen.addPreference(PreferenceCategory(requireContext()).apply { setTitle(title) })
    }

    private fun choice(
        key: String, title: Int, options: List<Pair<String, Int>>, changed: (String) -> Unit
    ) = ListPreference(requireContext()).apply {
        this.key = key
        setTitle(title)
        entries = options.map { getString(it.second) }.toTypedArray()
        entryValues = options.map { it.first }.toTypedArray()
        isPersistent = false
        setSettingsIcon(R.drawable.ic_theme_light_dark_24)
        summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        setOnPreferenceChangeListener { _, value -> changed(value.toString()); true }
    }.also { preferenceScreen.addPreference(it) }

    private fun toggle(key: String, title: Int, summary: Int, changed: (Boolean) -> Unit) =
        SwitchPreferenceCompat(requireContext()).apply {
            this.key = key
            setTitle(title)
            setSummary(summary)
            isPersistent = false
            setSettingsIcon(when (title) {
                R.string.settings_ui_pure_black -> R.drawable.ic_baseline_dark_mode_24
                R.string.settings_ui_follow_keyboard -> R.drawable.ic_baseline_keyboard_24
                else -> R.drawable.ic_baseline_auto_awesome_24
            })
            setOnPreferenceChangeListener { _, value -> changed(value as Boolean); true }
        }.also { preferenceScreen.addPreference(it) }

    /**
     * Persist and apply one step. Everything on this page is decided when the host activity is
     * created ([org.fcitx.fcitx5.android.ui.common.SettingsUiActivity] resolves the night mode in
     * `attachBaseContext`, then the theme, dynamic colors, AMOLED overlay and keyboard palette in
     * `onCreate`), so a change can only be shown by rebuilding that activity.
     *
     * Rebuilds are deferred to the next message and coalesced: a closing dialog finishes first,
     * and several taps in one burst cost one rebuild.
     */
    private fun commit(next: Selection) {
        if (next == selection) {
            render()
            return
        }
        SettingsUiPreferences.save(requireContext(), next)
        // save() normalizes; read back so the page never holds a value the engine would reject.
        selection = SettingsUiPreferences.read(requireContext())
        render()
        if (rebuildScheduled) return
        rebuildScheduled = true
        mainHandler.post(rebuildRunnable)
    }

    private fun render() {
        mode.value = selection.mode
        pureBlack.isChecked = selection.pureBlack
        pureBlack.isEnabled = selection.mode != SettingsUiPreferences.MODE_LIGHT
        val source = SettingsUiPreferences.colorSource(selection)
        val manual = source == SettingsUiPreferences.COLOR_SOURCE_MANUAL
        colorSource.update(source)
        palettes.isEnabled = manual
        palettes.update(selection)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        render()
        scrollToPendingPreference(viewModel)
    }

    override fun onDestroyView() {
        mainHandler.removeCallbacks(rebuildRunnable)
        rebuildScheduled = false
        super.onDestroyView()
    }

    private class ColorSourcePreference(context: Context) : Preference(context) {
        private val options = listOf(
            SettingsUiPreferences.COLOR_SOURCE_KEYBOARD to R.string.settings_ui_source_keyboard,
            SettingsUiPreferences.COLOR_SOURCE_SYSTEM to R.string.settings_ui_source_system,
            SettingsUiPreferences.COLOR_SOURCE_MANUAL to R.string.settings_ui_source_manual,
        )
        private var selected = SettingsUiPreferences.COLOR_SOURCE_MANUAL
        init {
            key = "settings_ui_color_source"
            layoutResource = R.layout.preference_settings_ui_palettes
            isSelectable = false
            isPersistent = false
        }
        fun update(source: String) {
            if (selected != source) { selected = source; notifyChanged() }
        }
        override fun onBindViewHolder(holder: PreferenceViewHolder) {
            super.onBindViewHolder(holder)
            (holder.findViewById(R.id.settings_ui_palette_title) as TextView).setText(R.string.settings_ui_source_title)
            val chips = holder.findViewById(R.id.settings_ui_palette_chips) as ChipGroup
            chips.setOnCheckedStateChangeListener(null)
            chips.removeAllViews()
            for ((source, label) in options) {
                chips.addView(Chip(context).apply {
                    id = View.generateViewId()
                    tag = source
                    setText(label)
                    isCheckable = true
                    isChecked = source == selected
                    isEnabled = SettingsUiPreferences.isColorSourceAvailable(source)
                    isClickable = isEnabled
                })
            }
            chips.setOnCheckedStateChangeListener { group, ids ->
                val source = ids.firstOrNull()?.let { group.findViewById<Chip>(it).tag as String }
                if (source != null && source != selected && !callChangeListener(source)) notifyChanged()
            }
        }
    }

    private class PalettePreference(
        context: Context, private val options: List<Pair<String, Int>>, private val changed: (String) -> Unit
    ) : Preference(context) {
        private var selection = Selection()
        init {
            key = "settings_ui_palette"
            layoutResource = R.layout.preference_settings_ui_palettes
            isSelectable = false
        }
        fun update(value: Selection) {
            if (selection != value) { selection = value; notifyChanged() }
        }
        override fun onBindViewHolder(holder: PreferenceViewHolder) {
            super.onBindViewHolder(holder)
            val title = holder.findViewById(R.id.settings_ui_palette_title) as TextView
            title.setText(R.string.settings_ui_palette_title)
            title.alpha = if (isEnabled) 1f else 0.5f
            val chips = holder.findViewById(R.id.settings_ui_palette_chips) as ChipGroup
            chips.setOnCheckedStateChangeListener(null)
            chips.removeAllViews()
            val enabled = isEnabled
            chips.isEnabled = enabled
            val density = context.resources.displayMetrics.density
            chips.chipSpacingHorizontal = (4 * density).roundToInt()
            chips.chipSpacingVertical = (2 * density).roundToInt()
            for ((value, label) in options) {
                val themed = SettingsUiPreferences.themedContext(context, selection.copy(palette = value, followKeyboardTheme = false))
                chips.addView(Chip(context).apply {
                    id = View.generateViewId()
                    tag = value
                    setText(label)
                    isCheckable = true
                    isChecked = value == selection.manualPalette
                    isEnabled = enabled
                    isClickable = enabled
                    chipIcon = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(themed.settingsColor(androidx.appcompat.R.attr.colorPrimary))
                        setSize(24, 24)
                    }
                    chipIconTint = null
                    isChipIconVisible = true
                    // Compact pills fit four short Chinese labels on a normal phone.
                    // Keep natural width for longer names and larger accessibility fonts.
                    chipIconSize = 12f * density
                    chipStartPadding = 6f * density
                    chipEndPadding = 6f * density
                    iconStartPadding = 0f
                    iconEndPadding = 0f
                    textStartPadding = 3f * density
                    textEndPadding = 0f
                    minimumWidth = (72 * density).roundToInt()
                    isCheckedIconVisible = false
                    chipStrokeWidth = density
                    chipStrokeColor = ColorStateList(
                        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(0, context.settingsColor(androidx.appcompat.R.attr.colorPrimary), 0),
                    )
                })
            }
            chips.setOnCheckedStateChangeListener { group, ids ->
                val selected = ids.firstOrNull()?.let { group.findViewById<Chip>(it).tag as String }
                if (isEnabled && selected != null && selected != selection.manualPalette) changed(selected)
            }
        }
    }
}
