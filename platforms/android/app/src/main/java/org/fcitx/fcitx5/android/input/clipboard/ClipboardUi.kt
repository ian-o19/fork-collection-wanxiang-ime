/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.clipboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ViewAnimator
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import androidx.transition.Fade
import androidx.transition.TransitionManager
import com.google.android.material.chip.Chip
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.clipboard.db.ClipboardFolder
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.bar.ui.ToolButton
import splitties.dimensions.dp
import splitties.views.backgroundColor
import splitties.views.dsl.coordinatorlayout.coordinatorLayout
import splitties.views.dsl.coordinatorlayout.defaultLParams
import splitties.views.dsl.core.Ui
import splitties.views.dsl.core.add
import splitties.views.dsl.core.horizontalLayout
import splitties.views.dsl.core.lParams
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.textView
import splitties.views.dsl.core.view
import splitties.views.dsl.core.verticalLayout
import splitties.views.dsl.core.wrapContent
import splitties.views.dsl.recyclerview.recyclerView
import splitties.views.gravityCenter
import splitties.views.setPaddingDp
import timber.log.Timber

class ClipboardUi(override val ctx: Context, private val theme: Theme, private val searchMode: Boolean = false,
                  private val palette: ClipboardColors = if (searchMode) ClipboardColors.panel(ctx) else ClipboardColors.keyboard(theme)) : Ui {

    val recyclerView = recyclerView {
        addItemDecoration(SpacesItemDecoration(dp(4)))
    }

    val enableUi = ClipboardInstructionUi.Enable(ctx, theme, palette)

    val emptyUi = ClipboardInstructionUi.Empty(ctx, theme, palette)

    private val noResults = textView {
        text = ctx.getString(R.string.clipboard_search_no_results)
        textSize = 14f
        gravity = gravityCenter
        setTextColor(palette.muted)
    }

    private val emptyFavorites = textView {
        setText(R.string.clipboard_empty_favorites)
        textSize = 14f
        gravity = gravityCenter
        setTextColor(palette.muted)
        setPaddingDp(16, 0, 16, 0)
    }

    private var isFavorites = false

    val viewAnimator = view(::ViewAnimator) {
        add(recyclerView, lParams(matchParent, matchParent))
        add(if (searchMode) noResults else emptyUi.root, lParams(matchParent, matchParent))
        add(enableUi.root, lParams(matchParent, matchParent))
        add(emptyFavorites, lParams(matchParent, matchParent))
    }

    private var selectedTab: Int? = null
    private var onTabSelected: (Int) -> Unit = {}

    private val categoryButtons = linkedMapOf(
        ClipboardFolder.HISTORY_ID to createTab(ClipboardFolder.HISTORY_ID, ctx.getString(R.string.clipboard_category_all)),
        ClipboardFolder.DEFAULT_ID to createTab(ClipboardFolder.DEFAULT_ID, ctx.getString(R.string.clipboard_category_favorites))
    )

    val addFolderButton = createCategoryButton("+").apply {
        contentDescription = ctx.getString(R.string.clipboard_new_folder)
        textSize = 18f
        minWidth = ctx.dp(if (searchMode) 48 else 32)
        if (this is Chip) isCheckable = false
        else setPaddingDp(8, 0, 8, 0)
    }

    private val categoryRow = horizontalLayout {
        gravity = Gravity.CENTER_VERTICAL
        setPaddingDp(if (searchMode) 4 else 8, if (searchMode) 4 else 8, if (searchMode) 4 else 8, 4)
        categoryButtons.values.forEach { addCategoryButton(it) }
        addCategoryButton(addFolderButton)
    }

    val categoryBar = categoryScroller(categoryRow)

    private val keyBorder by ThemeManager.prefs.keyBorder
    private val disableAnimation by AppPrefs.getInstance().advanced.disableAnimation

    override val root = coordinatorLayout {
        if (!keyBorder && !searchMode) {
            backgroundColor = palette.surface
        }
        add(verticalLayout {
            if (!searchMode) add(categoryBar, LinearLayout.LayoutParams(matchParent, LinearLayout.LayoutParams.WRAP_CONTENT))
            add(
                viewAnimator,
                LinearLayout.LayoutParams(matchParent, 0).apply { weight = 1f }
            )
        }, defaultLParams(matchParent, matchParent))
    }

    val deleteAllButton = ToolButton(ctx, R.drawable.ic_baseline_delete_sweep_24, theme).apply {
        contentDescription = ctx.getString(R.string.delete_all)
        setIconFromTheme(SLOT_DELETE, R.drawable.ic_baseline_delete_sweep_24)
    }

    val searchButton = ToolButton(ctx, R.drawable.ic_clipboard_history_search_24, theme).apply {
        contentDescription = ctx.getString(R.string.search)
        setIconFromTheme(SLOT_SEARCH, R.drawable.ic_clipboard_history_search_24)
    }

    val extension = horizontalLayout {
        add(deleteAllButton, lParams(dp(40), dp(40)))
        add(searchButton, lParams(dp(40), dp(40)))
    }

    private fun setDeleteButtonShown(enabled: Boolean) {
        deleteAllButton.visibility = if (enabled && !isFavorites) View.VISIBLE else View.INVISIBLE
        searchButton.visibility = if (enabled) View.VISIBLE else View.INVISIBLE
    }

    private fun createCategoryButton(label: CharSequence): TextView = if (searchMode) Chip(ctx).apply {
        id = View.generateViewId()
        text = label
        maxWidth = dp(160)
        ellipsize = TextUtils.TruncateAt.END
        textSize = 13f
        isCheckable = true
        isCheckedIconVisible = false
        setEnsureMinTouchTargetSize(true)
        chipMinHeight = dp(36).toFloat()
        chipStartPadding = dp(8).toFloat(); chipEndPadding = dp(8).toFloat()
        textStartPadding = dp(4).toFloat(); textEndPadding = dp(4).toFloat()
        chipStrokeWidth = dp(1).toFloat()
        chipStrokeColor = ColorStateList.valueOf(palette.outline)
        chipBackgroundColor = ColorStateList.valueOf(palette.category)
        rippleColor = ColorStateList.valueOf(palette.ripple)
        setTextColor(palette.text)
    } else textView {
        gravity = gravityCenter
        minWidth = dp(64)
        maxWidth = dp(160)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        text = label
        textSize = 13f
        setPaddingDp(12, 0, 12, 0)
        background = categoryBackground(selected = false)
        setTextColor(palette.text)
    }

    private fun categoryBackground(selected: Boolean) = RippleDrawable(
        ColorStateList.valueOf(palette.ripple),
        GradientDrawable().apply {
            cornerRadius = ctx.dp(15).toFloat()
            setColor(if (selected) palette.primary else palette.category)
        },
        GradientDrawable().apply {
            cornerRadius = ctx.dp(15).toFloat()
            setColor(Color.WHITE)
        }
    )

    private fun createTab(id: Int, name: String) = createCategoryButton(name).apply {
        tag = id
        setOnClickListener { onTabSelected(id) }
    }

    private fun LinearLayout.addCategoryButton(button: View, index: Int = childCount) {
        val height = if (searchMode) wrapContent else ctx.dp(30)
        val spacing = if (searchMode) 4 else 6
        addView(button, index, LinearLayout.LayoutParams(wrapContent, height).apply {
            if (index > 0) marginStart = ctx.dp(spacing)
        })
    }

    private fun categoryScroller(row: LinearLayout) = HorizontalScrollView(ctx).apply {
        isHorizontalScrollBarEnabled = false
        addView(row, FrameLayout.LayoutParams(wrapContent, wrapContent))
    }

    fun setOnCategorySelectedListener(listener: (Int) -> Unit) {
        onTabSelected = listener
    }

    fun setFavoriteFolders(folders: List<ClipboardFolder>, onLongClick: (View, ClipboardFolder) -> Unit) {
        val oldFolderIds = categoryButtons.keys.filter { it > 0 }
        oldFolderIds.forEach { id -> categoryButtons.remove(id)?.let(categoryRow::removeView) }
        folders.forEach { folder ->
            val tab = createTab(folder.id, folder.name).apply {
                setOnLongClickListener {
                    onLongClick(it, folder)
                    true
                }
            }
            categoryButtons[folder.id] = tab
            categoryRow.addCategoryButton(tab, index = categoryRow.childCount - 1)
        }
        setSelectedTab(selectedTab)
    }

    fun setSelectedTab(id: Int?) {
        selectedTab = id
        isFavorites = id != null && id != ClipboardFolder.HISTORY_ID
        categoryButtons.forEach { (buttonId, button) ->
            val selected = buttonId == id
            button.isSelected = selected
            if (button is Chip) {
                button.isChecked = selected
                button.chipBackgroundColor = ColorStateList.valueOf(if (selected) palette.primary else palette.category)
                button.chipStrokeWidth = if (selected) 0f else ctx.dp(1).toFloat()
                button.rippleColor = ColorStateList.valueOf(if (selected)
                    ColorUtils.setAlphaComponent(palette.onPrimary, 0x30) else palette.ripple)
            } else button.background = categoryBackground(selected)
            button.setTextColor(if (selected) palette.onPrimary else palette.text)
            if (selected) button.doOnLayout {
                if (button.isSelected) button.requestRectangleOnScreen(Rect(0, 0, button.width, button.height), true)
            }
        }
        if (!searchMode && (viewAnimator.displayedChild == 1 || viewAnimator.displayedChild == 3)) {
            viewAnimator.displayedChild = if (isFavorites) 3 else 1
        }
        setDeleteButtonShown(viewAnimator.displayedChild == 0)
    }

    fun switchUiByState(state: ClipboardStateMachine.State) {
        Timber.d("Switch clipboard to $state")
        if (!disableAnimation)
            TransitionManager.beginDelayedTransition(root, Fade().apply { duration = 100L })
        when (state) {
            ClipboardStateMachine.State.Normal -> {
                viewAnimator.displayedChild = 0
                setDeleteButtonShown(true)
            }

            ClipboardStateMachine.State.AddMore -> {
                viewAnimator.displayedChild = if (isFavorites && !searchMode) 3 else 1
                setDeleteButtonShown(false)
            }

            ClipboardStateMachine.State.EnableListening -> {
                viewAnimator.displayedChild = 2
                setDeleteButtonShown(false)
            }
        }
    }

    companion object {
        /** 图标主题槽位：剪贴板标题栏的清空按钮。 */
        const val SLOT_DELETE = "system.clipboard_delete"

        /** 图标主题槽位：剪贴板标题栏的搜索按钮。 */
        const val SLOT_SEARCH = "system.clipboard_search"
    }
}
