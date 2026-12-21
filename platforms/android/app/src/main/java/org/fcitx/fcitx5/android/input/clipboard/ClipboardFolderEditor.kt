/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.input.clipboard

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.clipboard.ClipboardManager
import org.fcitx.fcitx5.android.data.clipboard.db.ClipboardFolder
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import org.fcitx.fcitx5.android.input.voice.VoiceInputProviderManager
import org.fcitx.fcitx5.android.input.voice.js.JsAppDialog
import org.fcitx.fcitx5.android.input.voice.js.JsAppInputConnection
import org.fcitx.fcitx5.android.utils.toast

/** The attached panel routes names to the local field through the existing IME editor connection. */
internal object ClipboardFolderEditor {
    fun open(service: FcitxInputMethodService, folder: ClipboardFolder?, onClosed: (Int?) -> Unit) {
        val token = service.editorSession.capture() ?: return
        val connection = service.applicationInputConnection ?: return
        if (!token.isCurrent()) return
        if (VoiceInputProviderManager.isActive()) VoiceInputProviderManager.stop(service)
        ClipboardSearchController.stop()
        service.jsAppDismiss?.invoke()

        var saving = false
        var savedFolderId: Int? = null
        lateinit var dialog: JsAppDialog
        val dismiss: () -> Unit = { dialog.dismiss() }
        fun isCurrent() = token.isCurrent() && service.applicationInputConnection === connection &&
            service.jsAppDismiss === dismiss
        dialog = JsAppDialog(
            service,
            event = event@{ event, values ->
                if (!isCurrent() || event == "cancel" || event == "close") {
                    dialog.dismiss()
                    return@event
                }
                if (event != "save" || saving) return@event
                val name = values["folder"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isEmpty()) {
                    dialog.showError(service.getString(R.string.clipboard_folder_name_required))
                    return@event
                }
                saving = true
                dialog.showError("")
                dialog.setBusy(true)
                service.lifecycleScope.launch {
                    try {
                        savedFolderId = ClipboardManager.saveFolder(folder?.id, name)
                        if (isCurrent()) dialog.dismiss()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: IllegalArgumentException) {
                        if (isCurrent()) dialog.showError(service.getString(R.string.clipboard_folder_name_used))
                    } catch (_: Exception) {
                        if (isCurrent()) dialog.showError(service.getString(R.string.save_failed))
                    } finally {
                        saving = false
                        if (isCurrent()) dialog.setBusy(false)
                    }
                }
            },
            closed = {
                if (service.jsAppDismiss === dismiss) {
                    service.jsAppInputConnection = null
                    service.jsAppDismiss = null
                    service.resetJsAppEditorState()
                    service.lifecycleScope.launch {
                        yield()
                        if (token.isCurrent() && service.applicationInputConnection === connection &&
                            service.jsAppDismiss == null
                        ) onClosed(savedFolderId)
                    }
                }
            },
            inputLimit = ClipboardFolder.MAX_NAME_LENGTH
        )
        try {
            service.finishComposing()
            service.resetJsAppEditorState()
            service.jsAppInputConnection = JsAppInputConnection.blocked(service)
            service.jsAppDismiss = dismiss
            dialog.render(spec(service, folder))
            service.showDialog(dialog)
            if (!dialog.isShowing) dialog.dismiss()
        } catch (_: Exception) {
            dialog.dismiss()
            service.toast(R.string.save_failed)
        }
    }

    private fun spec(service: FcitxInputMethodService, folder: ClipboardFolder?) = buildJsonObject {
        val title = if (folder == null) R.string.clipboard_new_folder else R.string.clipboard_rename_folder
        put("maxWidth", 360)
        put("maxHeight", 220)
        putJsonObject("layout") {
            put("type", "column")
            putJsonArray("children") {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", service.getString(title))
                    put("size", 18)
                    put("bold", true)
                })
                add(buildJsonObject {
                    put("type", "input")
                    put("id", "folder")
                    put("placeholder", service.getString(R.string.clipboard_folder_name))
                    put("value", folder?.name.orEmpty())
                })
                add(buildJsonObject {
                    put("type", "actions")
                    putJsonArray("children") {
                        for ((id, label) in listOf("cancel" to android.R.string.cancel, "save" to android.R.string.ok)) {
                            add(buildJsonObject {
                                put("type", "button")
                                put("id", id)
                                put("label", service.getString(label))
                                put("style", if (id == "save") "filled" else "text")
                            })
                        }
                    }
                })
            }
        }
    }
}
