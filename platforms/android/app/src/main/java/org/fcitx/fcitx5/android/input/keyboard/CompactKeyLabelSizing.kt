/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

/** Sizes letter groups and compact text actions. */
internal fun compactKeyLabelScale(label: CharSequence, automaticSharedKeycap: Boolean = false): Float {
    if (automaticSharedKeycap || label.contentEquals("分词") || label.contentEquals("重输") || label.contentEquals("空格")) {
        return 0.74f
    }
    var letters = 0
    for (character in label) {
        when (character) {
            in 'A'..'Z' -> letters++
            ' ' -> Unit
            else -> return 1f
        }
    }
    return when (letters) {
        1 -> 0.80f
        in 2..4 -> 0.74f
        else -> 1f
    }
}
