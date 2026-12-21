/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber
import org.fcitx.fcitx5.android.core.FcitxLifecycle
import org.fcitx.fcitx5.android.core.RawConfig
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.ui.main.settings.PreferenceScreenFactory

class MainViewModel : ViewModel() {
    enum class ButtonMode { NONE, EDIT, DELETE }

    val toolbarButton = MutableLiveData(ButtonMode.NONE)

    val fcitx: FcitxConnection = FcitxDaemon.connect(javaClass.name)

    internal data class PreeditState(val value: String? = null, val busy: Boolean = false, val failed: Boolean = false)
    private val mutablePreedit = MutableLiveData(PreeditState())
    internal val preeditState: LiveData<PreeditState> get() = mutablePreedit

    /** Retain the existing rime.conf storage and native presentation update. */
    internal fun requestPreeditMode(value: String? = null) {
        val previous = mutablePreedit.value ?: PreeditState()
        if (previous.busy) return
        require(value == null || value in PREEDIT_MODES)
        mutablePreedit.value = previous.copy(busy = true, failed = false)
        viewModelScope.launch {
            try {
                val actual = fcitx.runOnReady {
                    if (value != null) setImConfig("rime", RawConfig(arrayOf(RawConfig("PreeditMode", value))))
                    getImConfig("rime").findByName("cfg")?.findByName("PreeditMode")?.value
                }
                require(actual in PREEDIT_MODES) { "Missing or invalid PreeditMode" }
                mutablePreedit.value = PreeditState(actual)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                Timber.w(error, "Unable to read or update preedit mode")
                mutablePreedit.value = previous.copy(busy = false, failed = true)
            }
        }
    }

    init {
        // Deployment settings are prepared by the engine owner, not by a settings Activity.
        fcitx.lifecycleState?.let { states ->
            viewModelScope.launch {
                states.collectLatest { state ->
                    if (state == FcitxLifecycle.State.READY) requestPreeditMode()
                }
            }
        }
    }

    internal enum class RimeMaintenance(val path: String) {
        Deploy("deploy"),
        CleanDeploy("clean-deploy"),
        Sync("sync"),
    }

    private val maintenanceInProgress = MutableLiveData<RimeMaintenance?>(null)
    internal val rimeMaintenanceInProgress: LiveData<RimeMaintenance?> get() = maintenanceInProgress

    internal val canRunRimeMaintenance: Boolean
        get() = maintenanceInProgress.value == null &&
            (fcitx.lifecycleState?.value ?: FcitxLifecycle.State.READY) == FcitxLifecycle.State.READY

    internal fun requestRimeMaintenance(context: Context, action: RimeMaintenance) {
        if (!canRunRimeMaintenance) return
        maintenanceInProgress.value = action
        PreferenceScreenFactory.runAddonAction(context, "rime", action.path)
            .invokeOnCompletion { maintenanceInProgress.postValue(null) }
    }

    /**
     * 搜索跳转后需要滚动到的偏好键。
     *
     * 用 ViewModel 而不是 Nav 参数传递，原因有二：
     * 1. 目标页可能还没创建（导航是异步的），参数会丢失传递时机；
     * 2. 搜索结果点击后先存键再导航，目标页在自己的 `onViewCreated` 里取用，
     *    顺序天然正确，不需要额外的握手协议。
     *
     * 只保留一个待滚动键：用户不会同时点两条结果，后一次点击覆盖前一次即可。
     */
    private var pendingPreferenceScrollKey: String? = null

    /** 请求目标页滚动到指定偏好项。 */
    fun requestPreferenceScroll(key: String) {
        pendingPreferenceScrollKey = key
    }

    /** 读取待滚动键但不消费。 */
    fun peekPendingPreferenceScrollKey(): String? = pendingPreferenceScrollKey

    /**
     * 消费待滚动键。
     *
     * 只在键仍与 [key] 相同时清空——这样「A 页没有该项、B 页才有」的场景中，
     * A 页的失败尝试不会把 B 页该用的键清掉。
     */
    fun consumePendingPreferenceScrollKey(key: String) {
        if (pendingPreferenceScrollKey == key) pendingPreferenceScrollKey = null
    }

    fun disableToolbarEditButton() {
        toolbarButton.value = ButtonMode.NONE
    }

    override fun onCleared() {
        FcitxDaemon.disconnect(javaClass.name)
    }

    internal companion object {
        val PREEDIT_MODES = listOf("No", "ComposingText", "CommitPreview")
    }
}
