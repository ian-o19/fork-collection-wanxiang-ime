/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.picker

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.descendants
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.RecentlyUsed
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.keyboard.KeyAction
import org.fcitx.fcitx5.android.input.keyboard.KeyActionListener
import org.fcitx.fcitx5.android.input.keyboard.TextKeyView
import org.fcitx.fcitx5.android.input.popup.PopupActionListener
import org.fcitx.fcitx5.android.ui.main.settings.behavior.editor.EditorApplicationShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 钉住符号面板风格的两个要点：
 *
 * 1. **默认风格是左侧分组栏**——老用户升级后外观不变；这条默认值若被改成
 *    BottomBar，所有人的符号面板会在一夜之间换样，而这在单测里是可见的。
 * 2. **设置改完后 [SymbolPanelUi.refresh] 真的换掉了结构**——面板窗口的视图是
 *    复用缓存的（`InputWindowManager` 为 EssentialWindow 保留 view），只在构造时读一次
 *    偏好就会导致「设置里换了风格，面板纹丝不动」。
 *
 * 断言用分组栏 recycler 的方向来区分两种风格：侧栏是纵向 `LinearLayoutManager`，
 * 底栏是横向；网格 recycler 两者都是 `GridLayoutManager`，不参与判定。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = FcitxApplication::class, shadows = [EditorApplicationShadow::class])
class SymbolPanelStyleTest {

    private fun panel(activity: Activity) = SymbolPanelUi(
        ctx = activity,
        theme = ThemeManager.DefaultTheme,
        catalogType = SymbolCatalogType.Symbols,
        columns = 6,
        textSize = 14f,
        policy = DefaultPickerPolicy(),
        keyActionListener = KeyActionListener { _, _ -> },
        popupActionListener = PopupActionListener { }
    )

    /**
     * 面板内纵向/横向 `LinearLayoutManager` 的方向。
     *
     * 必须排除 `GridLayoutManager`：它继承自 `LinearLayoutManager`，且 `orientation`
     * 恒为 `VERTICAL`；不排除的话两种风格都会「含有纵向」，断言会恒真。
     */
    private fun linearOrientations(panel: SymbolPanelUi): Set<Int> =
        (panel.root as android.view.ViewGroup).descendants
            .filterIsInstance<RecyclerView>()
            .mapNotNull { it.layoutManager }
            .filterNot { it is GridLayoutManager }
            .mapNotNull { (it as? LinearLayoutManager)?.orientation }
            .toSet()

    private fun gridItemCount(panel: SymbolPanelUi): Int =
        (panel.root as android.view.ViewGroup).descendants
            .filterIsInstance<RecyclerView>()
            .first { it.layoutManager is GridLayoutManager }
            .adapter!!.itemCount

    @Test fun unchangedRefreshDoesNotFilterTheCatalogAgain() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var calls = 0
        var key = 0
        val policy = object : PickerPolicy by DefaultPickerPolicy() {
            override fun filter(raw: String): Boolean { calls++; return true }
            override fun invalidateKey(): Any = key
        }
        val panel = SymbolPanelUi(activity, ThemeManager.DefaultTheme, SymbolCatalogType.Emoji, 6, 14f,
            policy, KeyActionListener { _, _ -> }, PopupActionListener {})
        val first = calls
        assertTrue(first > 1000)
        panel.refresh()
        assertEquals(first, calls)
        key++
        panel.refresh()
        assertEquals(first * 2, calls)
        SymbolCatalogs.invalidate()
        panel.refresh()
        assertEquals(first * 3, calls)
    }

    @Test fun builtInPunctuationGivesTheOrdinaryMarksTheirOwnGroups() {
        val context = FcitxApplication.getInstance()
        val text = context.assets.open(SymbolCatalogType.Symbols.assetPath).bufferedReader().use { it.readText() }
        val groups = SymbolCatalogs.parse(text, "zh").groups
        assertEquals(listOf("中文标点", "英文标点", "常用符号"), groups.take(3).map { it.name })
        assertEquals(listOf("，", "。", "、", "？", "！", "：", "；"), groups[0].symbols.take(7))
        assertEquals(listOf(".", ",", "?", "!", ":", ";"), groups[1].symbols.take(6))
        assertEquals(32, groups[1].symbols.size)
        assertTrue(groups[1].symbols.all { it.length == 1 && it[0].code in 33..126 && !it[0].isLetterOrDigit() })
        assertFalse("．" in groups[0].symbols)
        assertTrue("．" in groups.first { it.name == "排印标点" }.symbols)
        assertFalse(groups.any { group -> group.symbols.any { it.any { ch -> ch in '\u202a'..'\u202e' } } })
        assertTrue(groups.all { it.symbols.size == it.symbols.toSet().size })
    }

    private fun withEmptySymbolHistory(block: (String) -> Unit) {
        val key = SymbolCatalogType.Symbols.recentKey
        val countsKey = "$key.counts"
        val preferences = FcitxApplication.getInstance().directBootAwareContext
            .getSharedPreferences(RecentlyUsed.PREFERENCE_NAME, Context.MODE_PRIVATE)
        val history = preferences.getString(key, null)
        val counts = preferences.getString(countsKey, null)
        preferences.edit().remove(key).remove(countsKey).commit()
        try {
            block(key)
        } finally {
            preferences.edit().putString(key, history).putString(countsKey, counts).commit()
        }
    }

    @Test fun recentSymbolsShowWidthAtTheBottomLeftAndCommitTheOriginalPunctuation() = withEmptySymbolHistory { key ->
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val fixture = listOf(
                "." to SymbolWidth.Half, "。" to SymbolWidth.Full,
                ":" to SymbolWidth.Half, "：" to SymbolWidth.Full
            )
            val history = RecentlyUsed(key, 60)
            fixture.asReversed().forEach { (symbol, _) -> history.insert(symbol) }
            val activity = controller.get()
            val committed = mutableListOf<String>()
            val panel = SymbolPanelUi(
                activity, ThemeManager.DefaultTheme, SymbolCatalogType.Symbols, 6, 14f, DefaultPickerPolicy(),
                KeyActionListener { action, _ ->
                    if (action is KeyAction.CommitAction) committed += action.text
                }, PopupActionListener {}
            )
            val recyclers = (panel.root as ViewGroup).descendants.filterIsInstance<RecyclerView>().toList()
            val grid = recyclers.single { it.layoutManager is GridLayoutManager }
            val tabs = recyclers.single { it !== grid }
            val recentType = grid.adapter!!.getItemViewType(0)
            assertEquals(fixture.size, grid.adapter!!.itemCount)
            for ((index, entry) in fixture.withIndex()) {
                val (symbol, width) = entry
                val view = bindItem(grid, index) as ViewGroup
                val description = activity.getString(R.string.symbol_panel_width_key, symbol, activity.getString(width.description))
                assertEquals(description, view.contentDescription.toString())
                val mark = view.descendants.filterIsInstance<TextView>().single {
                    it.text.toString() == activity.getString(width.mark)
                }
                val params = mark.layoutParams as ConstraintLayout.LayoutParams
                assertEquals(ConstraintLayout.LayoutParams.PARENT_ID, params.leftToLeft)
                assertEquals(ConstraintLayout.LayoutParams.PARENT_ID, params.bottomToBottom)
                view.performClick()
            }
            assertEquals(fixture.map { it.first }, committed)
            assertTrue(bindItem(tabs, 1).performClick())
            assertNotEquals(recentType, grid.adapter!!.getItemViewType(0))
            assertNull(bindItem(grid, 0).contentDescription)
        } finally {
            controller.destroy()
        }
    }

    @Test fun recentSymbolsRefreshInTheSamePanelAndRankByClickCount() = withEmptySymbolHistory { key ->
        val frequency = AppPrefs.getInstance().symbols.recentSymbolFrequency
        assertTrue(frequency.defaultValue)
        val previousFrequency = frequency.getValue()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            frequency.setValue(true)
            val panel = panel(controller.get())
            val recyclers = (panel.root as ViewGroup).descendants.filterIsInstance<RecyclerView>().toList()
            val grid = recyclers.single { it.layoutManager is GridLayoutManager }
            val tabs = recyclers.single { it !== grid }
            val catalogTabs = tabs.adapter!!.itemCount
            val chineseItems = grid.adapter!!.itemCount
            fun displayedSymbols() = (0 until grid.adapter!!.itemCount).map {
                (bindItem(grid, it) as TextKeyView).mainText.text.toString()
            }

            assertTrue(bindItem(grid, 1).performClick()) // 。
            assertEquals(catalogTabs + 1, tabs.adapter!!.itemCount)
            assertEquals(chineseItems, grid.adapter!!.itemCount)
            assertTrue(bindItem(tabs, 0).performClick())
            assertEquals(listOf("。"), displayedSymbols())

            assertTrue(bindItem(tabs, 1).performClick())
            assertTrue(bindItem(grid, 1).performClick()) // 。
            assertTrue(bindItem(grid, 0).performClick()) // ，
            assertTrue(bindItem(tabs, 0).performClick())
            val periodFirst = listOf("。", "，")
            assertEquals(periodFirst, displayedSymbols())
            assertEquals(periodFirst, RecentlyUsed(key, 60, trackFrequency = true).items())

            frequency.setValue(false)
            panel.refresh()
            assertEquals(listOf("，", "。"), displayedSymbols())
            assertTrue(bindItem(tabs, 1).performClick())
            assertTrue(bindItem(grid, 2).performClick()) // 、
            assertTrue(bindItem(tabs, 0).performClick())
            assertEquals(listOf("、", "，", "。"), displayedSymbols())

            frequency.setValue(true)
            panel.refresh()
            val ranked = listOf("。", "、", "，")
            assertEquals(ranked, displayedSymbols())
            repeat(2) { assertTrue(bindItem(grid, 2).performClick()) }
            assertEquals(ranked, displayedSymbols())
            assertTrue(bindItem(tabs, 1).performClick())
            assertTrue(bindItem(tabs, 0).performClick())
            assertEquals(listOf("，", "。", "、"), displayedSymbols())
        } finally {
            frequency.setValue(previousFrequency)
            controller.destroy()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun bindItem(recycler: RecyclerView, position: Int): View {
        val adapter = recycler.adapter as RecyclerView.Adapter<RecyclerView.ViewHolder>
        val holder = adapter.createViewHolder(recycler, adapter.getItemViewType(position))
        adapter.bindViewHolder(holder, position)
        return holder.itemView
    }

    @Test
    fun defaultStyleIsSidebar() {
        assertEquals(
            SymbolPanelStyle.Sidebar,
            AppPrefs.getInstance().symbols.symbolPanelStyle.getValue()
        )
    }

    @Test
    fun sidebarStylePutsGroupColumnOnTheLeftAndBottomBarStylePutsItAtTheBottom() {
        val pref = AppPrefs.getInstance().symbols.symbolPanelStyle
        val previous = pref.getValue()
        pref.setValue(SymbolPanelStyle.Sidebar)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val panel = panel(controller.get())

            assertTrue(
                "左侧分组栏风格应有一个纵向 LinearLayoutManager",
                linearOrientations(panel).contains(LinearLayoutManager.VERTICAL)
            )
            assertFalse(
                "左侧分组栏风格不应出现横向分组栏",
                linearOrientations(panel).contains(LinearLayoutManager.HORIZONTAL)
            )
            val gridCountBefore = gridItemCount(panel)
            assertTrue("符号面板应至少有一个分组有内容", gridCountBefore > 0)

            // 设置里切到 Gboard 式底栏，面板尚未重建
            pref.setValue(SymbolPanelStyle.BottomBar)
            panel.refresh()

            assertTrue(
                "底栏风格应有一个横向 LinearLayoutManager",
                linearOrientations(panel).contains(LinearLayoutManager.HORIZONTAL)
            )
            assertFalse(
                "底栏风格不应再出现纵向分组栏",
                linearOrientations(panel).contains(LinearLayoutManager.VERTICAL)
            )
            assertEquals(
                "换风格只改呈现，符号数据不该变",
                gridCountBefore,
                gridItemCount(panel)
            )

            // 再切回去也要能恢复
            pref.setValue(SymbolPanelStyle.Sidebar)
            panel.refresh()
            assertTrue(
                "切回左侧分组栏后应恢复纵向 LinearLayoutManager",
                linearOrientations(panel).contains(LinearLayoutManager.VERTICAL)
            )
        } finally {
            pref.setValue(previous)
        }
    }
}
