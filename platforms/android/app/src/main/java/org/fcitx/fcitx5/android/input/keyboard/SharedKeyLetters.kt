/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.keyboard

internal fun normalizeSharedKeyLetters(letters: List<*>): List<String>? {
    if (letters.isEmpty()) return emptyList()
    if (letters.size !in 2..4) return null
    val normalized = letters.map { value ->
        val letter = (value as? String)?.singleOrNull() ?: return null
        if (letter !in 'a'..'z' && letter !in 'A'..'Z') return null
        letter.lowercase()
    }
    return normalized.takeIf { it.toSet().size == it.size }
}

internal fun sharedKeyDisplayText(letters: List<*>?): String? =
    letters?.let(::normalizeSharedKeyLetters)?.takeIf { it.isNotEmpty() }
        ?.joinToString(" ")

// Older editors stored the automatic uppercase caption in the same field as custom labels.
internal fun customSharedMacroLabel(label: String?, letters: List<*>?): String? =
    label?.takeIf { it.isNotBlank() && it != sharedKeyDisplayText(letters)?.uppercase() }
