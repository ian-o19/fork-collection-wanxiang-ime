/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.core.RimeSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RimeSchemaCyclingTest {
    @Test
    fun cyclesBySchemaIdEvenWhenSchemaLabelsAreDuplicated() {
        val entries = listOf(RimeSchema("scheme101", "同名方案"), RimeSchema("scheme202", "同名方案"), RimeSchema("scheme303", "第三个"))

        assertEquals("scheme202", nextRimeSchemaId(entries, "scheme101"))
        assertEquals("scheme303", nextRimeSchemaId(entries, "scheme202"))
    }

    @Test
    fun nextCycleStartsFromTheEngineSelectionAfterThePreviousJob() {
        val entries = listOf(RimeSchema("scheme10", "甲"), RimeSchema("scheme20", "乙"), RimeSchema("scheme30", "丙"))

        assertEquals("scheme20", nextRimeSchemaId(entries, "scheme10"))
        assertEquals("scheme30", nextRimeSchemaId(entries, "scheme20"))
    }

    @Test
    fun wrapsFromLastSchemaToFirst() {
        val entries = listOf(RimeSchema("scheme10", "甲"), RimeSchema("scheme20", "乙"))

        assertEquals("scheme10", nextRimeSchemaId(entries, "scheme20"))
    }

    @Test
    fun unknownCurrentSchemaStartsAtFirstSchema() {
        val entries = listOf(RimeSchema("scheme10", "甲"), RimeSchema("scheme20", "乙"))

        assertEquals("scheme10", nextRimeSchemaId(entries, "scheme999"))
    }

    @Test
    fun oneOrZeroSchemasDoNotTriggerAnAction() {
        assertNull(nextRimeSchemaId(emptyList(), ""))
        assertNull(nextRimeSchemaId(listOf(RimeSchema("scheme10", "唯一方案")), "scheme10"))
    }
}
