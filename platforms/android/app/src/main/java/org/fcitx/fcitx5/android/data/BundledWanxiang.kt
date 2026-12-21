/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import org.fcitx.directrime.ProfileArchive
import java.io.File
import java.security.MessageDigest

/** APK-only scheme source. Never participates in shared data synchronization. */
internal object BundledWanxiang {
    private const val DIRECTORY = "bundled/rime"
    private const val MAX_BYTES = 512L * 1024 * 1024

    @Serializable
    private data class Manifest(
        val repository: String,
        val branch: String,
        val commit: String,
        val sha256: String,
        val files: Int,
        @SerialName("file_hashes") val fileHashes: Map<String, BundledResourceDigest> = emptyMap(),
    )

    fun available(context: Context): Boolean {
        val names = context.assets.list(DIRECTORY).orEmpty()
        return "wanxiang.zip" in names && "manifest.json" in names
    }

    private fun manifest(context: Context): Manifest {
        val manifest = context.assets.open("$DIRECTORY/manifest.json").bufferedReader().use {
            Json.decodeFromString<Manifest>(it.readText())
        }
        require(manifest.repository == "amzxyz/rime-wanxiang" &&
            manifest.branch == "rime-wanxiang-for-librime-evo" &&
            manifest.commit.matches(Regex("[0-9a-f]{40}")) &&
            manifest.sha256.matches(Regex("[0-9a-f]{64}")) && manifest.files > 0) {
            "内置万象方案来源无效"
        }
        return manifest
    }

    /** Read-only comparison of the active profile against the APK's resource bytes. */
    suspend fun difference(context: Context, target: File): BundledResourceDifference? {
        if (!available(context)) return null
        val resources = manifest(context).fileHashes
        val checker = BundledResourceCheck(resources)
        val id = checker.identity ?: return null
        if (context.getSharedPreferences("bundled_scheme_notice", Context.MODE_PRIVATE)
                .getString("ignored", null) == id) return null
        val coroutine = currentCoroutineContext()
        return checker.difference(target) { coroutine.ensureActive() }
    }

    fun ignoreDifference(context: Context, identity: String) {
        context.getSharedPreferences("bundled_scheme_notice", Context.MODE_PRIVATE)
            .edit().putString("ignored", identity).apply()
    }

    /** The returned temporary ZIP is owned and removed by the caller. */
    fun copyArchive(context: Context): File {
        val manifest = manifest(context)
        val directory = File(context.cacheDir.canonicalFile, "rime-import")
        check(directory.isDirectory || directory.mkdirs())
        val archive = File.createTempFile("bundled-wanxiang-", ".zip", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            context.assets.open("$DIRECTORY/wanxiang.zip").use { input ->
                archive.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var bytes = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        require(bytes <= MAX_BYTES) { "内置万象方案 ZIP 超过大小限制" }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            check(digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == manifest.sha256) {
                "内置万象方案校验失败"
            }
            return archive
        } catch (error: Throwable) {
            archive.delete()
            throw error
        }
    }

    /** Stage only APK resources, including data/ and Lua binary assets. Never replace user state. */
    internal fun prepareUpdate(archive: File, staging: File, target: File): PreparedRimeInstall {
        archive.inputStream().use { ProfileArchive.extract(it, staging) }
        require(File(staging, "wanxiang.schema.yaml").isFile) { "内置万象方案缺失" }
        RimeResourceImports.protectUpdate(staging, target)
        staging.walkTopDown().filter(File::isFile).toList().forEach { file ->
            val path = file.relativeTo(staging).invariantSeparatorsPath
            if (WanxiangPayload.protected(path) || !RimeSchemePayload.resource(path)) {
                check(file.delete()) { "无法排除用户配置：$path" }
            }
        }
        // Generic resource installation includes data/; the staging filter above also
        // protects personal overrides, which the generic updater can otherwise replace.
        return PreparedRimeInstall(target, staging, RimeInstallPolicy.CUSTOM_UPDATE)
    }

    /** First installation only. Publish a whole directory atomically, never merge into user data. */
    fun installInitial(context: Context, target: File) {
        val archive = copyArchive(context)
        try {
            installInitialArchive(archive, target)
        } finally {
            archive.delete()
        }
    }

    internal fun installInitialArchive(archive: File, target: File) {
        check(!target.exists()) { "默认方案目录已经存在" }
        val staging = File.createTempFile(".bundled-wanxiang-", ".import", target.parentFile!!)
        check(staging.delete())
        try {
            archive.inputStream().use { ProfileArchive.extract(it, staging) }
            check(!target.exists() && staging.renameTo(target)) { "无法安装内置万象方案" }
        } finally {
            staging.deleteRecursively()
        }
    }
}
