/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactKeyLabelSizingTest {
    @Test fun singleUppercaseLettersUseEightyPercent() {
        for (label in listOf("A", "M", "W")) {
            assertEquals(label, 0.80f, compactKeyLabelScale(label), 0f)
        }
    }

    @Test fun sharedAndTelephoneLetterGroupsShrinkSlightlyMore() {
        for (label in listOf("QW", "Q W", "ABC", "PQRS", "WXYZ")) {
            assertEquals(label, 0.74f, compactKeyLabelScale(label), 0f)
        }
    }

    @Test fun automaticSharedLetterGroupsKeepTheirSizeInEitherCase() {
        for (label in listOf("q w", "Q W", "a b c", "A B C")) {
            assertEquals(label, 0.74f, compactKeyLabelScale(label, automaticSharedKeycap = true), 0f)
        }
    }

    @Test fun compactTextActionsUseTheGroupedLetterSize() {
        for (label in listOf("分词", "重输", "空格")) {
            assertEquals(label, compactKeyLabelScale("AB"), compactKeyLabelScale(label), 0f)
        }
    }

    @Test fun otherLabelsRetainTheirSize() {
        for (label in listOf("", " ", "q", "Qw", "123", "A1", "A/B", "SHIFT", "？")) {
            assertEquals(label, 1f, compactKeyLabelScale(label), 0f)
        }
    }
}
