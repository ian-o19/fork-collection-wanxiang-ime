/* SPDX-License-Identifier: LGPL-2.1-or-later */
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VersionsTest {
    @Test
    fun readsUnifiedVersionAndPreservesAbiCodes() {
        val version = Versions.parseVersionName("0.1.23\n")
        assertEquals("0.1.23", version)
        assertEquals(1023, Versions.calculateBaseVersionCode(version))
        assertEquals(10231, Versions.calculateVersionCode(version, "armeabi-v7a"))
        assertEquals(10232, Versions.calculateVersionCode(version))
        assertEquals(10233, Versions.calculateVersionCode(version, "x86"))
        assertEquals(10234, Versions.calculateVersionCode(version, "x86_64"))
        assertEquals(2_099_999_994, Versions.calculateVersionCode("209.999.999", "x86_64"))
    }

    @Test
    fun rejectsInvalidProductVersions() {
        for (version in listOf("", "0.0.0", "0.01.23", "0.1.23-dev", "210.0.0", "0.1000.0", "0.1.1000")) {
            assertThrows(IllegalArgumentException::class.java) { Versions.parseVersionName(version) }
        }
    }
}
