/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.modified

import org.fcitx.fcitx5.android.ui.common.setSettingsChoices

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.preference.ListPreference
import androidx.preference.ListPreferenceDialogFragmentCompat
import org.fcitx.fcitx5.android.R

class MyListPreferenceDialogFragment : ListPreferenceDialogFragmentCompat() {
    private var selectedValue: String? = null

    override fun onCreateDialog(savedInstanceState: Bundle?) =
        materialDialog(::onCreateDialogView, ::onBindDialogView, ::onPrepareDialogBuilder, choiceDialog = true)

    override fun onPrepareDialogBuilder(builder: AlertDialog.Builder) {
        val p = preference as ListPreference
        if (p.hasDefaultValue()) {
            builder.setNeutralButton(R.string.default_) { _, _ ->
                p.restore()
            }
        }
        val entries = requireNotNull(p.entries)
        val values = requireNotNull(p.entryValues)
        builder.setSettingsChoices(entries, p.findIndexOfValue(p.value)) { dialog, index ->
            selectedValue = values[index].toString()
            onClick(dialog, DialogInterface.BUTTON_POSITIVE)
            dialog.dismiss()
        }
        builder.setPositiveButton(null, null)
    }

    override fun onDialogClosed(positiveResult: Boolean) {
        val p = preference as ListPreference
        val value = selectedValue
        if (positiveResult && value != null && p.callChangeListener(value)) p.value = value
        selectedValue = null
    }

    override fun onBindDialogView(view: View) {
        super.onBindDialogView(view)
        fixDialogMargin(view)
    }

    companion object {
        fun newInstance(key: String): MyListPreferenceDialogFragment {
            val fragment = MyListPreferenceDialogFragment()
            val b = Bundle(1)
            b.putString(ARG_KEY, key)
            fragment.arguments = b
            return fragment
        }
    }
}
