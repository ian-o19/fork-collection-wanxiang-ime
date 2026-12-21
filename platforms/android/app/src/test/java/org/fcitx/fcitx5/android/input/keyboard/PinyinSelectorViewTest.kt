/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.core.CandidateAction
import org.fcitx.fcitx5.android.core.CandidateTabActionContext
import org.fcitx.fcitx5.android.core.CandidateTabActionTarget
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.data.theme.ThemePreset
import org.fcitx.fcitx5.android.ui.main.settings.behavior.editor.EditorApplicationShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-mdpi", application = FcitxApplication::class,
    shadows = [EditorApplicationShadow::class])
class PinyinSelectorViewTest {
    @Test fun symbolColumnKeepsItsOperatorsDuringCompositionAndSelectsScrolledItems() {
        val context = RuntimeEnvironment.getApplication()
        val symbols = listOf("=", "/", "*", "%", "+", "-", "(", ")")
        val selected = mutableListOf<PinyinSelectorItem>()
        val selector = PinyinSelectorView(context, ThemePreset.PixelLight, 3, 2, symbols, symbolsOnly = true) {
            selected += it
        }
        val session = 42L
        val target = CandidateTabActionTarget(CandidateTabActionContext(session, 1), 0)
        selector.updatePanel(FcitxEvent.InputPanelEvent.Data().copy(
            tabs = arrayOf(CandidateAction(0, "ni", false, "", false, false, target)),
            codeChoiceInputSession = session,
        ), session)
        layoutSelector(selector)
        val list = selector.getChildAt(0) as RecyclerView
        assertEquals(3, list.left)
        assertEquals(61, list.right)
        assertEquals(symbols.size, list.adapter?.itemCount)
        assertEquals(symbols.take(4), (0 until 4).map { position ->
            (requireNotNull(list.findViewHolderForAdapterPosition(position)).itemView as TextView).text.toString()
        })
        assertTrue(list.canScrollVertically(1))
        list.scrollBy(0, list.height)
        val plus = requireNotNull(list.findViewHolderForAdapterPosition(4)).itemView
        assertTrue(plus.performClick())
        assertEquals(listOf(PinyinSelectorItem("+", session)), selected)
    }

    @Test fun drawsAnInsetTrackAndMovingThinThumbOnlyWhileChoicesOverflow() {
        val context = RuntimeEnvironment.getApplication()
        val theme = ThemePreset.PixelLight
        val selector = PinyinSelectorView(context, theme, 3, 2, emptyList()) { }
        selector.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val list = selector.getChildAt(0) as RecyclerView
        val face = theme.altKeyBackgroundColor
        val session = 42L
        fun showChoices(count: Int) {
            val actions = Array(count) { index ->
                val target = CandidateTabActionTarget(CandidateTabActionContext(session, 1), index)
                CandidateAction(index, index.toString(), false, "", false, false, target)
            }
            selector.updatePanel(FcitxEvent.InputPanelEvent.Data().copy(
                tabs = actions,
                codeChoiceInputSession = session,
            ), session)
            layoutSelector(selector)
        }

        fun thumbRows(): List<Int> = drawSelector(selector) { bitmap ->
            val x = list.right - 3
            val rows = (list.top until list.bottom).filter { row ->
                bitmap.getPixel(x + 1, row) == face &&
                    Color.red(face) - Color.red(bitmap.getPixel(x, row)) > 8
            }
            if (rows.isNotEmpty()) {
                val middle = rows[rows.size / 2]
                assertEquals(bitmap.getPixel(x, middle), bitmap.getPixel(x - 1, middle))
                assertEquals(face, bitmap.getPixel(x - 2, middle))
                assertEquals(face, bitmap.getPixel(x + 1, middle))
            }
            rows
        }

        fun trackShadeAtCenter() = drawSelector(selector) {
            Color.red(face) - Color.red(it.getPixel(list.right - 3, list.top + list.height / 2))
        }

        showChoices(4)
        assertTrue(thumbRows().isEmpty())
        assertEquals(0, trackShadeAtCenter())
        showChoices(5)
        assertTrue(thumbRows().isNotEmpty())
        showChoices(80)
        val before = thumbRows()
        assertTrue(before.size >= 16)
        assertTrue(trackShadeAtCenter() in 1..8)
        list.scrollBy(0, list.height)
        assertTrue(thumbRows().first() > before.first())
        showChoices(4)
        assertTrue(thumbRows().isEmpty())
        assertEquals(0, trackShadeAtCenter())
    }

    @Test fun strengthensTheThumbDuringScrollingAndSoftensItAtRest() {
        val context = RuntimeEnvironment.getApplication()
        val theme = ThemePreset.PixelLight
        val face = theme.altKeyBackgroundColor
        val selector = PinyinSelectorView(context, theme, 3, 2, List(12) { "。" }) { }
        selector.layoutDirection = View.LAYOUT_DIRECTION_LTR
        selector.updatePanel(null, 42L)
        layoutSelector(selector)
        val list = selector.getChildAt(0) as RecyclerView
        fun thumbShade() = drawSelector(selector) { bitmap ->
            val x = list.right - 3
            (list.top until list.bottom)
                .filter { bitmap.getPixel(x + 1, it) == face }
                .maxOf { Color.red(face) - Color.red(bitmap.getPixel(x, it)) }
        }

        val idle = thumbShade()
        assertTrue(idle in 1..20)
        list.smoothScrollBy(0, list.height)
        assertEquals(RecyclerView.SCROLL_STATE_SETTLING, list.scrollState)
        assertTrue(thumbShade() > idle + 35)
        list.stopScroll()
        assertEquals(idle, thumbShade())
    }

    @Test fun keepsTheIndicatorVisibleWithLowContrastThemeColorsInRtl() {
        val context = RuntimeEnvironment.getApplication()
        val dark = ThemePreset.PixelDark
        val theme = dark.copy(keyTextColor = dark.altKeyBackgroundColor,
            altKeyTextColor = dark.altKeyBackgroundColor)
        val selector = PinyinSelectorView(context, theme, 3, 2, List(12) { "。" }) { }
        selector.layoutDirection = View.LAYOUT_DIRECTION_RTL
        selector.updatePanel(null, 42L)
        layoutSelector(selector)
        val list = selector.getChildAt(0) as RecyclerView
        drawSelector(selector) { bitmap ->
            val x = list.left + 3
            val face = theme.altKeyBackgroundColor
            val rows = (list.top until list.bottom).filter { row ->
                bitmap.getPixel(x - 2, row) == face &&
                    Color.red(bitmap.getPixel(x, row)) - Color.red(face) > 8
            }
            assertTrue(rows.isNotEmpty())
            val middle = rows[rows.size / 2]
            assertEquals(bitmap.getPixel(x, middle), bitmap.getPixel(x - 1, middle))
            assertEquals(face, bitmap.getPixel(list.right - 3, middle))
        }
    }

    private fun layoutSelector(selector: PinyinSelectorView) {
        selector.measure(
            View.MeasureSpec.makeMeasureSpec(64, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(160, View.MeasureSpec.EXACTLY),
        )
        selector.layout(0, 0, 64, 160)
    }

    private fun <T> drawSelector(selector: PinyinSelectorView, check: (Bitmap) -> T): T {
        val bitmap = Bitmap.createBitmap(selector.width, selector.height, Bitmap.Config.ARGB_8888)
        return try {
            selector.draw(Canvas(bitmap))
            check(bitmap)
        } finally {
            bitmap.recycle()
        }
    }
}
