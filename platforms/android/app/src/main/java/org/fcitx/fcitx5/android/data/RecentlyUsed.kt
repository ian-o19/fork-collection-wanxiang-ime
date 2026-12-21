/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.json.Json
import org.fcitx.fcitx5.android.FcitxApplication
import timber.log.Timber
import java.util.ArrayDeque

class RecentlyUsed(val type: String, val limit: Int, private val trackFrequency: Boolean = false) {

    companion object {
        // Legacy on-disk history.
        const val DIR_NAME = "recently_used"
        const val PREFERENCE_NAME = "picker_recently_used"
    }

    private val sharedPreferences = FcitxApplication.getInstance().directBootAwareContext
        .getSharedPreferences(PREFERENCE_NAME, Context.MODE_PRIVATE)

    private val countsKey = "$type.counts"
    private val maxItems = limit.coerceAtLeast(0)
    private val uses = LinkedHashMap<String, Int>(maxItems)

    init {
        val migratedItems = migrate()
        val loadedItems = migratedItems ?: load()
        val counts = if (trackFrequency && migratedItems == null) loadCounts() else emptyMap()
        loadedItems.forEach { uses[it] = counts[it]?.coerceAtLeast(1) ?: 1 }
        val trimmed = trimToLimit()
        if (trimmed || loadedItems.size != uses.size) {
            save()
        }
    }

    fun items(rankByFrequency: Boolean = trackFrequency): List<String> {
        val newestFirst = uses.keys.reversed()
        return if (rankByFrequency && trackFrequency) newestFirst.sortedByDescending { uses.getValue(it) } else newestFirst
    }

    private fun load(): List<String> {
        val rawValue = sharedPreferences.getString(type, "") ?: ""
        if (rawValue.isEmpty()) {
            return emptyList()
        }
        return try {
            Json.decodeFromString<List<String>>(rawValue)
        } catch (_: Exception) {
            sharedPreferences.edit {
                remove(type)
            }
            emptyList()
        }
    }

    private fun loadCounts(): Map<String, Int> = try {
        sharedPreferences.getString(countsKey, null)?.let { Json.decodeFromString<Map<String, Int>>(it) }.orEmpty()
    } catch (_: Exception) {
        emptyMap()
    }

    private fun save() {
        sharedPreferences.edit {
            // Keep the existing oldest-first list readable by older versions.
            putString(type, Json.encodeToString(uses.keys.toList()))
            if (trackFrequency) {
                val counts = uses.filterValues { it > 1 }
                if (counts.isEmpty()) remove(countsKey) else putString(countsKey, Json.encodeToString(counts))
            }
        }
    }

    fun insert(item: String) {
        val previous = uses.remove(item) ?: 0
        uses[item] = if (trackFrequency) previous.coerceAtMost(Int.MAX_VALUE - 1) + 1 else 1
        trimToLimit()
        save()
    }

    /** Remove the oldest entries until the configured recent list bound is satisfied. */
    private fun trimToLimit(): Boolean {
        var trimmed = false
        while (uses.size > maxItems) {
            val oldest = uses.keys.first()
            uses.remove(oldest)
            trimmed = true
        }
        return trimmed
    }

    fun migrate(): List<String>? {
        val dir = FcitxApplication.getInstance().directBootAwareContext.filesDir.resolve(DIR_NAME)
        val file = dir.resolve(type)
        if (file.exists()) {
            try {
                val lines = if (maxItems == 0) {
                    emptyList()
                } else {
                    file.useLines { source ->
                        val recent = ArrayDeque<String>()
                        source.forEach { line ->
                            if (recent.size == maxItems) recent.removeFirst()
                            recent.addLast(line)
                        }
                        recent.toList()
                    }
                }
                // save to sharedPreferences before deleting old file
                sharedPreferences.edit {
                    putString(type, Json.encodeToString(lines))
                    if (trackFrequency) remove(countsKey)
                }
                file.delete()
                if (dir.list()?.isEmpty() == true) {
                    dir.delete()
                }
                return lines
            } catch (e: Exception) {
                Timber.w("Failed to migrate RecentlyUsed(type=$type)")
                Timber.w(e)
                return null
            }
        }
        return null
    }
}
