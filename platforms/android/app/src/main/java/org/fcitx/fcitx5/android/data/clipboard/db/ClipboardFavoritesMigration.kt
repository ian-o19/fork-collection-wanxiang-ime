/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.data.clipboard.db

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.fcitx.fcitx5.android.utils.ClipboardUriStore
import java.io.IOException

internal class ClipboardFavoritesMigration(private val context: Context) : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE clipboard ADD COLUMN folderId INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE TABLE IF NOT EXISTS clipboard_folder (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_clipboard_folderId_deleted ON clipboard (folderId, deleted)")
        val defaultFolderId = ClipboardFolder.DEFAULT_ID
        db.execSQL("UPDATE clipboard SET folderId=$defaultFolderId WHERE pinned=1 AND deleted=0")

        // Copy available legacy attachments before the history cache can prune them.
        val media = db.query(
            "SELECT id, text, originalText FROM clipboard WHERE folderId=$defaultFolderId " +
                "AND (text LIKE 'content://%' OR text LIKE 'file://%')"
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(Triple(cursor.getInt(0), cursor.getString(1), cursor.getString(2)))
                }
            }
        }
        for ((id, text, original) in media) {
            val archived = sequenceOf(text, original).filter { it.isNotEmpty() }.distinct()
                .firstNotNullOfOrNull { uri ->
                    try {
                        ClipboardUriStore.persistFavorite(context, uri)
                    } catch (_: IOException) {
                        null
                    } catch (_: SecurityException) {
                        null
                    }
                } ?: continue
            db.execSQL("UPDATE clipboard SET text=? WHERE id=?", arrayOf<Any?>(archived, id))
        }
    }
}
