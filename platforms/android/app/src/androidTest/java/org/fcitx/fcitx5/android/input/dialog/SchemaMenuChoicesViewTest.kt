/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.dialog

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.CheckedTextView
import android.widget.ListView
import androidx.test.platform.app.InstrumentationRegistry
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ui.common.SettingsChoiceAdapter
import org.fcitx.fcitx5.android.ui.common.ChoiceWidth
import org.fcitx.fcitx5.android.ui.common.measureChoiceWidth
import org.junit.Assert.*
import org.junit.Test
import splitties.dimensions.dp

class SchemaMenuChoicesViewTest {
    @Test fun largeFontLabelsWrapAndTheLastSchemaCanBeSelectedInLandscape() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val target = instrumentation.targetContext
            val config = Configuration(target.resources.configuration).apply { fontScale = 2f }
            val context = ContextThemeWrapper(target.createConfigurationContext(config), R.style.Theme_FcitxSettings_Base_Light)
            val entries = List(30) { "Long schema label with multiple words $it ".repeat(4) to (900 + it * 13) }
            var selected: Int? = null
            val adapter = SettingsChoiceAdapter(context, entries.map { it.first }, entries.lastIndex)
            val list = ListView(context).apply {
                this.adapter = adapter
                setOnItemClickListener { _, _, index, _ -> selected = entries[index].second }
            }
            val width = context.dp(320)
            val height = context.dp(160)
            fun layout() {
                list.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                list.layout(0, 0, width, height)
            }
            layout()
            assertEquals(0, list.firstVisiblePosition)
            val first = list.getChildAt(0) as CheckedTextView
            assertTrue("Actual Android glyph layout must wrap the label", first.lineCount > 1)
            assertTrue(first.height > context.dp(48))
            assertTrue(list.canScrollVertically(1))
            list.setSelectionFromTop(entries.lastIndex, 0)
            layout()
            assertEquals(entries.lastIndex, list.lastVisiblePosition)
            list.performItemClick(list.getChildAt(entries.lastIndex - list.firstVisiblePosition),
                entries.lastIndex, entries.lastIndex.toLong())
            assertEquals(entries.last().second, selected)
        }
    }

    @Test fun realTextViewCanBeMeasuredAndReboundWithoutAttachment() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_FcitxSettings_Base_Light)
            val adapter = SettingsChoiceAdapter(context, listOf("全拼", "自然码", "小鹤双拼", "微软双拼"), 1)
            val width = measureChoiceWidth(context, adapter, context.dp(320), ChoiceWidth())
            assertTrue(width in context.dp(160)..context.dp(280))
            val parent = ListView(context)
            val row = adapter.getView(0, null, parent) as CheckedTextView
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            assertNotNull(row.layoutParams)
            assertSame(row, adapter.getView(1, row, parent))
            assertEquals("自然码", row.text.toString())
            assertTrue(row.isChecked)
        }
    }

}
