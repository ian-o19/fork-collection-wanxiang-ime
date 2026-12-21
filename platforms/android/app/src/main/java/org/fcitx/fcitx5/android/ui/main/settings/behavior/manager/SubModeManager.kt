/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings.behavior.manager

import kotlinx.serialization.json.JsonObject
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.ui.main.settings.behavior.utils.LayoutJsonUtils

/** Resolves stored layout labels against enabled Rime scheme IDs. */
class SubModeManager(
    private val fcitxConnection: FcitxConnection,
    private val allImesFromJson: Array<InputMethodEntry>,
    private val entries: Map<String, List<List<Map<String, Any?>>>>
) {

    var nameToIdMap: Map<String, String> = emptyMap()
        private set

    /** 显示方案名只用于界面，编辑/新建统一使用文件中已有的键或方案 ID。 */
    fun resolveStorageLabel(layoutName: String, displayLabel: String?): String? =
        LayoutJsonUtils.resolveSubLayoutStorageLabel(
            entries.keys,
            layoutName,
            displayLabel,
            displayLabel?.trim()?.let { nameToIdMap[it] }
        )

    fun resolveSelectorLabel(label: String?, availableLabels: List<String>): String? =
        resolveSelectorLabel(label, availableLabels, nameToIdMap)

    companion object {
        /** 已按 ID 配置的子布局只列其实际键，不能再添加一个指向同一份配置的方案名。 */
        internal fun mergeSubModeLabels(
            schemaLabels: List<String>,
            layoutLabels: List<String>,
            nameToIdMap: Map<String, String>
        ): List<String> {
            val storedLabels = layoutLabels.map { it.trim() }.filter { it.isNotEmpty() }
            return (schemaLabels + storedLabels).mapNotNull { label ->
                val normalized = label.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                resolveSelectorLabel(normalized, storedLabels, nameToIdMap) ?: normalized
            }.distinct()
        }

        internal fun resolveSelectorLabel(
            label: String?,
            availableLabels: List<String>,
            nameToIdMap: Map<String, String>
        ): String? {
            val normalized = label?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return nameToIdMap[normalized]?.takeIf { it in availableLabels }
                ?: normalized.takeIf { it in availableLabels }
        }

        /**
         * 子模式下拉框的「显示位置 → 子模式标签」映射。
         *
         * 位置 0 固定为显式「默认」项，映射为 null——它代表基础布局，即布局 JSON 里
         * `"rime": { "default": [...] }` 的 default。此前下拉框只列方案名，基础布局在编辑器
         * 里没有任何入口：某个方案一旦有了专用布局，基础布局就既看不到也改不了，而它正是
         * 其它（无专用布局的）方案在运行时实际使用的布局。
         *
         * 用位置而不是显示文本建立映射：首项的显示文本随系统语言变化（「默认」/Default），
         * 直接拿文本当标签会去查 `entries["rime:默认"]` 这种不存在的键。
         *
         * @param labels 可用子模式标签（方案名等）
         * @return 下标即下拉框位置，值为子模式标签；null 表示首位的「默认」项
         */
        fun buildSpinnerSelectionMap(labels: List<String>): List<String?> =
            listOf<String?>(null) + labels

        /**
         * 下拉框位置是否有效。
         *
         * 位置 0 的映射值是 null（显式「默认」项 = 基础布局），这是**合法取值**，不能用
         * `getOrNull(position) ?: return` 这类写法把"值恰好是 null"当成"取不到"：那会让
         * 「默认」项永远点不动——用户看着下拉框回到「默认」、编辑区却仍是原方案。
         *
         * @param selectionMap 见 [buildSpinnerSelectionMap]
         * @param position 下拉框选中位置
         */
        fun isValidSpinnerPosition(selectionMap: List<String?>, position: Int): Boolean =
            position in selectionMap.indices
    }

    /**
     * SubMode state data class
     *
     * @property currentIme Current input method entry
     * @property labels List of all available submode labels
     */
    data class SubModeState(
        val currentIme: InputMethodEntry?,
        val labels: List<String>
    )

    /**
     * Extract submode labels from layout data
     *
     * @param layoutName Layout name
     * @return List of submode labels
     */
    fun extractSubModeLabelsFromLayout(layoutName: String): List<String> {
        // Collect from submode layout keys
        val labels = linkedSetOf<String>()

        // 方案标签排在前；层子布局（__layer__:数字 这类）单独收集、排在方案之后，
        // 编辑器据此既能查看/编辑主题自带的数字层，又不会把它误当成输入方案。
        // 分体排列（__variant__:）仍不单独列出：它是子布局的属性。
        val layerLabels = linkedSetOf<String>()
        entries.keys.mapNotNull { key ->
            LayoutJsonUtils.parseEntryKey(key)?.takeIf { it.layoutName == layoutName }?.subLayout
        }.forEach { subModeLabel ->
            if (subModeLabel.isNotEmpty() && subModeLabel != "default") {
                when {
                    LayoutJsonUtils.isVariantSubModeLabel(subModeLabel) -> Unit
                    LayoutJsonUtils.isLayerSubModeLabel(subModeLabel) -> layerLabels.add(subModeLabel)
                    else -> labels.add(subModeLabel)
                }
            }
        }

        // 从 displayText 收集
        val rows = entries[layoutName] ?: return labels.toList()

        rows.forEach { row ->
            row.forEach { key ->
                when (val displayText = key["displayText"]) {
                    is JsonObject -> {
                        displayText.keys.forEach { mode ->
                            val normalized = mode.trim()
                            if (normalized.isNotEmpty() && normalized != "default") {
                                labels.add(normalized)
                            }
                        }
                    }
                    is Map<*, *> -> {
                        displayText.keys.forEach { mode ->
                            val normalized = mode?.toString()?.trim().orEmpty()
                            if (normalized.isNotEmpty() && normalized != "default") {
                                labels.add(normalized)
                            }
                        }
                    }
                }
            }
        }

        labels.addAll(layerLabels)
        return labels.toList()
    }

    /**
     * Resolve submode state
     *
     * @param layoutName Layout name
     * @param layoutLabels Submode labels from layout
     * @return SubMode state
     */
    fun resolveSubModeState(layoutLabels: List<String>): SubModeState {
        val (currentIme, schemaLabels) = fetchCurrentImeAndSubModeLabels()
        val labels = mergeSubModeLabels(schemaLabels, layoutLabels, nameToIdMap)
        return SubModeState(currentIme, labels)
    }

    /**
     * Check if current layout is Rime input method
     *
     * @param layoutName Layout name
     * @return Whether it is Rime
     */
    fun isCurrentLayoutRime(layoutName: String): Boolean {
        val ime = allImesFromJson.firstOrNull {
            it.uniqueName == layoutName || it.displayName == layoutName
        }
        val uniqueName = ime?.uniqueName ?: layoutName
        val displayName = ime?.displayName ?: layoutName
        return uniqueName.contains("rime", ignoreCase = true) ||
            displayName.contains("rime", ignoreCase = true)
    }

    internal fun fetchCurrentImeAndSubModeLabels(): Pair<InputMethodEntry?, List<String>> {
        return runCatching {
            fcitxConnection.runImmediately {
                val ime = inputMethodEntryCached
                val schemas = rimeSchemasCached
                nameToIdMap = schemas.associate { it.name.trim().ifEmpty { it.id } to it.id }
                val currentLabel = ime.subMode.label.ifEmpty { ime.subMode.name }.trim()
                val labels = schemas.map { it.name.trim().ifEmpty { it.id } }.toMutableList()
                if (currentLabel.isNotEmpty() && currentLabel !in labels) labels.add(0, currentLabel)
                ime to labels
            }
        }.getOrElse {
            android.util.Log.w("SubModeManager", "Failed to read active Rime layouts", it)
            nameToIdMap = emptyMap()
            null to emptyList()
        }
    }
}
