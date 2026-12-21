/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.data.clipboard.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = ClipboardFolder.TABLE_NAME)
data class ClipboardFolder(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String
) {
    companion object {
        const val TABLE_NAME = "clipboard_folder"
        const val HISTORY_ID = 0
        const val DEFAULT_ID = -1
        const val MAX_NAME_LENGTH = 40
    }
}
