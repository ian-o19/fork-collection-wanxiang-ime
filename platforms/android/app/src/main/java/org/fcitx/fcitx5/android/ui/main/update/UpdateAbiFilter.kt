/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.update

internal object UpdateAbiFilter {
    /** Keep the first available device ABI and non-APK assets. Unknown releases retain their original list. */
    fun <T> filter(assets: Collection<T>, supportedAbis: List<String>, nameOf: (T) -> String): Collection<T> {
        for (abi in supportedAbis) {
            val suffix = "-$abi.apk"
            if (assets.none { nameOf(it).endsWith(suffix, ignoreCase = true) }) continue
            return assets.filter { asset ->
                val name = nameOf(asset)
                !name.endsWith(".apk", ignoreCase = true) || name.endsWith(suffix, ignoreCase = true)
            }
        }
        return assets
    }
}
