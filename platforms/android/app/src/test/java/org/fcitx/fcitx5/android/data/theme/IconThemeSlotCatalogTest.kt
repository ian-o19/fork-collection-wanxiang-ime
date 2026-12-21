/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.data.theme

import com.caverock.androidsvg.SVG
import org.fcitx.fcitx5.android.core.FcitxKeyMapping
import org.fcitx.fcitx5.android.input.keyboard.KeyDef
import org.fcitx.fcitx5.android.input.keyboard.LayoutSwitchKey
import org.fcitx.fcitx5.android.ui.main.settings.behavior.utils.LayoutJsonUtils
import org.fcitx.fcitx5.android.input.keyboard.NumPadKey
import org.fcitx.fcitx5.android.input.keyboard.SymbolKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IconThemeSlotCatalogTest {
    private val iconSlotRegex = Regex("\"iconSlot\"\\s*:\\s*\"([^\"]+)\"")

    /**
     * 布局里点名了 `iconSlot`、内置主题里也有这枚图标，但槽位不在 [IconTheme.ALL_SLOTS] 里时，
     * 图标主题编辑器看不到它，导出/导入也会把它当成未知键。这里把内置布局与槽位表锁在一起。
     */
    @Test fun bundledLayoutsOnlyReferenceRegisteredIconSlots() {
        // 直接读仓库里的 assets：Robolectric 的旧 AssetManager 打不开中文资源名。
        val dir = File("src/main/assets/bundled/keyboard_layouts")
            .takeIf { it.isDirectory } ?: File("app/src/main/assets/bundled/keyboard_layouts")
        val layouts = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            .orEmpty().sortedBy { it.name }
        assertTrue("No bundled layouts found in " + dir.absolutePath, layouts.isNotEmpty())
        val known = IconTheme.ALL_SLOTS.toSet()
        val unknown = sortedMapOf<String, MutableSet<String>>()
        for (file in layouts) {
            val text = file.readText()
            iconSlotRegex.findAll(text).map { it.groupValues[1] }.forEach { slot ->
                if (slot !in known) unknown.getOrPut(file.name) { mutableSetOf() }.add(slot)
            }
        }
        assertTrue("Unregistered icon slots: " + unknown, unknown.isEmpty())
    }

    @Test fun textEditingSlotsAreEditable() {
        val slots = IconTheme.ALL_SLOTS.toSet()
        for (slot in listOf("keys.comma", "keys.period", "text_editor.select_all",
            "text_editor.cut", "text_editor.copy", "text_editor.paste")) {
            assertTrue(slot + " missing from ALL_SLOTS", slot in slots)
        }
    }

    @Test fun bundledForestIconThemesUseRegisteredSlotsAndValidSvg() {
        val dir = File("src/main/assets/bundled/icon_themes")
            .takeIf { it.isDirectory } ?: File("app/src/main/assets/bundled/icon_themes")
        val names = listOf("林间手札", "苔色漫游", "松影线稿", "秋林拾色")
            .flatMap { listOf("$it.json", "${it}·文楷版.json") }
        val known = IconTheme.ALL_SLOTS.toSet()
        for (name in names) {
            val file = File(dir, name)
            assertTrue("$name missing from bundled icon themes", file.isFile)
            val root = Json.parseToJsonElement(file.readText()).jsonObject
            val thumbnail = root.getValue("thumbnail_svg").jsonPrimitive.content
            assertTrue("$name thumbnail missing", thumbnail.startsWith("<svg"))
            val icons = root.getValue("icons").jsonObject
            assertEquals("$name slot coverage", known, icons.keys)
            assertEquals("$name letter glyphs", 26,
                IconTheme.LETTER_SLOTS.map { icons.getValue(it).jsonPrimitive.content }.toSet().size)
            val digits = ('0'..'9').map { icons.getValue("keys.numpad.$it").jsonPrimitive.content }
            assertEquals("$name digit glyphs", 10, digits.toSet().size)
            val numberSwitch = icons.getValue("keys.numpad").jsonPrimitive.content
            for (digit in 1..3) {
                assertTrue("$name number switch must display digit $digit",
                    numberSwitch.contains("id=\"digit-$digit\""))
            }
            assertTrue("$name number switch must use vector numerals",
                "<text" !in numberSwitch && "<circle" !in numberSwitch)
            // The original forest assets use a translation; the WenKai variants
            // have their adjusted punctuation baselines baked into the outlines.
            if (!name.endsWith("·文楷版.json")) {
                for (slot in listOf("keys.comma", "keys.period")) {
                    val svg = icons.getValue(slot).jsonPrimitive.content
                    assertTrue("$name/$slot should sit below its original position",
                        svg.contains("translate(0 "))
                }
            }
            for (slot in listOf("keys.comma", "keys.period", "keys.numpad.decimal")) {
                val svg = icons.getValue(slot).jsonPrimitive.content
                assertTrue("$name/$slot should use unwrapped punctuation",
                    "<circle" !in svg && "<rect" !in svg)
            }

            for ((slot, value) in icons) {
                assertTrue("$name has an unregistered slot: $slot", slot in known)
                val svg = value.jsonPrimitive.content
                assertTrue("$name/$slot is not inline SVG", svg.startsWith("<svg") && svg.endsWith("</svg>"))
                assertTrue("$name/$slot should use the watercolor coordinate system",
                    svg.contains("viewBox=\"0 0 66.4 66.4\""))
                assertTrue("$name/$slot is not supported by AndroidSVG", SVG.getFromString(svg) != null)
            }
            assertTrue("$name thumbnail is not supported by AndroidSVG", SVG.getFromString(thumbnail) != null)
        }
    }

    @Test fun wenKaiVariantsReplaceGlyphsWithoutChangingFunctionIcons() {
        val dir = File("src/main/assets/bundled/icon_themes")
            .takeIf { it.isDirectory } ?: File("app/src/main/assets/bundled/icon_themes")
        val glyphSlots = IconTheme.LETTER_SLOTS.toSet() + ('0'..'9').map { "keys.numpad.$it" } +
            setOf("keys.numpad", "keys.comma", "keys.period", "keys.numpad.decimal",
                "keys.numpad.add", "keys.numpad.multiply", "keys.numpad.divide",
                "keys.numpad.equal", "keys.numpad.at", "keys.numpad.percent")
        for (name in listOf("林间手札", "苔色漫游", "松影线稿", "秋林拾色")) {
            val original = Json.decodeFromString<IconTheme>(File(dir, "$name.json").readText())
            val variant = Json.decodeFromString<IconTheme>(File(dir, "${name}·文楷版.json").readText())
            assertEquals("${name}·文楷版", variant.name)
            assertTrue(variant.author.contains("LXGW WenKai Mono Latin"))
            assertEquals(original.icons.keys, variant.icons.keys)
            assertEquals(glyphSlots, original.icons.keys.filter { original.icons[it] != variant.icons[it] }.toSet())
            for (slot in glyphSlots) {
                val svg = variant.icons.getValue(slot)
                assertTrue("$name/$slot must be an outline", "<path" in svg && "<text" !in svg && "<image" !in svg)
            }
        }
        assertTrue(File(dir.parentFile, "icon-licenses/LXGW-WenKai-OFL.txt").isFile)
    }

    @Test fun mossWalkHasDistinctGlyphsAndConsistentPunctuation() {
        val dir = File("src/main/assets/bundled/icon_themes")
            .takeIf { it.isDirectory } ?: File("app/src/main/assets/bundled/icon_themes")
        fun icons(name: String) = Json.parseToJsonElement(File(dir, "$name.json").readText())
            .jsonObject.getValue("icons").jsonObject
        val moss = icons("苔色漫游")
        val watercolor = icons("水彩")
        for (slot in IconTheme.LETTER_SLOTS) {
            val svg = moss.getValue(slot).jsonPrimitive.content
            assertTrue("$slot must have an independent drawn glyph", svg != watercolor.getValue(slot).jsonPrimitive.content)
            assertTrue("$slot must be vector geometry", "<text" !in svg && "<path" in svg)
        }
        for (slot in listOf("keys.comma", "keys.period", "keys.numpad.decimal", "keys.numpad.divide")) {
            val svg = moss.getValue(slot).jsonPrimitive.content
            assertTrue("$slot moss palette", "#437B53" in svg && "#A8CCA5" in svg)
        }
        assertEquals(7, moss.filterKeys { it.startsWith("keys.return.") }.values.toSet().size)
    }

    @Test fun punctuationAndNumericKeysExposeTheirThemeSlots() {
        for (symbol in listOf("。", ".")) {
            val def = SymbolKey(symbol)
            assertEquals("keys.period", def.effectiveIconSlot)
            assertTrue(def.appearance is KeyDef.Appearance.AltText)
        }
        for (digit in 0..9) {
            val def = NumPadKey(digit.toString(), FcitxKeyMapping.FcitxKey_KP_0 + digit)
            assertEquals("keys.numpad.$digit", def.effectiveIconSlot)
            assertTrue(def.appearance is KeyDef.Appearance.AltText)
        }
        assertEquals("keys.numpad.at",
            NumPadKey("@", FcitxKeyMapping.FcitxKey_at).effectiveIconSlot)
        assertEquals("keys.numpad.decimal",
            NumPadKey(".", FcitxKeyMapping.FcitxKey_KP_Decimal).effectiveIconSlot)
        assertEquals(null, NumPadKey("分词", FcitxKeyMapping.FcitxKey_KP_1).effectiveIconSlot)
    }

    @Test fun builtinMainLayoutsBindTheirSymbolNumberAndSlashIcons() {
        val file = File("src/main/assets/bundled/default_keyboard_layout.json")
            .takeIf { it.isFile } ?: File("app/src/main/assets/bundled/default_keyboard_layout.json")
        val layouts = Json.parseToJsonElement(file.readText()).jsonObject.getValue("default").jsonObject
        for (name in listOf("default", "wanxiang_t9", "wanxiang_14key", "wanxiang_17key", "wanxiang_zrm_18keys")) {
            val layout = layouts.getValue(name)
            val rows = if (layout is kotlinx.serialization.json.JsonArray) layout
            else layout.jsonObject.getValue("default").jsonArray
            val keys = rows.flatMap { it.jsonArray }.map { it.jsonObject }
            val expected = mapOf("符号" to "keys.symbols", "123" to "keys.numpad", "/" to "keys.numpad.divide")
            for ((label, slot) in expected) {
                val key = keys.single { it["label"]?.jsonPrimitive?.content == label }
                val def = requireNotNull(LayoutJsonUtils.createKeyDef(
                    requireNotNull(LayoutJsonUtils.parseKeyJson(key))
                ))
                assertEquals("$name/$label", slot, def.effectiveIconSlot)
                if (name == "wanxiang_t9" && label == "/") {
                    assertEquals(null, requireNotNull(def.composeOverride).effectiveIconSlot)
                }
            }
        }
        assertEquals(null, LayoutSwitchKey("数字", "Number").effectiveIconSlot)
        assertEquals(null, LayoutSwitchKey("符号", "Number").effectiveIconSlot)
    }

}
