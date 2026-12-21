/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.allViews
import androidx.recyclerview.widget.RecyclerView
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.SplitKeyboardStateManager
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-mdpi", application = FcitxApplication::class,
    shadows = [EditorApplicationShadow::class])
class NumberKeyboardRenderingTest {
    @Test fun builtInPadDrawsLabelsWithinShortKeys() {
        val context = RuntimeEnvironment.getApplication()
        SplitKeyboardStateManager.init(context)
        val keyboard = NumberKeyboard(context, ThemePreset.PixelLight)
        try {
            keyboard.measure(
                View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(112, View.MeasureSpec.EXACTLY),
            )
            keyboard.layout(0, 0, 320, 112)
            val keys = keyboard.allViews.filterIsInstance<TextKeyView>().toList()
            assertEquals(
                listOf("1", "2", "3", "4", "5", "6", "@", "7", "8", "9", ".", "符号", "0"),
                keys.map { it.mainText.text.toString() },
            )
            for (key in keys) {
                val label = key.mainText
                assertEquals(ConstraintLayout.LayoutParams.MATCH_CONSTRAINT, label.layoutParams.height)
                assertTrue("${label.text} must fit inside its key",
                    label.width > 0 && label.height in 1..key.height)
                val bitmap = Bitmap.createBitmap(label.width, label.height, Bitmap.Config.ARGB_8888)
                label.draw(Canvas(bitmap))
                val pixels = IntArray(label.width * label.height)
                bitmap.getPixels(pixels, 0, label.width, 0, 0, label.width, label.height)
                assertTrue("${label.text} must draw visible pixels", pixels.any { it ushr 24 != 0 })
                bitmap.recycle()
            }
        } finally {
            keyboard.onDetach()
        }
    }

    @Test fun operatorColumnSendsTheDisplayedSymbolsAsKeys() {
        val context = RuntimeEnvironment.getApplication()
        SplitKeyboardStateManager.init(context)
        val keyboard = NumberKeyboard(context, ThemePreset.PixelLight)
        val actions = mutableListOf<KeyAction>()
        keyboard.keyActionListener = KeyActionListener { action, _ -> actions += action }
        try {
            keyboard.measure(
                View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY),
            )
            keyboard.layout(0, 0, 360, 240)
            val column = keyboard.allViews.filterIsInstance<PinyinSelectorView>().single()
            val operators = column.getChildAt(0) as RecyclerView
            fun tap(position: Int) {
                val item = requireNotNull(operators.findViewHolderForAdapterPosition(position)).itemView
                assertTrue(item.performClick())
            }
            (0 until 4).forEach(::tap)
            operators.scrollBy(0, operators.getChildAt(0).height * 4)
            (4 until 8).forEach(::tap)
            val symbols = listOf("%", "+", "-", "/", "*", "=", "×", "÷")
            assertEquals(symbols.map { KeyAction.FcitxKeyAction(it) }, actions)
        } finally {
            keyboard.onDetach()
        }
    }

    @Test fun symbolsStartTheBottomRowWithTheBackIconNextToZeroInSplitMode() {
        val context = RuntimeEnvironment.getApplication()
        SplitKeyboardStateManager.init(context)
        val keyboard = NumberKeyboard(context, ThemePreset.PixelLight)
        try {
            keyboard.setLayoutVariantOverride(LayoutVariant.Split)
            keyboard.measure(
                View.MeasureSpec.makeMeasureSpec(620, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
            )
            keyboard.layout(0, 0, 620, 200)
            fun bounds(view: View): Rect = Rect().also {
                view.getDrawingRect(it)
                keyboard.offsetDescendantRectToMyCoords(view, it)
            }
            val side = bounds(keyboard.allViews.filterIsInstance<PinyinSelectorView>().single())
            val back = keyboard.allViews.filterIsInstance<ImageKeyView>().single {
                (it.renderedAppearance as KeyDef.Appearance.Image).src == R.drawable.ic_baseline_arrow_back_24
            }
            val space = requireNotNull(keyboard.space)
            val enter = bounds(requireNotNull(keyboard.`return`))
            assertEquals("system.back", back.themedIconSlot)
            assertEquals("keys.space", space.themedIconSlot)
            assertEquals(R.drawable.ic_baseline_space_bar_24, (space.renderedAppearance as KeyDef.Appearance.Image).src)
            val labels = keyboard.allViews.filterIsInstance<TextKeyView>().associateBy { it.mainText.text.toString() }
            val symbols = bounds(labels.getValue("符号"))
            assertEquals(0, symbols.left)
            assertEquals(side.bottom, symbols.top)
            assertTrue(abs(side.right - symbols.right) <= 1)
            assertEquals(symbols.right, bounds(back).left)
            assertEquals(bounds(back).right, bounds(labels.getValue("0")).left)
            assertEquals(10, labels.keys.count { it.singleOrNull()?.isDigit() == true })
            assertTrue(abs(side.right - bounds(labels.getValue("1")).left) <= 1)
            for (key in listOf(requireNotNull(keyboard.backspace), labels.getValue("@"), labels.getValue("."))) {
                assertTrue(abs(enter.left - bounds(key).left) <= 1)
                assertEquals(enter.right, bounds(key).right)
            }
        } finally {
            keyboard.onDetach()
        }
    }
}
