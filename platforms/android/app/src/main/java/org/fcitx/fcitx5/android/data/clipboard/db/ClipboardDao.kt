/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.data.clipboard.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

private const val CLIPBOARD = ClipboardEntry.TABLE_NAME
private const val FOLDERS = ClipboardFolder.TABLE_NAME
private const val HISTORY = "folderId=0 AND deleted=0"
private const val MEDIA = "(text LIKE 'content://%' OR text LIKE 'file://%')"
private const val HISTORY_CATEGORY =
    "(:category='All' OR (:category='Local' AND source='${ClipboardEntry.SOURCE_LOCAL}' AND NOT $MEDIA) " +
        "OR (:category='Media' AND $MEDIA) OR (:category='Remote' AND source='${ClipboardEntry.SOURCE_REMOTE}'))"
private const val FAVORITES = "folderId<>0 AND deleted=0 AND (:folderId IS NULL OR folderId=:folderId)"
private const val SEARCH_TEXT =
    "(text LIKE '%' || :query || '%' ESCAPE '\\' OR originalText LIKE '%' || :query || '%' ESCAPE '\\')"
private const val ORDER = "ORDER BY pinned DESC, timestamp DESC, id DESC"

@Dao
interface ClipboardDao {
    @Insert
    suspend fun insert(clipboardEntry: ClipboardEntry): Long

    @Query("UPDATE $CLIPBOARD SET pinned=:pinned WHERE id=:id AND deleted=0 AND (:folderId IS NULL OR folderId=:folderId)")
    suspend fun updatePinStatus(id: Int, pinned: Boolean, folderId: Int? = null): Int

    @Query("UPDATE $CLIPBOARD SET text=:text WHERE id=:id AND deleted=0")
    suspend fun updateText(id: Int, text: String): Int

    @Query("UPDATE $CLIPBOARD SET timestamp=:timestamp WHERE id=:id AND deleted=0")
    suspend fun updateTime(id: Int, timestamp: Long)

    @Query("UPDATE $CLIPBOARD SET originalText=:originalText WHERE id=:id AND originalText=''")
    suspend fun updateOriginalTextIfEmpty(id: Int, originalText: String)

    @Query("SELECT COUNT(*) FROM $CLIPBOARD WHERE deleted=0")
    suspend fun itemCount(): Int

    @Query("SELECT * FROM $CLIPBOARD WHERE id=:id AND deleted=0 LIMIT 1")
    suspend fun get(id: Int): ClipboardEntry?

    @Query("SELECT * FROM $CLIPBOARD WHERE rowId=:rowId AND deleted=0 LIMIT 1")
    suspend fun get(rowId: Long): ClipboardEntry?

    @Query("SELECT * FROM $CLIPBOARD WHERE $HISTORY AND $HISTORY_CATEGORY $ORDER")
    fun browseHistory(category: String): PagingSource<Int, ClipboardEntry>

    @Query("SELECT * FROM $CLIPBOARD WHERE $HISTORY AND $HISTORY_CATEGORY AND $SEARCH_TEXT $ORDER")
    fun searchHistory(query: String, category: String): PagingSource<Int, ClipboardEntry>

    @Query("SELECT * FROM $CLIPBOARD WHERE $FAVORITES $ORDER")
    fun browseFavorites(folderId: Int?): PagingSource<Int, ClipboardEntry>

    @Query("SELECT * FROM $CLIPBOARD WHERE $FAVORITES AND $SEARCH_TEXT $ORDER")
    fun searchFavorites(query: String, folderId: Int?): PagingSource<Int, ClipboardEntry>

    @Query("SELECT * FROM $CLIPBOARD WHERE $HISTORY AND text=:text AND sensitive=:sensitive AND source=:source LIMIT 1")
    suspend fun find(
        text: String,
        sensitive: Boolean = false,
        source: String = ClipboardEntry.SOURCE_LOCAL
    ): ClipboardEntry?

    @Query(
        "SELECT * FROM $CLIPBOARD WHERE $HISTORY AND source=:source AND sensitive=:sensitive " +
            "AND type LIKE 'image/%' AND $MEDIA ORDER BY timestamp DESC LIMIT :limit"
    )
    suspend fun recentMediaEntries(source: String, sensitive: Boolean, limit: Int): List<ClipboardEntry>

    @Query("SELECT EXISTS(SELECT 1 FROM $CLIPBOARD WHERE $HISTORY AND $HISTORY_CATEGORY AND pinned=0)")
    suspend fun haveUnpinnedHistory(category: String): Boolean

    @Query("SELECT * FROM $CLIPBOARD WHERE $HISTORY AND $HISTORY_CATEGORY AND (:skipPinned=0 OR pinned=0)")
    suspend fun historyToDelete(category: String, skipPinned: Boolean): List<ClipboardEntry>

    @Query("SELECT id FROM $CLIPBOARD WHERE $HISTORY AND source=:source AND pinned=0 AND NOT $MEDIA")
    suspend fun findUnpinnedTextEntryIdsBySource(source: String): IntArray

    @Query("SELECT id FROM $CLIPBOARD WHERE $HISTORY AND pinned=0 AND $MEDIA")
    suspend fun findUnpinnedMediaEntryIds(): IntArray

    @Query("SELECT * FROM $CLIPBOARD WHERE $HISTORY AND $MEDIA")
    suspend fun getHistoryMediaEntries(): List<ClipboardEntry>

    @Query("UPDATE $CLIPBOARD SET deleted=1 WHERE id IN (:ids)")
    suspend fun markAsDeleted(vararg ids: Int)

    @Query("UPDATE $CLIPBOARD SET deleted=0 WHERE id IN (:ids) AND deleted=1")
    suspend fun undoDelete(vararg ids: Int)

    @Query("DELETE FROM $CLIPBOARD WHERE $HISTORY AND id IN (:ids)")
    suspend fun deleteHistoryIds(ids: List<Int>)

    @Query("DELETE FROM $CLIPBOARD WHERE deleted=1 AND id IN (:ids)")
    suspend fun finalizeDeletion(ids: List<Int>)

    @Query("SELECT text FROM $CLIPBOARD WHERE folderId<>0 AND deleted=1 AND $MEDIA AND id IN (:ids)")
    suspend fun deletedFavoriteMedia(ids: List<Int>): List<String>

    @Query(
        "UPDATE $CLIPBOARD SET folderId=:destinationId, text=:text, " +
            "pinned=CASE WHEN folderId=0 THEN 0 ELSE pinned END " +
            "WHERE id=:id AND folderId=:sourceId AND deleted=0"
    )
    suspend fun moveToFolder(id: Int, sourceId: Int, destinationId: Int, text: String): Int

    @Query("SELECT * FROM $FOLDERS ORDER BY name COLLATE NOCASE, id")
    fun observeFolders(): Flow<List<ClipboardFolder>>

    @Query("SELECT id FROM $FOLDERS WHERE name=:name COLLATE NOCASE LIMIT 1")
    suspend fun findFolderId(name: String): Int?

    @Query("SELECT EXISTS(SELECT 1 FROM $FOLDERS WHERE id=:id)")
    suspend fun hasFolder(id: Int): Boolean

    @Insert
    suspend fun insertFolder(folder: ClipboardFolder): Long

    @Query("UPDATE $FOLDERS SET name=:name WHERE id=:id")
    suspend fun renameFolder(id: Int, name: String)

    @Query("UPDATE $CLIPBOARD SET folderId=${ClipboardFolder.DEFAULT_ID} WHERE folderId=:id")
    suspend fun moveFolderToDefault(id: Int)

    @Query("DELETE FROM $FOLDERS WHERE id=:id")
    suspend fun deleteFolder(id: Int)
}
