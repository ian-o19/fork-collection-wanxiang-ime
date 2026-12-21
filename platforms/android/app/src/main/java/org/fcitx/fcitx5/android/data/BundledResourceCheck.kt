/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.data

import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest

@Serializable
internal data class BundledResourceDigest(val size: Long, val sha256: String)

internal data class BundledResourceDifference(val identity: String, val path: String)

/** Compare only the files that the bundled resource installer is permitted to replace. */
internal class BundledResourceCheck(files: Map<String, BundledResourceDigest>) {
    private val resources = files.filterKeys {
        !WanxiangPayload.protected(it) && RimeSchemePayload.resource(it)
    }.toSortedMap().also { entries ->
        require(entries.values.all { it.size >= 0 && it.sha256.matches(Regex("[0-9a-f]{64}")) })
    }
    val identity: String? = resources.takeIf { "wanxiang.schema.yaml" in it }?.let { entries ->
        val digest = MessageDigest.getInstance("SHA-256")
        entries.forEach { (path, value) ->
            digest.update("$path\u0000${value.size}\u0000${value.sha256}\n".toByteArray(Charsets.UTF_8))
        }
        digest.digest().hex()
    }

    fun difference(target: File, checkActive: () -> Unit = {}): BundledResourceDifference? {
        val id = identity ?: return null
        val root = target.canonicalFile
        // Do not advertise a replacement for a directory containing another scheme only.
        if (!WanxiangPayload.child(root, "wanxiang.schema.yaml").isFile) return null
        val buffer = ByteArray(64 * 1024)
        val digest = MessageDigest.getInstance("SHA-256")
        for ((path, expected) in resources) {
            checkActive()
            val file = WanxiangPayload.child(root, path)
            if (!file.isFile || file.length() != expected.size) return BundledResourceDifference(id, path)
            digest.reset()
            file.inputStream().use { input ->
                var remaining = expected.size
                while (remaining > 0) {
                    checkActive()
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) return BundledResourceDifference(id, path)
                    digest.update(buffer, 0, count)
                    remaining -= count
                }
                if (input.read() != -1) return BundledResourceDifference(id, path)
            }
            if (digest.digest().hex() != expected.sha256) return BundledResourceDifference(id, path)
        }
        return null
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
}
