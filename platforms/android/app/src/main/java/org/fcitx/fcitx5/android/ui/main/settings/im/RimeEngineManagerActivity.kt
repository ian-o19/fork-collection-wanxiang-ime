/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.main.settings.im

import org.fcitx.fcitx5.android.ui.common.SettingsChoiceDialogBuilder
import org.fcitx.fcitx5.android.ui.common.setSettingsChoices

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.engine.*
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.data.RimeDataDirectoryState
import org.fcitx.fcitx5.android.ui.common.OperationStatusView
import org.fcitx.fcitx5.android.ui.common.SettingsUiActivity
import org.fcitx.fcitx5.android.ui.common.WrappingActionRow
import org.fcitx.fcitx5.android.ui.main.settings.behavior.editor.EditorUi
import org.fcitx.fcitx5.android.utils.FileUtil
import org.fcitx.fcitx5.android.utils.settingsColor
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Switches between the built-in engine and installed provider APKs. */
class RimeEngineManagerActivity : SettingsUiActivity() {
    private val repository by lazy { RimeEngineStore.repository(this) }
    private val connectionName = "${javaClass.name}:${UUID.randomUUID()}"
    private val connection by lazy { FcitxDaemon.connect(connectionName) }
    private lateinit var body: LinearLayout
    private lateinit var status: OperationStatusView
    private var screen: Screen? = null
    private var refreshing = false
    private var operationRunning = false
    private var disconnectAfterOperation = false
    private val stagingToken = UUID.randomUUID().toString()
    private val probeStagingDirectory by lazy {
        File(codeCacheDir, "rime-engine-probe/$stagingToken")
    }

    private data class Screen(
        val state: RimeEngineState,
        val directories: RimeDataDirectoryState,
        val plugins: List<RimePluginEngineCandidate>
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Reclaim probe snapshots whose owning Activity no longer exists.
        activeStagingTokens += stagingToken
        lifecycleScope.launch(Dispatchers.IO) { cleanupOrphanedProbes() }
        val padding = dp(20)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val toolbar = MaterialToolbar(this).apply {
            id = R.id.toolbar
            setTitle(R.string.rime_engine_variants_title)
            setNavigationIcon(R.drawable.ic_baseline_arrow_back_24)
            setNavigationContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)
        }
        root.addView(toolbar)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        content.addView(TextView(this).apply {
            setText(R.string.rime_engine_variants_description)
            textSize = 15f
        })
        status = OperationStatusView(this).apply { show(getString(R.string.rime_engine_loading)) }
        content.addView(status, block(top = 12, bottom = 12))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(body, LinearLayout.LayoutParams(-1, -2))
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        // ToolbarActionBar installs its own navigation listener in setSupportActionBar().
        // Bind afterwards so the visible arrow always follows the Activity back dispatcher.
        toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        connection
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh(
        force: Boolean = false,
        successMessage: CharSequence? = null,
        errorMessage: CharSequence? = null
    ) {
        if (refreshing || (operationRunning && !force)) return
        refreshing = true
        status.show(getString(R.string.rime_engine_loading), state = OperationStatusView.State.WORKING)
        lifecycleScope.launch {
            try {
                val directories = connection.runOnReady {
                    RimeDataDirectoryState.fromConfig(
                        getAddonSubConfig("rime", "profile-manager"),
                        File(getExternalFilesDir(null), "data")
                    )
                }
                val loaded = withContext(Dispatchers.IO) {
                    Screen(repository.state(), directories, RimeEnginePlugins.discover(this@RimeEngineManagerActivity))
                }
                screen = loaded
                render(loaded)
                val fallback = loaded.state.lastFallbackReason
                when {
                    !fallback.isNullOrBlank() -> status.show(getString(R.string.rime_engine_fallback_title),
                        fallback, OperationStatusView.State.ERROR)
                    errorMessage != null -> status.show(getString(R.string.ui_operation_failed), errorMessage,
                        OperationStatusView.State.ERROR)
                    successMessage != null -> status.show(successMessage,
                        state = OperationStatusView.State.SUCCESS)
                    else -> status.show(getString(R.string.rime_engine_ready))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                status.show(getString(R.string.ui_operation_failed), error.message.orEmpty(), OperationStatusView.State.ERROR)
            } finally {
                refreshing = false
            }
        }
    }

    // Read the verified SDK manifest packaged with the APK, never infer the
    // built-in engine from whichever external engine happens to be active.
    private val builtinSdk by lazy {
        runCatching {
            assets.open("bundled/rime-sdk-manifest.json").bufferedReader().use {
                JSONObject(it.readText())
            }
        }.getOrNull()
    }
    private val builtinTitle: String
        get() = getString(if (builtinSdk?.optString("engine_family") == "evo")
            R.string.rime_engine_builtin_evo_name else R.string.rime_engine_builtin_name)

    private fun render(value: Screen) {
        body.removeAllViews()
        sectionTitle(R.string.rime_engine_builtin_section)
        val builtinProfile = if (value.state.active == RimeEngineSelection.Builtin) {
            value.directories.current
        } else value.state.builtinProfile ?: value.directories.current
        body.addView(engineCard(
            title = builtinTitle,
            details = buildString {
                append(getString(R.string.rime_engine_builtin_details, builtinProfile))
                builtinSdk?.optString("librime_commit")?.takeIf { it.matches(Regex("[0-9a-f]{40}")) }
                    ?.let { append("\n").append(it.take(12)) }
            },
            active = value.state.active == RimeEngineSelection.Builtin,
            actions = buildList {
                if (value.state.active != RimeEngineSelection.Builtin) add(
                    action(R.string.rime_engine_switch) {
                        confirmSwitch(RimeEngineSelection.Builtin, builtinTitle)
                    }
                )
            }
        ), block(bottom = 12))

        sectionTitle(R.string.rime_engine_plugin_section)
        if (value.plugins.isEmpty() && value.state.plugins.isEmpty()) emptyText(R.string.rime_engine_no_plugins)
        value.plugins.forEach { candidate ->
            val authorization = value.state.plugins.firstOrNull { it.packageName == candidate.packageName }
                ?.takeIf {
                    it.certificateSha256 == candidate.certificateSha256 &&
                        it.payloadSha256 == candidate.staticInfo.sha256 &&
                        it.soname == candidate.soname
                }
            val selection = RimeEngineSelection(RimeEngineKind.PLUGIN, candidate.packageName)
            val details = buildString {
                append(candidate.declaredLibrimeVersion ?: authorization?.runtimeInfo?.librimeVersion ?: "librime")
                candidate.channel?.let { append(" · ").append(it) }
                append(" · ").append(candidate.staticInfo.abi)
                append("\n").append(candidate.packageName)
                append("\n").append(if (authorization != null) {
                    getString(R.string.rime_engine_plugin_authorized,
                        authorization.profile)
                } else getString(R.string.rime_engine_plugin_needs_authorization))
            }
            body.addView(engineCard(candidate.displayName, details, value.state.active == selection, buildList {
                if (authorization == null) add(action(R.string.rime_engine_authorize) { beginPluginAuthorization(candidate) })
                if (authorization != null && value.state.active != selection) add(action(R.string.rime_engine_switch) {
                    confirmSwitch(selection, candidate.displayName)
                })
                if (authorization != null) add(action(R.string.rime_engine_choose_profile) {
                    chooseProfile(authorization.profile) { profile -> updatePluginProfile(authorization, profile) }
                })
                if (authorization != null && value.state.active != selection) add(action(R.string.rime_engine_revoke) {
                    confirmRevokePlugin(authorization)
                })
            }), block(bottom = 8))
        }
        value.state.plugins.filter { saved ->
            value.plugins.none { it.packageName == saved.packageName }
        }.forEach { missing ->
            val selection = RimeEngineSelection(RimeEngineKind.PLUGIN, missing.packageName)
            body.addView(engineCard(missing.displayName,
                getString(R.string.rime_engine_plugin_missing, missing.packageName),
                value.state.active == selection,
                if (value.state.active == selection) emptyList() else listOf(action(R.string.rime_engine_revoke) {
                    confirmRevokePlugin(missing)
                })), block(bottom = 8))
        }

    }

    private fun beginPluginAuthorization(candidate: RimePluginEngineCandidate) {
        val message = staticDetails(candidate.staticInfo, candidate) + "\n\n" +
            getString(R.string.rime_engine_probe_warning)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rime_engine_static_valid)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.rime_engine_probe_action) { _, _ -> probe(candidate) }
            .show()
    }

    private fun probe(plugin: RimePluginEngineCandidate) {
        status.show(getString(R.string.rime_engine_probing), state = OperationStatusView.State.WORKING)
        lifecycleScope.launch {
            var probeSnapshot: File? = null
            try {
                val executable = withContext(Dispatchers.IO) {
                    val current = RimeEnginePlugins.requireCurrent(this@RimeEngineManagerActivity, plugin)
                    createProbeSnapshot(File(current.libraryPath), current.staticInfo).also { probeSnapshot = it }
                }
                val runtime = RimeEngineProbeService.probe(this@RimeEngineManagerActivity, executable, plugin.staticInfo)
                chooseProfile(selected = screen?.directories?.current) { profile -> confirmPlugin(plugin, runtime, profile) }
                status.show(getString(R.string.rime_engine_probe_succeeded), runtimeDetails(runtime))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                status.show(getString(R.string.rime_engine_probe_failed), error.message.orEmpty(), OperationStatusView.State.ERROR)
            } finally {
                probeSnapshot?.delete()
                if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.DESTROYED) {
                    FileUtil.removeFile(probeStagingDirectory)
                }
            }
        }
    }

    private suspend fun createProbeSnapshot(source: File, expected: RimeEngineStaticInfo): File {
        val directory = probeStagingDirectory.apply {
            check(isDirectory || mkdirs()) { "无法创建引擎探测暂存目录" }
        }
        val target = File.createTempFile("probe-", ".so", directory)
        try {
            source.inputStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= RimeEngineElf.MAX_ENGINE_BYTES) { "引擎文件超过 96 MiB" }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            require(RimeEngineElf.inspect(target, expected.sourceName).sha256 == expected.sha256) {
                "插件引擎在探测前发生变化"
            }
            check(target.setReadOnly()) { "无法保护引擎探测副本" }
            return target
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private fun confirmPlugin(
        candidate: RimePluginEngineCandidate,
        runtime: RimeEngineRuntimeInfo,
        profile: String
    ) {
        val message = runtimeDetails(runtime) + "\n" +
            getString(R.string.rime_engine_profile_value, profile) + "\n\n" +
            getString(R.string.rime_engine_plugin_certificate, candidate.certificateSha256) + "\n\n" +
            getString(R.string.rime_engine_full_trust_warning)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.rime_engine_authorize_title, candidate.displayName))
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.rime_engine_authorize) { _, _ ->
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val verified = RimeEnginePlugins.requireCurrent(
                                this@RimeEngineManagerActivity, candidate)
                            repository.authorizePlugin(PluginRimeEngineAuthorization(
                                packageName = verified.packageName,
                                displayName = verified.displayName,
                                providerId = verified.providerId,
                                certificateSha256 = verified.certificateSha256,
                                payloadSha256 = verified.staticInfo.sha256,
                                soname = verified.soname,
                                staticInfo = verified.staticInfo,
                                runtimeInfo = runtime,
                                profile = profile,
                                authorizedAt = System.currentTimeMillis()
                            ))
                        }
                        status.show(getString(R.string.rime_engine_authorized, candidate.displayName),
                            state = OperationStatusView.State.SUCCESS)
                        refresh()
                    } catch (error: Exception) {
                        status.show(getString(R.string.ui_operation_failed), error.message.orEmpty(), OperationStatusView.State.ERROR)
                    }
                }
            }
            .show()
    }

    private fun confirmSwitch(selection: RimeEngineSelection, name: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.rime_engine_switch_title, name))
            .setMessage(R.string.rime_engine_switch_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.rime_engine_switch) { _, _ ->
                val currentProfile = screen?.directories?.current
                runRepositoryMutation(name) {
                    repository.select(selection, currentProfile)
                    true
                }
            }
            .show()
    }

    private fun updatePluginProfile(record: PluginRimeEngineAuthorization, profile: String) {
        val selection = RimeEngineSelection(RimeEngineKind.PLUGIN, record.packageName)
        val activeName = record.displayName.takeIf { screen?.state?.active == selection }
        runRepositoryMutation(activeName) { repository.updateProfile(selection, profile) }
    }

    private fun confirmRevokePlugin(record: PluginRimeEngineAuthorization) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rime_engine_revoke_title)
            .setMessage(getString(R.string.rime_engine_revoke_message, record.displayName))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.rime_engine_revoke) { _, _ ->
                runRepositoryMutation { repository.revokePlugin(record.packageName); false }
            }.show()
    }

    private fun runRepositoryMutation(switchTarget: String? = null, block: () -> Boolean) {
        if (operationRunning) return
        setOperationRunning(true, switchTarget)
        lifecycleScope.launch {
            try {
                val applied = withContext(NonCancellable + Dispatchers.IO) {
                    block().also { shouldApply ->
                        if (shouldApply) connection.runOnReady {
                            setAddonSubConfig("rime", "engine-variant-switch")
                        }
                    }
                }
                val success = switchTarget?.takeIf { applied }?.let {
                    getString(R.string.rime_engine_switched, it)
                }
                refresh(force = true, successMessage = success)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // The backend has already finished its same-process rollback before returning an
                // error. Reload the persisted state so the active marker and fallback notice agree.
                refresh(force = true, errorMessage = error.message.orEmpty())
            } finally {
                operationRunning = false
                if (!isDestroyed) setEnabledRecursively(body, true)
                if (disconnectAfterOperation) {
                    disconnectAfterOperation = false
                    FcitxDaemon.disconnect(connectionName)
                }
            }
        }
    }

    private fun setOperationRunning(value: Boolean, switchTarget: String? = null) {
        operationRunning = value
        setEnabledRecursively(body, !value)
        if (value) {
            if (switchTarget == null) {
                status.show(getString(R.string.rime_engine_loading), state = OperationStatusView.State.WORKING)
            } else {
                status.show(getString(R.string.rime_engine_switching),
                    getString(R.string.rime_engine_switch_target, switchTarget),
                    OperationStatusView.State.WORKING)
            }
        }
    }

    private fun setEnabledRecursively(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            setEnabledRecursively(view.getChildAt(index), enabled)
        }
    }

    private fun chooseProfile(
        selected: String?,
        onCancel: () -> Unit = {},
        result: (String) -> Unit
    ) {
        val directories = screen?.directories ?: return
        val entries = directories.profiles.toTypedArray()
        if (entries.isEmpty()) {
            onCancel()
            status.show(getString(R.string.ui_operation_failed),
                getString(R.string.rime_engine_no_profiles), OperationStatusView.State.ERROR)
            return
        }
        var choice = entries.indexOf(selected).takeIf { it >= 0 } ?: entries.indexOf(directories.current).coerceAtLeast(0)
        SettingsChoiceDialogBuilder(this)
            .setTitle(R.string.rime_engine_choose_profile)
            .setSettingsChoices(entries, choice) { _, which -> choice = which }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onCancel() }
            .setPositiveButton(android.R.string.ok) { _, _ -> result(entries[choice]) }
            .setOnCancelListener { onCancel() }
            .show()
    }

    private fun engineCard(title: String, details: String, active: Boolean, actions: List<View>): View {
        val padding = dp(16)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(TextView(context).apply {
                text = if (active) getString(R.string.rime_engine_active_name, title) else title
                textSize = 18f
                setTextColor(context.settingsColor(if (active)
                    androidx.appcompat.R.attr.colorPrimary
                else com.google.android.material.R.attr.colorOnSurface))
            })
            addView(TextView(context).apply {
                text = details
                textSize = 13f
                setPadding(0, dp(6), 0, 0)
            })
            if (actions.isNotEmpty()) addView(WrappingActionRow(context).apply {
                actions.forEach(::addView)
            }, block(top = 8))
        }
        return EditorUi.card(this, content)
    }

    private fun action(label: Int, block: () -> Unit): View = EditorUi.button(this, label, action = block)

    private fun sectionTitle(label: Int) {
        body.addView(TextView(this).apply {
            setText(label)
            textSize = 17f
            setPadding(0, dp(12), 0, dp(8))
        })
    }

    private fun emptyText(label: Int) {
        body.addView(TextView(this).apply { setText(label); textSize = 14f }, block(bottom = 8))
    }

    private fun staticDetails(info: RimeEngineStaticInfo, plugin: RimePluginEngineCandidate): String = buildString {
        append(getString(R.string.rime_engine_file_value, info.sourceName)).append('\n')
        append(getString(R.string.rime_engine_abi_value, info.abi, info.bits)).append('\n')
        append(getString(R.string.rime_engine_size_value,
            String.format(Locale.ROOT, "%.2f", info.size / 1024.0 / 1024.0))).append('\n')
        append("SHA-256: ").append(info.sha256).append('\n')
        append("SONAME: ").append(info.soname ?: getString(R.string.none)).append('\n')
        append("Build ID: ").append(info.buildId ?: getString(R.string.none)).append('\n')
        append(getString(R.string.rime_engine_dependencies_value,
            info.neededLibraries.joinToString().ifBlank { getString(R.string.none) }))
        append("\n\n").append(getString(R.string.rime_engine_plugin_package, plugin.packageName))
        append("\n").append(getString(R.string.rime_engine_plugin_certificate, plugin.certificateSha256))
    }

    private fun runtimeDetails(info: RimeEngineRuntimeInfo): String = buildString {
        append(getString(R.string.rime_engine_version_value, info.librimeVersion)).append('\n')
        append(getString(R.string.rime_engine_api_size_value, info.apiDataSize)).append('\n')
        append(getString(R.string.rime_engine_capabilities_value,
            info.capabilities.joinToString().ifBlank { getString(R.string.none) }))
    }

    private fun cleanupOrphanedProbes() {
        listOf(File(codeCacheDir, "rime-engine-probe"))
            .forEach { root ->
                root.listFiles().orEmpty().forEach { entry ->
                    if (entry.name !in activeStagingTokens) {
                        FileUtil.removeFile(entry).onFailure {
                            timber.log.Timber.w(it, "Unable to remove orphaned engine staging path")
                        }
                    }
                }
            }
    }

    override fun onDestroy() {
        // ComponentActivity dispatches ON_DESTROY from super, cancelling lifecycleScope before
        // token paths are unlinked. Open files remain safe to unlink and cannot be recreated.
        super.onDestroy()
        FileUtil.removeFile(probeStagingDirectory)
        activeStagingTokens -= stagingToken
        // NonCancellable switching owns the connection until its repository write, deployment
        // and possible rollback have all completed. Back/rotation may destroy only this UI.
        if (operationRunning) disconnectAfterOperation = true
        else FcitxDaemon.disconnect(connectionName)
    }

    private fun block(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        val activeStagingTokens: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }
}
