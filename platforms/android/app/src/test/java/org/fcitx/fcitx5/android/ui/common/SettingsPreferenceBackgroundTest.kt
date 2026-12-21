/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsPreferenceBackgroundTest {
    @Test fun sectionRowRetainsItsShapeUnderTheRipple() {
        val background = settingsRowRipple(Color.BLACK,
            settingsSectionShape(Color.GRAY, 20f, 4f),
            settingsSectionShape(Color.WHITE, 20f, 4f))
        val bitmap = Bitmap.createBitmap(132, 56, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.WHITE)
            background.setBounds(0, 0, bitmap.width, bitmap.height)
            background.state = intArrayOf(android.R.attr.state_enabled)
            background.jumpToCurrentState()
            background.draw(Canvas(bitmap))
            assertEquals(Color.WHITE, bitmap.getPixel(1, 1))
            assertEquals(Color.GRAY, bitmap.getPixel(8, 54))
            assertEquals(Color.GRAY, bitmap.getPixel(66, 28))
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun rippleOnlyRowsKeepTheirParentSurfaceAtRest() {
        for ((surface, foreground) in listOf(
            Color.rgb(251, 249, 247) to Color.rgb(49, 51, 48),
            Color.rgb(25, 26, 24) to Color.rgb(221, 227, 221)
        )) {
            val bitmap = Bitmap.createBitmap(160, 48, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(surface)
                val background = settingsRowRipple(foreground, null, settingsSectionShape(Color.WHITE, 8f))
                background.setBounds(0, 0, bitmap.width, bitmap.height)
                background.state = intArrayOf(android.R.attr.state_enabled)
                background.jumpToCurrentState()
                background.draw(Canvas(bitmap))
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                    assertEquals("Resting row background at ($x, $y)", surface, bitmap.getPixel(x, y))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
