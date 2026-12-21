/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.theme

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.annotation.Keep
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.font.FontProviders
import org.fcitx.fcitx5.android.ui.main.MainViewModel
import org.fcitx.fcitx5.android.ui.main.withSettingsPage
import splitties.dimensions.dp
import org.fcitx.fcitx5.android.utils.settingsColor
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Typeface
import android.view.Gravity

class ThemeFragment : Fragment() {

    private val viewModel: MainViewModel by activityViewModels()

    private var previewUi: KeyboardPreviewUi? = null
    private var viewPager: ViewPager2? = null

    @Keep
    private val onThemeChangeListener = ThemeManager.OnThemeChangeListener {
        viewLifecycleOwner.lifecycleScope.launch {
            previewUi?.setTheme(it)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = withSettingsPage(with(requireContext()) {
        val previewUi = KeyboardPreviewUi(this, ThemeManager.activeTheme).also {
            this@ThemeFragment.previewUi = it
        }
        val preview = previewUi.root.apply {
            outlineProvider = ViewOutlineProvider.BOUNDS
            elevation = 0f
            tag = "theme_preview_capture"
        }

        val tabLayout = TabLayout(this)

        val viewPager = ViewPager2(this).apply {
            adapter = object : FragmentStateAdapter(this@ThemeFragment) {
                override fun getItemCount() = 2
                override fun createFragment(position: Int): Fragment = when (position) {
                    0 -> ThemeListFragment()
                    else -> ThemeSettingsFragment()
                }
            }
        }.also { this@ThemeFragment.viewPager = it }

        TabLayoutMediator(tabLayout, viewPager) { tab, position ->
            tab.text = getString(
                when (position) {
                    0 -> R.string.theme_library
                    else -> R.string.keyboard_style
                }
            )
        }.attach()

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                setText(R.string.theme)
                textSize = 28f
                setTypeface(null, Typeface.BOLD)
                setTextColor(context.settingsColor(android.R.attr.textColorPrimary))
            })
            addView(TextView(context).apply {
                setText(R.string.theme_library_subtitle)
                textSize = 12f
                setTextColor(context.settingsColor(android.R.attr.textColorSecondary))
                setPadding(0, dp(6), 0, 0)
            })
        }
        val hero = ThemePreviewHero(this, heading, preview) {
            previewUi.intrinsicWidth to previewUi.intrinsicHeight
        }.apply {
            setBackgroundColor(settingsColor(com.google.android.material.R.attr.colorSurfaceContainer))
        }
        previewUi.onSizeMeasured = { _, _ -> hero.requestLayout() }
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(settingsColor(com.google.android.material.R.attr.colorSurface))
            addView(hero, LinearLayout.LayoutParams(-1, -2))
            addView(tabLayout, LinearLayout.LayoutParams(-1, -2))
            addView(viewPager, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    })

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ThemeManager.addOnChangedListener(onThemeChangeListener)
    }

    override fun onStop() {
        ThemeManager.syncToDeviceEncryptedStorage()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        previewUi?.setTheme(ThemeManager.activeTheme)
        maybeOpenConfigTab()
    }

    internal fun refreshKeyboardFonts() {
        val preview = previewUi ?: return
        FontProviders.preloadFontsAsync {
            preview.root.post {
                if (previewUi === preview) {
                    preview.setTheme(ThemeManager.activeTheme, forceRefresh = true)
                }
            }
        }
    }

    /**
     * 搜索跳转过来的目标项若属于「配置」tab，先把 ViewPager 切过去。
     *
     * 必要性：两个 tab 由 [FragmentStateAdapter] 惰性创建，默认只建 tab 0。
     * 若不切换，`ThemeSettingsFragment` 根本不会被创建，也就没人去消费
     * [MainViewModel] 里的滚动键——用户会停在主题列表页，看不到跳转效果。
     *
     * 判断依据是「该键是否登记在 ThemePrefs」而不是硬编码键名，
     * 这样以后往 ThemePrefs 加项不必同步改这里。
     */
    private fun maybeOpenConfigTab() {
        val key = viewModel.peekPendingPreferenceScrollKey() ?: return
        if (ThemeManager.prefs.managedPreferences.containsKey(key) || KeyboardFontSettings.isPreferenceKey(key)) {
            viewPager?.setCurrentItem(CONFIG_TAB_INDEX, false)
        }
    }

    override fun onDestroyView() {
        ThemeManager.removeOnChangedListener(onThemeChangeListener)
        previewUi?.dispose()
        previewUi = null
        viewPager?.adapter = null
        viewPager = null
        super.onDestroyView()
    }

    private companion object {
        const val CONFIG_TAB_INDEX = 1
    }

}
