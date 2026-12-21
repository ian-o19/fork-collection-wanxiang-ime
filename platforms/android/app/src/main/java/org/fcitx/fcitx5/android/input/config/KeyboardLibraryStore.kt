/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.config

import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.keyboard.LayoutVariantResolver
import org.fcitx.fcitx5.android.input.keyboard.NumericLayoutResolver
import timber.log.Timber
import java.io.File
import java.util.UUID

/** Flat layout resources only. No schema or display name is a layout ID. */
@Serializable
internal data class KeyboardLibraryFile(
    val version: Int = 2,
    val library: KeyboardLayoutLibrary,
)

internal object KeyboardLibraryStore {
    private const val FILE_NAME = "KeyboardLibrary.json"
    private val codec = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }
    private val bindingSerializer = MapSerializer(String.serializer(), String.serializer())
    private var cached: KeyboardLayoutCatalog? = null
    private var cachedFile: File? = null
    private var revision = 0L
    private var projected: Projection? = null
    private var projectionLoadFailed = false
    private var bindingSource: String? = null
    private var bindingCache: Map<String, String> = emptyMap()

    @Synchronized
    fun bindings(): Map<String, String> {
        val raw = AppPrefs.getInstance().keyboard.schemaKeyboardBindings.getValue()
        if (raw != bindingSource) {
            bindingCache = runCatching { codec.decodeFromString(bindingSerializer, raw) }
                .onFailure { Timber.w(it, "Invalid scheme keyboard bindings") }
                .getOrDefault(emptyMap())
            bindingSource = raw
        }
        return bindingCache
    }

    /** Only scheme settings call this. No deployment and no scheme switch. */
    @Synchronized
    fun bind(schemaId: String, layoutId: String?) {
        require(schemaId.isNotBlank())
        if (layoutId != null) {
            require(read().layouts[layoutId]?.isGroup == true)
        }
        val previous = bindings()
        val next = previous.toMutableMap()
        if (layoutId == null) next.remove(schemaId) else next[schemaId] = layoutId
        if (next == previous) return
        saveBindings(next)
        ConfigProviders.notifyKeyboardLibraryChanged()
    }

    private fun saveBindings(bindings: Map<String, String>) {
        val raw = codec.encodeToString(bindingSerializer, bindings.toSortedMap())
        AppPrefs.getInstance().keyboard.schemaKeyboardBindings.setValue(raw)
        bindingSource = raw
        bindingCache = bindings.toMap()
    }

    internal data class Projection(
        val catalog: KeyboardLayoutCatalog,
        val bindings: Map<String, String>,
        val json: JsonObject,
        val revision: Long,
    )

    private fun file(): File = File(requireNotNull(UserConfigFiles.configDir()), FILE_NAME)

    private fun asLibrary(catalog: KeyboardLayoutCatalog) =
        KeyboardLayoutLibrary(catalog.layouts.values.toList())

    /** Read only on first use or explicit invalidation. Corruption must never become an empty writable library. */
    @Synchronized
    fun read(): KeyboardLayoutCatalog {
        val path = file()
        if (cachedFile == path) cached?.let { return it }
        val catalog = if (path.exists() || File(path.path + ".bak").exists()) {
            val saved = codec.decodeFromString<KeyboardLibraryFile>(
                AtomicFile(path).openRead().bufferedReader().use { it.readText() })
            require(saved.version in 1..2) { "Unsupported keyboard library version" }
            // v1 groups and reverse associations are no longer interpreted.
            // Preserve all layout IDs and edited content; add missing bundled defaults.
            val layouts = saved.library.layouts.associateBy { it.id }.toMutableMap()
            BuiltinKeyboardLayout.catalog?.layouts?.forEach { (id, preset) ->
                val existing = layouts[id]
                layouts[id] = if (existing == null) preset else {
                    val refreshed = BuiltinLayoutCatalog.refreshPresetHeight(
                        BuiltinLayoutCatalog.refreshPresetRows(existing, preset),
                        preset,
                    )
                    if (saved.version == 1) refreshed.copy(
                        alias = refreshed.alias.ifBlank { preset.alias },
                        author = refreshed.author.ifBlank { preset.author },
                    ) else refreshed
                }
            }
            checked(KeyboardLayoutLibrary(layouts.values.toList()))
        } else requireNotNull(BuiltinKeyboardLayout.catalog)
        cachedFile = path
        cached = catalog
        projectionLoadFailed = false
        return catalog
    }

    private fun checked(library: KeyboardLayoutLibrary): KeyboardLayoutCatalog {
        require(library.layouts.all { validContent(it.content) }) { "Keyboard has no valid rows" }
        val catalog = KeyboardLayoutCatalog(library)
        val layouts = library.layouts.map { layout ->
            val companions = if (layout.isGroup) catalog.companionsFor(layout) else null
            if (companions == layout.companions) layout else layout.copy(companions = companions)
        }
        return if (library.layouts == layouts) catalog else KeyboardLayoutCatalog(KeyboardLayoutLibrary(layouts))
    }

    internal fun validContent(content: JsonElement): Boolean {
        val rows = LayoutVariantResolver.rowsArrayOf(content) ?: return false
        return rows.isNotEmpty() && rows.all { row ->
            row is JsonArray && row.isNotEmpty() && row.all { it is JsonObject }
        }
    }

    @Synchronized
    fun update(transform: (KeyboardLayoutLibrary) -> KeyboardLayoutLibrary): KeyboardLayoutCatalog {
        val before = read()
        val previous = asLibrary(before)
        val next = transform(previous)
        if (next == previous) return before
        val after = checked(next)
        val path = file()
        path.parentFile?.mkdirs()
        val atomic = AtomicFile(path)
        val bytes = codec.encodeToString(KeyboardLibraryFile(library = asLibrary(after)))
            .toByteArray(Charsets.UTF_8)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
        val primaryIds = bindings().values.toSet() + BuiltinKeyboardLayout.catalog?.layouts.orEmpty().keys
        val relevant = buildSet {
            addAll(primaryIds)
            for (id in primaryIds) {
                for (set in listOf(before.layouts[id]?.companions, after.layouts[id]?.companions).filterNotNull()) {
                    set.mainId?.let { add(it) }
                    add(set.englishId)
                    add(set.numberId)
                    add(set.symbolId)
                }
            }
        }
        fun sameRendering(old: KeyboardLayoutDefinition?, new: KeyboardLayoutDefinition?) =
            old?.content == new?.content && old?.role == new?.role &&
                old?.uppercaseLetters == new?.uppercaseLetters && old?.companions == new?.companions
        val affectsActive = relevant.any { !sameRendering(before.layouts[it], after.layouts[it]) }
        cached = after
        cachedFile = path
        // Preserve a render snapshot on metadata-only changes. For other rows
        // rebuild the lookup index, but only relevant rendering changes notify the IME.
        val oldProjection = projected
        val sameRows = before.layouts.keys == after.layouts.keys && before.layouts.all { (id, old) ->
            sameRendering(old, after.layouts[id])
        }
        projected = if (sameRows) oldProjection?.copy(catalog = after) else null
        if (affectsActive) ConfigProviders.notifyKeyboardLibraryChanged()
        return after
    }

    fun saveLayout(
        layout: KeyboardLayoutDefinition,
        preserveCompanions: Boolean = false,
        bindToGroup: String? = null,
    ) = update { library ->
        val current = if (preserveCompanions) library.layouts.firstOrNull { it.id == layout.id } else null
        val definition = if (current != null) layout.copy(companions = current.companions) else layout
        val saved = BuiltinLayoutCatalog.preserveAuxBarChoice(definition, BuiltinKeyboardLayout.catalog?.layouts?.get(layout.id))
        val layouts = library.layouts.filterNot { it.id == saved.id } + saved
        library.copy(layouts = if (bindToGroup == null) layouts
            else withMemberBinding(layouts, bindToGroup, saved.role, saved.id))
    }

    fun bindGroupMember(groupId: String, role: KeyboardRole, layoutId: String) = update { library ->
        library.copy(layouts = withMemberBinding(library.layouts, groupId, role, layoutId))
    }

    private fun withMemberBinding(
        layouts: List<KeyboardLayoutDefinition>,
        groupId: String,
        role: KeyboardRole,
        layoutId: String,
    ): List<KeyboardLayoutDefinition> {
        val group = requireNotNull(layouts.find { it.id == groupId && it.isGroup })
        require(role != KeyboardRole.FUNCTION)
        require(layouts.any { it.id == layoutId && it.role == role } ||
            role == KeyboardRole.SYMBOL && layoutId == BuiltinLayoutCatalog.SYMBOL_PICKER_ID)
        return layouts.map { layout ->
            if (layout.id == groupId) group.copy(companions = requireNotNull(group.companions).withLayout(role, layoutId))
            else layout
        }
    }

    fun updateCompanions(mainId: String, transform: (KeyboardCompanions?) -> KeyboardCompanions) =
        update { library ->
            val main = requireNotNull(library.layouts.firstOrNull { it.id == mainId })
            require(main.role == KeyboardRole.CHINESE)
            val updated = main.copy(companions = transform(main.companions))
            library.copy(layouts = library.layouts.map { if (it.id == mainId) updated else it })
        }

    fun setHeight(layoutId: String, key: String, percent: Int): Boolean {
        require(percent in 10..90)
        var found = false
        update { library ->
            library.copy(layouts = library.layouts.map { layout ->
                if (layout.id != layoutId) layout else {
                    found = true
                    val content = (layout.content as? JsonObject)?.toMutableMap()
                        ?: mutableMapOf("default" to layout.content)
                    val metadata = (content["__meta__"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
                    metadata[key] = JsonPrimitive(percent)
                    content["__meta__"] = JsonObject(metadata)
                    layout.copy(content = JsonObject(content))
                }
            })
        }
        return found
    }

    @Synchronized
    fun deleteLayout(id: String): KeyboardLayoutCatalog {
        val result = update { library ->
            require(!id.startsWith("builtin-")) { "Built-in keyboard cannot be deleted" }
            library.copy(layouts = library.layouts.filterNot { it.id == id })
        }
        val previous = bindings()
        val remaining = previous.filterValues { it != id }
        if (remaining != previous) saveBindings(remaining)
        return result
    }

    fun newId(): String = UUID.randomUUID().toString()

    /** Explicit, repeatable import. Original profiles are never overwritten. No guessed schema associations. */
    fun importLegacy(profile: String, root: JsonObject): KeyboardLayoutCatalog =
        importLayouts(profile, root) { key -> legacyId(profile, key) }

    /** Shared resources are independent copies and never replace an existing keyboard. */
    fun importShared(name: String, root: JsonObject): KeyboardLayoutCatalog =
        importLayouts(name, root) { newId() }

    private fun importLayouts(
        profile: String,
        root: JsonObject,
        idFor: (String) -> String,
    ): KeyboardLayoutCatalog = update { library ->
            val layouts = mutableListOf<KeyboardLayoutDefinition>()
        fun imported(key: String, name: String, role: KeyboardRole, rows: JsonElement) =
            if (validContent(rows)) KeyboardLayoutDefinition(idFor(key), name, role, rows, alias = profile) else null
        fun isOwnEntry(key: String) =
            key == "default" || key.isEmpty() || key == "__meta__" || key.startsWith("__variant__:")
            root.forEach { (base, element) ->
                val role = when {
                    base == "text_editor" -> KeyboardRole.FUNCTION
                    NumericLayoutResolver.isNumericLayerLabel(base) -> KeyboardRole.NUMBER
                    isSymbolLayerLabel(base) -> KeyboardRole.SYMBOL
                    else -> KeyboardRole.CHINESE
                }
                val obj = element as? JsonObject
            val own = obj?.let { JsonObject(it.filterKeys(::isOwnEntry)) } ?: element
            val children = obj.orEmpty().mapNotNull { (key, content) ->
                if (isOwnEntry(key)) return@mapNotNull null
                val subRole = when {
                    NumericLayoutResolver.isNumericLayerLabel(key) -> KeyboardRole.NUMBER
                    isSymbolLayerLabel(key) -> KeyboardRole.SYMBOL
                    key.startsWith("__layer__:") -> KeyboardRole.FUNCTION
                    else -> KeyboardRole.CHINESE
                    }
                imported("$base:$key", key.removePrefix("__layer__:"), subRole, content)
            }
            imported(base, base, role, own)?.let { layout ->
                val group = layout.companions?.let { defaults ->
                    defaults.copy(
                        numberId = children.singleOrNull { it.role == KeyboardRole.NUMBER }?.id ?: defaults.numberId,
                        symbolId = children.singleOrNull { it.role == KeyboardRole.SYMBOL }?.id ?: defaults.symbolId,
                    )
                }
                layouts += layout.copy(companions = group)
                }
            layouts += children
            }
            require(layouts.isNotEmpty()) { "No valid keyboards in profile" }
            library.copy(layouts = library.layouts + layouts.filter { candidate ->
                library.layouts.none { it.id == candidate.id }
            })
        }

    private fun legacyId(profile: String, key: String): String =
        "import-" + UUID.nameUUIDFromBytes(("$profile\u0000$key").toByteArray(Charsets.UTF_8))

    private fun isSymbolLayerLabel(label: String) =
        label.removePrefix("__layer__:").let { it == "符号" || it.equals("Symbol", ignoreCase = true) }

    /** A cached, in-memory adapter for existing render/temporary-layer APIs.
     * The authoritative disk format is the flat library, not this projection. */
    @Synchronized
    fun activeProjection(): Projection? {
        if (!AppPrefs.isInitialized()) return null
        if (FcitxApplication.getInstance().isDirectBootMode) return null
        val bindings = bindings()
        projected?.takeIf { it.bindings == bindings }?.let { return it }
        // A corrupt file must not be reparsed on each keyboard signature check.
        // Opening the library explicitly retries read(), without overwriting the file.
        if (projectionLoadFailed) return null
        val catalog = try { read() } catch (e: Exception) {
            projectionLoadFailed = true
            Timber.e(e, "Cannot load keyboard library; using safe layout")
            return null
        }
        val entries = linkedMapOf<String, JsonElement>()
        catalog.layouts.values.forEach { entries[it.id] = it.content }
        catalog.resolve(KeyboardRole.ENGLISH)?.let { entries["default"] = it.content }
        catalog.resolve(KeyboardRole.NUMBER)?.let { entries["数字"] = it.content }
        catalog.resolve(KeyboardRole.FUNCTION)?.let { entries["text_editor"] = it.content }
        return Projection(catalog, bindings, JsonObject(entries), ++revision).also { projected = it }
    }
}
