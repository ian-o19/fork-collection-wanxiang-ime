/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.data

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class BundledResourceCheckTest {
    @get:Rule val temp = TemporaryFolder()
    private fun digest(text: String): BundledResourceDigest {
        val bytes = text.toByteArray()
        return BundledResourceDigest(bytes.size.toLong(),
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) })
    }

    private val schema = "schema: {schema_id: wanxiang, version: LTS}"
    private val files = mapOf(
        "wanxiang.schema.yaml" to digest(schema),
        "dicts/zi.dict.yaml" to digest("abc"),
        "data/charset.txt" to digest("xyz"),
        "wanxiang.custom.yaml" to digest("personal"),
        "user.yaml" to digest("state"),
    )
    private fun write(root: File, path: String, content: String) {
        File(root, path).apply { parentFile!!.mkdirs(); writeText(content) }
    }
    private fun matchingProfile() = temp.newFolder().also {
        write(it, "wanxiang.schema.yaml", schema)
        write(it, "dicts/zi.dict.yaml", "abc")
        write(it, "data/charset.txt", "xyz")
    }

    @Test fun matchingFilesIgnoreProtectedAndExtraFiles() {
        val root = matchingProfile()
        write(root, "wanxiang.custom.yaml", "my changes")
        write(root, "user.yaml", "local state")
        write(root, "other.schema.yaml", "unrelated")
        write(root, "build/wanxiang.prism.bin", "compiled")
        write(root, "wanxiang.userdb/data", "learned")
        assertNull(BundledResourceCheck(files).difference(root))
    }

    @Test fun sameLengthSameSchemaVersionButDifferentBytesAreDetectedWithoutWrites() {
        val root = matchingProfile()
        write(root, "dicts/zi.dict.yaml", "abd")
        val checker = BundledResourceCheck(files)
        val difference = requireNotNull(checker.difference(root))
        assertEquals("dicts/zi.dict.yaml", difference.path)
        assertEquals(checker.identity, difference.identity)
        assertEquals("abd", File(root, difference.path).readText())
        write(root, difference.path, "abc")
        assertNull(checker.difference(root))
    }

    @Test fun missingBundledResourceIsDetectedButUnrelatedSchemeIsNot() {
        val root = matchingProfile()
        File(root, "data/charset.txt").delete()
        assertEquals("data/charset.txt", BundledResourceCheck(files).difference(root)?.path)
        val other = temp.newFolder()
        write(other, "other.schema.yaml", "schema: {schema_id: other}")
        assertNull(BundledResourceCheck(files).difference(other))
    }

    @Test fun dismissalIdentityChangesOnlyWhenEligibleResourceBytesChange() {
        val original = BundledResourceCheck(files).identity
        assertNotNull(original)
        assertEquals(original, BundledResourceCheck(files.toList().reversed().toMap()).identity)
        assertEquals(original, BundledResourceCheck(files + ("user.yaml" to digest("changed"))).identity)
        assertNotEquals(original, BundledResourceCheck(files + ("dicts/zi.dict.yaml" to digest("abd"))).identity)
        assertNull(BundledResourceCheck(emptyMap()).identity)
    }
}
