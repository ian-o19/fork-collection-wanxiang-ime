/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.dialog

import org.fcitx.fcitx5.android.ui.common.SettingsChoiceDialogBuilder
import org.fcitx.fcitx5.android.ui.common.setSettingsChoices

import android.content.Context
import android.content.Intent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import androidx.appcompat.app.AlertDialog
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.SettingsUiPreferences
import org.fcitx.fcitx5.android.input.voice.VoiceInputChoices
import org.fcitx.fcitx5.android.ui.main.settings.voice.JsVoicePluginsActivity

internal object VoiceInputPickerDialog {
    fun build(context: Context, onSelected: (String) -> Unit): AlertDialog {
        val entries = VoiceInputChoices.list(context)
        val current = AppPrefs.getInstance().keyboard.preferredVoiceInput.getValue()
        val themed = SettingsUiPreferences.themedContext(context, SettingsUiPreferences.read(context))
        val builder = SettingsChoiceDialogBuilder(themed)
        val labels = entries.map { entry ->
            SpannableString(entry.label + "\n" + entry.source).apply {
                val start = entry.label.length + 1
                if (start < length) {
                    setSpan(RelativeSizeSpan(0.8f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }.toTypedArray()
        return builder.setTitle(R.string.choose_voice_engine)
            .setSettingsChoices(labels, entries.indexOfFirst { it.id == current }) { dialog, index ->
                val id = entries[index].id
                if (id != current) {
                    AppPrefs.getInstance().keyboard.preferredVoiceInput.setValue(id)
                    onSelected(id)
                }
                dialog.dismiss()
            }
            .setNeutralButton(R.string.js_voice_plugins_settings) { dialog, _ ->
                dialog.dismiss()
                context.startActivity(JsVoicePluginsActivity.intent(context).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
    }
}
