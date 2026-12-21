/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.main.wanxiang

import android.content.Context
import okhttp3.Request
import org.fcitx.fcitx5.android.data.WanxiangPayload
import org.fcitx.fcitx5.android.utils.FileUtil
import org.json.JSONArray
import java.io.File

internal object WanxiangExtraDictionaries {
    data class Entry(val id: String, val name: String)
    fun parse(text: String): List<Entry> {
        require(text.toByteArray().size <= 256 * 1024)
        val data = JSONArray(text)
        require(data.length() in 1..200) { "附加词库目录为空或过大" }
        val result = (0 until data.length()).map { index ->
            val item = data.getJSONObject(index)
            val id = item.getString("id")
            val name = item.getString("name")
            require(id.matches(Regex("[a-z0-9][a-z0-9_-]{0,63}")) && name.isNotBlank() && name.length <= 80)
            Entry(id, name)
        }
        require(result.distinctBy { it.id }.size == result.size)
        return result
    }
    private fun cache(context: Context) = File(context.noBackupFilesDir, "wanxiang-extra-catalog.json")
    fun cached(context: Context): List<Entry> = runCatching {
        val file = cache(context); require(file.length() <= 256 * 1024); parse(file.readText())
    }.getOrDefault(emptyList())
    fun refresh(context: Context): List<Entry> {
        val url = "https://raw.githubusercontent.com/amzxyz/rime-wanxiang-data/wanxiang/extra-dicts.json"
        val text = WanxiangGithub.client(context).newCall(Request.Builder().url(url).build()).execute().use {
            check(it.isSuccessful) { "附加词库目录 HTTP ${it.code}" }
            WanxiangGithub.bounded(it.body!!.byteStream(), 256 * 1024)
        }
        return parse(text).also { FileUtil.writeAtomically(cache(context), text) }
    }
    /** EVO dictionaries are already encoded upstream. Preserve the header, readings,
     * weights, line endings and all other bytes; never synthesize a legacy variant. */
    fun stage(download: File, payload: File, asset: WanxiangPackage, checkActive: () -> Unit = {}) {
        require(asset.kind == WanxiangPackage.Kind.EXTRA &&
            asset.name.matches(Regex("[a-z0-9][a-z0-9_-]{0,63}\\.dict\\.yaml")))
        require(download.isFile && download.length() in 1..(128L * 1024 * 1024)) {
            "附加词库缺失或超过 128 MiB"
        }
        checkActive()
        // Reject an HTML/error response or truncated header without interpreting any readings.
        val header = ByteArray(64 * 1024)
        val count = download.inputStream().use { input ->
            var length = 0
            while (length < header.size) {
                checkActive()
                val n = input.read(header, length, header.size - length)
                if (n <= 0) break
                length += n
            }
            length
        }
        val lines = String(header, 0, count, Charsets.UTF_8).removePrefix("\uFEFF").lines()
        val end = lines.indexOfFirst { it.trim() == "..." }
        require(end > 0 && lines.take(end).any { it.startsWith("name:") && it.substringAfter(':').isNotBlank() }) {
            "附加词库缺少有效的 YAML 头"
        }
        val target = WanxiangPayload.child(payload.canonicalFile, "dicts/${asset.name}")
        val existingBytes = payload.walkTopDown().filter { it.isFile && it != target }.sumOf { it.length() }
        require(existingBytes + download.length() <= WanxiangPayload.MAX_BYTES)
        FileUtil.writeAtomically(target) { output ->
            download.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    checkActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                }
            }
            checkActive()
        }
    }
}
