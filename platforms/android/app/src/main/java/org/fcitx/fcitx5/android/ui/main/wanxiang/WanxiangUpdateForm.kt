/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.ui.main.wanxiang

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.textview.MaterialTextView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.WanxiangProtection
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.materialswitch.MaterialSwitch
import org.fcitx.fcitx5.android.ui.common.OperationStatusView
import org.fcitx.fcitx5.android.ui.common.WrappingActionRow
import org.fcitx.fcitx5.android.ui.main.settings.behavior.editor.EditorUi
import org.fcitx.fcitx5.android.utils.settingsColor

/** Options scroll independently; the current operation stays within reach. */
internal class WanxiangUpdateForm(context: Context, initial: WanxiangSelection) : LinearLayout(context) {
    val content = column().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
    val scroll = ScrollView(context).apply { isFillViewport = true; addView(content) }
    val target = text(R.string.wanxiang_loading_directory).apply { setTextIsSelectable(true) }
    private val profile = text(R.string.wanxiang_loading_directory, title = true).apply { textSize = 14f }
    val status = OperationStatusView(context)
    val update = MaterialButton(context).apply {
        setText(R.string.wanxiang_start)
        isAllCaps = false
        minHeight = dp(48)
        minimumHeight = dp(48)
    }
    val cancel: MaterialButton = EditorUi.button(context, android.R.string.cancel, tonal = true) {}
    val retryDirectory = EditorUi.button(context, R.string.wanxiang_retry_directory, tonal = true) {}
    val advanced = EditorUi.button(context, R.string.wanxiang_advanced_open, tonal = true) { onAdvanced() }
    private val footer = column().apply { setPadding(dp(16), dp(4), dp(16), dp(8)) }
    private val controls = box()
    private val actions = WrappingActionRow(context).apply { addView(update); addView(cancel); addView(retryDirectory) }
    private val pathBody = column().apply {
        addView(target)
        addView(text(R.string.wanxiang_directory_hint), gap())
    }
    private val directoryToggle = EditorUi.settingRow(context, R.string.wanxiang_directory,
        R.drawable.ic_baseline_expand_more_24) { showPath(!pathExpanded) }
    var pathExpanded = false
        private set
    private val initialSelection = initial.asEvo()
    private val components = linkedMapOf(
        WanxiangPackage.Kind.MODEL to R.string.wanxiang_scope_model,
        WanxiangPackage.Kind.DICTIONARY to R.string.wanxiang_scope_dictionary,
        WanxiangPackage.Kind.SCHEME to R.string.wanxiang_scope_scheme
    ).mapValues { (kind, label) -> MaterialCheckBox(context).apply {
        setText(label)
        isChecked = kind in initialSelection.components.orEmpty()
    } }
    var onSelectionChanged: (WanxiangSelection) -> Unit = {}
    var onProtection: () -> Unit = {}
    var onToken: () -> Unit = {}
    var onGithubCheck: () -> Unit = {}
    var onExtra: () -> Unit = {}
    var onAdvanced: () -> Unit = {}
    private var protection = initial.protection
    private var extras = initial.extraDictionaries
    private val autoMountExtras = MaterialSwitch(context).apply {
        setText(R.string.wanxiang_extra_auto_mount)
        isChecked = initialSelection.autoMountExtras == true
        minimumHeight = dp(48)
        setPaddingRelative(dp(2), 0, dp(2), 0)
    }
    private val protectionButton = EditorUi.button(context, R.string.wanxiang_protection_edit, tonal = true) { onProtection() }
    private val tokenButton = EditorUi.button(context, R.string.wanxiang_token, tonal = true) { onToken() }
    private val checkButton = EditorUi.button(context, R.string.wanxiang_github_check, tonal = true) { onGithubCheck() }
    private val extraButton = EditorUi.button(context, R.string.wanxiang_extra_choose, tonal = true) { onExtra() }
    private val extraSummary = text(R.string.wanxiang_extra_selected)
    private val tokenSummary = text(R.string.wanxiang_token_unset)
    private var busy = false
    private var targetAvailable = false
    private var compact = false

    init {
        orientation = VERTICAL
        addView(scroll, LayoutParams(-1, 0, 1f))
        addView(footer, LayoutParams(-1, -2))
        // The target is visible even while its long filesystem path is collapsed.
        content.addView(column().apply {
            addView(LinearLayout(context).apply {
                orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(profile, LayoutParams(0, -2, 1f))
                addView(directoryToggle, LayoutParams(-2, -2))
            })
            addView(pathBody, LayoutParams(-1, -2))
        }, block(8))
        showPath(false)

        controls.addView(text(R.string.wanxiang_update_options, title = true))
        controls.addView(text(R.string.wanxiang_evo_components_hint), gap())
        controls.addView(WrappingActionRow(context).apply {
            startAligned = true
            components.values.forEach { checkbox ->
                checkbox.minimumHeight = dp(48)
                addView(checkbox)
            }
        }, LayoutParams(-1, -2))
        controls.addView(rule())
        extraSummary.text = context.getString(R.string.wanxiang_extra_selected, extras.size)
        controls.addView(LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(column().apply {
                addView(text(R.string.wanxiang_extra, title = true))
                addView(extraSummary)
            }, LayoutParams(0, -2, 1f))
            addView(extraButton, LayoutParams(-2, -2))
        })
        controls.addView(autoMountExtras, LayoutParams(-1, -2))
        controls.addView(text(R.string.wanxiang_extra_hint), gap())
        content.addView(EditorUi.card(context, controls), block())

        // Less frequently used controls share one compact card.
        content.addView(EditorUi.card(context, box().apply {
            addView(disclosure(R.string.wanxiang_protection, column().apply {
                addView(text(R.string.wanxiang_protection_hint))
                addView(WrappingActionRow(context).apply { addView(protectionButton) }, gap())
            }))
            addView(rule())
            addView(disclosure(R.string.wanxiang_network_options, column().apply {
                addView(tokenSummary)
                addView(text(R.string.wanxiang_token_hint), gap())
                addView(WrappingActionRow(context).apply { addView(tokenButton); addView(checkButton) }, gap())
            }))
            addView(rule())
            addView(advanced, LayoutParams(-1, -2))
        }), block())
        content.addView(text(R.string.wanxiang_preserve_hint), block(4))
        footer.addView(status, block(4))
        footer.addView(actions, LayoutParams(-1, -2))
        components.values.forEach { checkbox ->
            checkbox.setOnCheckedChangeListener { _, _ ->
                refreshControls()
                onSelectionChanged(selection())
            }
        }
        autoMountExtras.setOnCheckedChangeListener { _, _ -> onSelectionChanged(selection()) }
        setBusy(false, canUpdate = false)
    }

    fun setTarget(value: WanxiangTarget?, waiting: Boolean) {
        val fallback = if (waiting) R.string.wanxiang_waiting_directory else R.string.wanxiang_loading_directory
        target.text = value?.let { "${it.profile}\n${it.path}" } ?: context.getString(fallback)
        profile.text = value?.let { context.getString(R.string.wanxiang_current_target, it.profile) }
            ?: context.getString(if (waiting) R.string.wanxiang_preparing else R.string.wanxiang_loading_directory)
    }

    fun showPath(expanded: Boolean) {
        pathExpanded = expanded
        pathBody.visibility = if (expanded) VISIBLE else GONE
        directoryToggle.setIconResource(if (expanded) R.drawable.ic_baseline_expand_less_24 else R.drawable.ic_baseline_expand_more_24)
        ViewCompat.setStateDescription(directoryToggle, context.getString(if (expanded) R.string.wanxiang_expanded else R.string.wanxiang_collapsed))
    }

    fun selection() = initialSelection.copy(
        protection = protection,
        extraDictionaries = extras,
        autoMountExtras = autoMountExtras.isChecked,
        components = components.filterValues { it.isChecked }.keys.toList()
    )
    fun protectionText() = protection
    fun setProtection(value: String) {
        WanxiangProtection(value)
        protection = value
        onSelectionChanged(selection())
    }
    fun setExtras(ids: List<String>) {
        extras = ids
        extraSummary.text = context.getString(R.string.wanxiang_extra_selected, ids.size)
        refreshControls()
        onSelectionChanged(selection())
    }
    fun setTokenConfigured(value: Boolean) { tokenSummary.setText(if (value) R.string.wanxiang_token_set else R.string.wanxiang_token_unset) }

    fun setBusy(value: Boolean, canUpdate: Boolean, canCancel: Boolean = true) {
        busy = value
        targetAvailable = canUpdate
        refreshControls()
        cancel.visibility = if (value) View.VISIBLE else View.GONE
        cancel.isEnabled = value && canCancel
        retryDirectory.visibility = if (!value && !canUpdate) View.VISIBLE else View.GONE
        retryDirectory.isEnabled = !value
        val fullWidth = cancel.visibility == GONE && retryDirectory.visibility == GONE
        val width = if (fullWidth) LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT
        if (update.layoutParams.width != width) update.layoutParams = ViewGroup.MarginLayoutParams(width, LayoutParams.WRAP_CONTENT)
    }

    private fun refreshControls() {
        components.values.forEach { it.isEnabled = !busy }
        autoMountExtras.isEnabled = !busy
        listOf(protectionButton, tokenButton, checkButton, extraButton, advanced).forEach { it.isEnabled = !busy }
        update.isEnabled = !busy && targetAvailable &&
            (components.values.any { it.isChecked } || extras.isNotEmpty())
    }

    /** Very short windows retain all actions by scrolling them with the form. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        footer.measure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val short = MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED &&
            MeasureSpec.getSize(heightMeasureSpec) < maxOf(dp(420), footer.measuredHeight + dp(160))
        if (short != compact) {
            compact = short
            (footer.parent as ViewGroup).removeView(footer)
            if (short) content.addView(footer, LayoutParams(-1, -2)) else addView(footer, LayoutParams(-1, -2))
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun disclosure(label: Int, body: View): View = column().apply {
        val toggle = EditorUi.settingRow(context, label, R.drawable.ic_baseline_expand_more_24) {}.apply {
            setIconResource(R.drawable.ic_baseline_expand_more_24)
            iconGravity = MaterialButton.ICON_GRAVITY_END
            setOnClickListener {
                val expanded = body.visibility != View.VISIBLE
                body.visibility = if (expanded) View.VISIBLE else View.GONE
                setIconResource(if (expanded) R.drawable.ic_baseline_expand_less_24 else R.drawable.ic_baseline_expand_more_24)
                ViewCompat.setStateDescription(this, context.getString(if (expanded) R.string.wanxiang_expanded else R.string.wanxiang_collapsed))
            }
        }
        ViewCompat.setStateDescription(toggle, context.getString(R.string.wanxiang_collapsed))
        body.visibility = View.GONE
        addView(toggle, LayoutParams(-1, -2))
        addView(body, gap())
    }
    private fun rule() = View(context).apply {
        setBackgroundColor(context.settingsColor(com.google.android.material.R.attr.colorOutlineVariant))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LayoutParams(-1, dp(1))
    }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun box() = column().apply { setPadding(dp(12), dp(8), dp(12), dp(8)) }
    private fun text(label: Int, title: Boolean = false): TextView = MaterialTextView(context).apply {
        setText(label)
        setTextAppearance(if (title) com.google.android.material.R.style.TextAppearance_Material3_TitleMedium
            else com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        setTextColor(context.settingsColor(if (title) com.google.android.material.R.attr.colorOnSurface else com.google.android.material.R.attr.colorOnSurfaceVariant))
    }
    private fun gap() = LayoutParams(-1, -2).apply { topMargin = dp(4) }
    private fun block(bottom: Int = 8) = LayoutParams(-1, -2).apply { bottomMargin = dp(bottom) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
