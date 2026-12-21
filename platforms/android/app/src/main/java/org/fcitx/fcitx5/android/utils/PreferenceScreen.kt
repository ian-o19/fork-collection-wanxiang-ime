/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2024 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.utils

import android.content.Context
import org.fcitx.fcitx5.android.R
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import splitties.resources.drawable
import splitties.resources.styledColor

fun PreferenceScreen.addCategory(title: String, block: PreferenceCategory.() -> Unit) {
    val category = PreferenceCategory(context).apply {
        setTitle(title)
    }
    addPreference(category)
    block.invoke(category)
}

fun PreferenceScreen.addCategory(@StringRes title: Int, block: PreferenceCategory.() -> Unit) {
    addCategory(context.getString(title), block)
}

fun Preference.setup(
    title: String,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null
) {
    isSingleLineTitle = false
    setTitle(title)
    setSummary(summary)
    if (icon == null) {
        isIconSpaceReserved = false
    } else {
        setSettingsIcon(icon)
    }
    onClick?.also {
        setOnPreferenceClickListener { _ ->
            it.invoke()
            true
        }
    }
}

/** Use the same themed icon treatment without touching the row's title or listeners. */
fun Preference.setSettingsIcon(@DrawableRes resource: Int) {
    setIcon(context.drawable(outlinedSettingsIcon(resource))?.mutate()?.apply {
        val tint = runCatching {
            context.styledColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
        }.recoverCatching {
            context.styledColor(android.R.attr.colorControlNormal)
        }.getOrElse {
            context.getColor(android.R.color.darker_gray)
        }
        setTint(tint)
    })
    isIconSpaceReserved = icon != null
}

// Only substitute icons in settings; the keyboard and launcher retain their own assets.
private fun outlinedSettingsIcon(@DrawableRes resource: Int): Int = when (resource) {
    R.drawable.ic_baseline_keyboard_24 -> R.drawable.ic_settings_line_keyboard
    R.drawable.ic_baseline_palette_24 -> R.drawable.ic_settings_line_palette
    R.drawable.ic_clipboard -> R.drawable.ic_settings_line_clipboard
    R.drawable.ic_baseline_list_alt_24 -> R.drawable.ic_settings_line_list
    R.drawable.ic_baseline_tune_24 -> R.drawable.ic_settings_line_sliders
    R.drawable.ic_baseline_sync_24 -> R.drawable.ic_settings_line_sync
    R.drawable.ic_baseline_rotate_right_24 -> R.drawable.ic_settings_line_refresh
    R.drawable.ic_baseline_settings_backup_restore_24 -> R.drawable.ic_settings_line_restore
    R.drawable.ic_settings_folder -> R.drawable.ic_settings_line_folder
    R.drawable.ic_settings_folder_manage -> R.drawable.ic_settings_line_folder_manage
    R.drawable.ic_settings_archive_import -> R.drawable.ic_settings_line_archive
    R.drawable.ic_settings_password -> R.drawable.ic_settings_line_lock
    R.drawable.ic_baseline_edit_24 -> R.drawable.ic_settings_line_edit
    R.drawable.ic_baseline_info_24 -> R.drawable.ic_settings_line_info
    R.drawable.ic_baseline_code_24 -> R.drawable.ic_settings_line_code
    R.drawable.ic_baseline_text_format_24 -> R.drawable.ic_settings_line_text
    else -> resource
}

fun PreferenceGroup.addPreference(
    title: String,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null
) {
    addPreference(Preference(context).apply { setup(title, summary, icon, onClick) })
}

fun PreferenceGroup.addPreference(
    @StringRes title: Int,
    summary: String,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null
) {
    addPreference(context.getString(title), summary, icon, onClick)
}

fun PreferenceGroup.addPreference(
    @StringRes title: Int,
    @StringRes summary: Int? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null
) {
    addPreference(context.getString(title), summary?.let(context::getString), icon, onClick)
}

class LongClickPreference(context: Context) : Preference(context) {
    private var onLongClick: (() -> Unit)? = null

    fun setOnPreferenceLongClickListener(callback: (() -> Unit)? = null) {
        onLongClick = callback
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        holder.itemView.setOnLongClickListener {
            onLongClick?.invoke()
            true
        }
    }
}

fun PreferenceGroup.addPreference(
    @StringRes title: Int,
    @StringRes summary: Int? = null,
    @DrawableRes icon: Int? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    addPreference(LongClickPreference(context).apply {
        setup(context.getString(title), summary?.let { context.getString(it) }, icon, onClick)
        setOnPreferenceLongClickListener(onLongClick)
    })
}
