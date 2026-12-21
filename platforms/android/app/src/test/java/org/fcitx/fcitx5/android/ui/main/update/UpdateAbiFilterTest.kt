/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.update

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateAbiFilterTest {
    private val arm64 = "wanxiang-0.1.20-arm64-v8a.apk"
    private val arm32 = "wanxiang-0.1.20-armeabi-v7a.apk"
    private val x86 = "wanxiang-0.1.20-x86.apk"
    private val x64 = "wanxiang-0.1.20-x86_64.apk"
    private val assets = listOf(arm32, x86, x64, arm64)

    private fun visible(names: List<String>, vararg supported: String) =
        UpdateAbiFilter.filter(names, supported.asList()) { it }

    @Test fun usesDevicePreferenceRegardlessOfReleaseOrder() {
        assertEquals(listOf(arm64), visible(assets, "arm64-v8a", "armeabi-v7a"))
        assertEquals(listOf(arm32), visible(assets - arm64, "arm64-v8a", "armeabi-v7a"))
    }

    @Test fun matchesTheWholeAbiSuffix() {
        assertEquals(listOf(x86), visible(assets, "x86"))
        assertEquals(listOf(x64), visible(assets, "x86_64", "x86"))
    }

    @Test fun keepsMatchingVariantsAndOtherFilesInReleaseOrder() {
        val variant = "wanxiang-debug-ARM64-V8A.APK"
        val names = listOf(arm32, variant, "SHA256SUMS.txt", arm64)
        assertEquals(listOf(variant, "SHA256SUMS.txt", arm64), visible(names, "arm64-v8a"))
    }

    @Test fun showsTheWholeReleaseWhenNoAbiMatches() {
        val legacy = listOf("wanxiang-universal.apk", "wanxiang.apk")
        assertEquals(legacy, visible(legacy, "arm64-v8a"))
        assertEquals(assets, visible(assets, "riscv64"))
        assertEquals(assets, visible(assets))
        assertEquals(emptyList<String>(), visible(emptyList(), "arm64-v8a"))
    }
}
