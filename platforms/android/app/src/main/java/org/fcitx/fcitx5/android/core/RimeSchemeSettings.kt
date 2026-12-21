/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.core

data class RimeSchema(val id: String, val name: String)

data class RimeRuntimeSettingTarget(
    val schemaId: String,
    val group: String,
    val workspacePath: String,
    val configurationRevision: Long,
)

/** Values are declared in the order used by the EVO runtime settings API. */
enum class RimeRuntimeSettingMode { Boolean, Single, Multiple }

data class RimeRuntimeSettingValue(val value: String, val label: String, val selected: Boolean)

data class RimeRuntimeSetting(
    val target: RimeRuntimeSettingTarget,
    val label: String,
    val mode: RimeRuntimeSettingMode,
    val fixed: Boolean,
    val values: List<RimeRuntimeSettingValue>,
) {
    val group get() = target.group
    val selected get() = values.filter { it.selected }.map { it.value }
}
