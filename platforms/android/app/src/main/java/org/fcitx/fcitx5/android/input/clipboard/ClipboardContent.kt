/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.clipboard

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import androidx.core.content.edit
import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.annotation.Keep
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.LoadState
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.google.android.material.snackbar.BaseTransientBottomBar.BaseCallback
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.snackbar.SnackbarContentLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.clipboardsync.MainService
import org.fcitx.fcitx5.android.data.clipboard.ClipboardCategory
import org.fcitx.fcitx5.android.data.clipboard.ClipboardManager
import org.fcitx.fcitx5.android.data.clipboard.db.ClipboardEntry
import org.fcitx.fcitx5.android.data.clipboard.db.ClipboardFolder
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import org.fcitx.fcitx5.android.input.clipboard.ClipboardStateMachine.BooleanKey.ClipboardDbEmpty
import org.fcitx.fcitx5.android.input.clipboard.ClipboardStateMachine.BooleanKey.ClipboardListeningEnabled
import org.fcitx.fcitx5.android.input.clipboard.ClipboardStateMachine.State.AddMore
import org.fcitx.fcitx5.android.input.clipboard.ClipboardStateMachine.State.EnableListening
import org.fcitx.fcitx5.android.input.clipboard.ClipboardStateMachine.State.Normal
import org.fcitx.fcitx5.android.input.clipboard.ClipboardStateMachine.TransitionEvent.ClipboardDbUpdated
import org.fcitx.fcitx5.android.input.clipboard.ClipboardStateMachine.TransitionEvent.ClipboardListeningUpdated
import org.fcitx.fcitx5.android.utils.AppUtil
import org.fcitx.fcitx5.android.utils.EventStateMachine
import org.fcitx.fcitx5.android.utils.item
import org.fcitx.fcitx5.android.utils.styledColorOrDefault
import org.fcitx.fcitx5.android.utils.toast
import splitties.dimensions.dp
import splitties.resources.styledColor
import splitties.views.dsl.core.withTheme

/** Shared cards, paging and entry actions for the keyboard page and attached search panel. */
internal class ClipboardContent(
    private val context: Context,
    private val theme: Theme,
    private val service: FcitxInputMethodService,
    private val returnToKeyboard: () -> Unit,
    private val splitText: (String) -> Unit,
    initialCategory: ClipboardCategory? = null,
    private val searchMode: Boolean = false,
    private val pasteEntry: ((ClipboardEntry) -> Unit)? = null,
    private val onLoadError: (Throwable?) -> Unit = {},
    private val restoreCategory: (ClipboardCategory) -> Unit = {},
) {
    companion object {
        private const val LAST_OPENED_CATEGORY_KEY = "clipboard_last_opened_category"
        private const val LAST_OPENED_FOLDER_KEY = "clipboard_last_opened_favorite_folder"

        internal fun categoryPreferences() = PreferenceManager.getDefaultSharedPreferences(
            FcitxApplication.getInstance().directBootAwareContext)
    }

    private val snackbarCtx by lazy {
        context.withTheme(if (searchMode) R.style.ThemeOverlay_FcitxSettings_Snackbar else R.style.InputViewSnackbarTheme)
    }
    private val colors = if (searchMode) ClipboardColors.panel(context) else ClipboardColors.keyboard(theme)
    private var snackbarInstance: Snackbar? = null
    private var attached = false

    private lateinit var stateMachine: EventStateMachine<ClipboardStateMachine.State, ClipboardStateMachine.TransitionEvent, ClipboardStateMachine.BooleanKey>

    @Keep
    private val clipboardEnabledListener = ManagedPreference.OnChangeListener<Boolean> { _, it ->
        stateMachine.push(
            ClipboardListeningUpdated, ClipboardListeningEnabled to canBrowse(it)
        )
    }

    private val prefs = AppPrefs.getInstance().clipboard
    private val sharedPreferences by lazy {
        categoryPreferences()
    }

    private val clipboardEnabledPref = prefs.clipboardListening
    private val clipboardReturnAfterPaste by prefs.clipboardReturnAfterPaste
    private val clipboardMaskSensitive by prefs.clipboardMaskSensitive

    private val clipboardEntryRadius by ThemeManager.prefs.clipboardEntryRadius

    private var currentCategory = resolveInitialCategory(initialCategory)
    private var currentFolderId = sharedPreferences
        .getInt(LAST_OPENED_FOLDER_KEY, ClipboardFolder.DEFAULT_ID)
        .takeIf { it > 0 } ?: ClipboardFolder.DEFAULT_ID
    private var namedFolders = emptyList<ClipboardFolder>()
    private data class Filter(val category: ClipboardCategory, val query: String, val folderId: Int)
    private val filter = MutableStateFlow(Filter(currentCategory, "", currentFolderId))
    private val scope = CoroutineScope(service.lifecycleScope.coroutineContext +
        SupervisorJob(service.lifecycleScope.coroutineContext[Job]))

    private fun resolveInitialCategory(category: ClipboardCategory?): ClipboardCategory {
        category?.let { return it }
        val saved = sharedPreferences.getString(LAST_OPENED_CATEGORY_KEY, null)
        return if (saved == ClipboardCategory.Favorites.name) ClipboardCategory.Favorites else ClipboardCategory.All
    }

    private fun canBrowse(listening: Boolean = clipboardEnabledPref.getValue()) =
        searchMode || currentCategory == ClipboardCategory.Favorites || listening

    private fun favoriteDestinations() =
        listOf(ClipboardFolder(ClipboardFolder.DEFAULT_ID, context.getString(R.string.clipboard_category_favorites))) + namedFolders

    internal val adapter: ClipboardAdapter by lazy {
        object : ClipboardAdapter(
            theme,
            context.dp(clipboardEntryRadius.toFloat()),
            clipboardMaskSensitive,
            colors
        ) {
            override fun onSetPinned(entry: ClipboardEntry, pinned: Boolean) {
                service.lifecycleScope.launch { ClipboardManager.setPinned(entry, pinned) }
            }

            override fun favoriteFolders() = favoriteDestinations()

            override fun onMoveToFolder(entry: ClipboardEntry, destinationId: Int) {
                if (!attached) return
                service.lifecycleScope.launch {
                    try {
                        ClipboardManager.moveToFavoriteFolder(entry, destinationId)
                        service.toast(R.string.clipboard_saved_to_folder)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        service.toast(R.string.save_failed)
                    }
                }
            }

            override fun onEdit(id: Int) {
                returnToKeyboard()
                ClipboardEditor.open(service, id)
            }

            override fun onOpenFile(entry: ClipboardEntry) {
                val uri = runCatching { Uri.parse(entry.text) }.getOrNull() ?: return
                val mimeType = runCatching { context.contentResolver.getType(uri) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: entry.type.takeIf {
                        it.isNotBlank() && it != ClipDescription.MIMETYPE_TEXT_URILIST
                    }
                    ?: "*/*"
                val target = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(target, null).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching {
                    service.startActivity(chooser)
                }.onFailure {
                    Toast.makeText(
                        context,
                        it.message ?: context.getString(R.string.unknown_error),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            override fun onShare(entry: ClipboardEntry) {
                val target = if (entry.isUriEntry()) {
                    val uri = Uri.parse(entry.text)
                    val mimeType = runCatching { context.contentResolver.getType(uri) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: entry.type.takeIf {
                            it.isNotBlank() && it != ClipDescription.MIMETYPE_TEXT_URILIST
                        }
                        ?: "*/*"
                    Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        clipData = ClipData.newUri(context.contentResolver, "clipboard", uri)
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, entry.text)
                    }
                }
                val chooser = Intent.createChooser(target, null).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                service.startActivity(chooser)
            }

            override fun shouldShowUpload(entry: ClipboardEntry): Boolean {
                return entry.text.isNotBlank() &&
                    (entry.isFavorite() || (entry.source == ClipboardEntry.SOURCE_LOCAL && !entry.isUriEntry()))
            }

            override fun onUpload(entry: ClipboardEntry) {
                MainService.submitCapturedClipboard(context, entry.text, "manual-upload")
            }

            override fun onSplitText(text: String) {
                splitText(text)
            }

            override fun onSearch(query: String) {
                val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                    putExtra(SearchManager.QUERY, query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching {
                    service.startActivity(webSearchIntent)
                }
            }

            override fun onDial(number: String) {
                val intent = Intent(Intent.ACTION_DIAL).apply {
                    data = Uri.fromParts("tel", number, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching {
                    service.startActivity(intent)
                }
            }

            override fun onOpenLink(uri: android.net.Uri) {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching {
                    service.startActivity(intent)
                }
            }

            override fun onViewImage(uri: Uri) {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    service.startActivity(intent)
                }
            }

            override fun onDelete(entry: ClipboardEntry) {
                deleteEntry(entry)
            }

            override fun onPaste(entry: ClipboardEntry) {
                pasteEntry?.let { it(entry); return }
                service.lifecycleScope.launch {
                    // suspend: staging the file runs on IO now (see commitClipboardEntry).
                    service.commitClipboardEntry(entry.text)
                    ClipboardManager.markUsed(entry.id)
                }
                if (clipboardReturnAfterPaste) returnToKeyboard()
            }
        }
    }

    private fun entriesPager(filter: Filter) = Pager(
        PagingConfig(
            pageSize = 16,
            enablePlaceholders = false
        )
    ) {
        ClipboardManager.entries(filter.category, filter.query, filter.folderId)
    }

    private fun submitCategory(category: ClipboardCategory) {
        currentCategory = category
        // The media shortcut can still open a filtered view without persisting a hidden tab.
        if (category == ClipboardCategory.All || category == ClipboardCategory.Favorites) {
            sharedPreferences.edit { putString(LAST_OPENED_CATEGORY_KEY, category.name) }
        }
        ui.setSelectedTab(selectedTabId())
        stateMachine.push(ClipboardListeningUpdated, ClipboardListeningEnabled to canBrowse())
        filter.value = filter.value.copy(category = category, folderId = currentFolderId)
    }

    private fun saveSelectedFolder(id: Int) {
        currentFolderId = id
        sharedPreferences.edit { putInt(LAST_OPENED_FOLDER_KEY, id) }
    }

    private fun selectTab(id: Int) {
        if (id == ClipboardFolder.HISTORY_ID) {
            submitCategory(ClipboardCategory.All)
        } else {
            saveSelectedFolder(id)
            submitCategory(ClipboardCategory.Favorites)
        }
    }

    private fun selectedTabId(): Int? = when (currentCategory) {
        ClipboardCategory.All -> ClipboardFolder.HISTORY_ID
        ClipboardCategory.Favorites -> currentFolderId
        else -> null
    }

    fun setQuery(query: String) {
        filter.value = filter.value.copy(query = query)
    }

    val ui by lazy {
        ClipboardUi(context, theme, searchMode, colors).apply {
            recyclerView.apply {
                layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
                itemAnimator = null
                adapter = this@ClipboardContent.adapter
            }
            setSelectedTab(selectedTabId())
            setOnCategorySelectedListener(::selectTab)
            ItemTouchHelper(object : ItemTouchHelper.Callback() {
                override fun getMovementFlags(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder
                ): Int {
                    return makeMovementFlags(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT)
                }

                override fun onMove(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                    target: RecyclerView.ViewHolder
                ): Boolean {
                    return false
                }

                override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                    val entry = adapter.getEntryAt(viewHolder.bindingAdapterPosition) ?: return
                    deleteEntry(entry)
                }
            }).attachToRecyclerView(recyclerView)
            enableUi.enableButton.setOnClickListener {
                clipboardEnabledPref.setValue(true)
            }
            addFolderButton.setOnClickListener { editFolder(null) }
            deleteAllButton.setOnClickListener {
                val category = currentCategory
                service.lifecycleScope.launch {
                    val skipPinned = ClipboardManager.haveUnpinned(category)
                    if (category == currentCategory && category != ClipboardCategory.Favorites) {
                        promptDeleteAll(category, skipPinned)
                    }
                }
            }
            searchButton.setOnClickListener {
                service.startClipboardSearch(currentCategory)
            }
        }
    }

    private var promptMenu: PopupMenu? = null

    private fun editFolder(folder: ClipboardFolder?) {
        val previousCategory = currentCategory
        returnToKeyboard()
        ClipboardFolderEditor.open(service, folder) { id ->
            if (id != null) sharedPreferences.edit { putInt(LAST_OPENED_FOLDER_KEY, id) }
            restoreCategory(if (id != null) ClipboardCategory.Favorites else previousCategory)
        }
    }

    private fun showFolderMenu(anchor: View, folder: ClipboardFolder) {
        promptMenu?.dismiss()
        promptMenu = PopupMenu(context, anchor).apply {
            menu.item(R.string.clipboard_rename_folder) { editFolder(folder) }
            menu.item(R.string.clipboard_delete_folder_keep_items) {
                service.lifecycleScope.launch { ClipboardManager.removeFolder(folder.id) }
            }
            setOnDismissListener { if (it === promptMenu) promptMenu = null }
            show()
        }
    }

    private fun promptDeleteAll(category: ClipboardCategory, skipPinned: Boolean) {
        promptMenu?.dismiss()
        promptMenu = PopupMenu(context, ui.deleteAllButton).apply {
            menu.add(buildSpannedString {
                bold {
                    color(context.styledColorOrDefault(android.R.attr.colorAccent, theme.genericActiveForegroundColor)) {
                        append(context.getString(if (skipPinned) R.string.delete_all_except_pinned else R.string.delete_all_pinned_items))
                    }
                }
            }).isEnabled = false
            menu.add(android.R.string.cancel)
            menu.item(android.R.string.ok) {
                service.lifecycleScope.launch {
                    showUndoSnackbar(
                        ClipboardManager.deleteHistory(category, skipPinned),
                        deleteSource = category == ClipboardCategory.Media || category == ClipboardCategory.Remote
                    )
                }
            }
            setOnDismissListener {
                if (it === promptMenu) promptMenu = null
            }
            show()
        }
    }

    private data class PendingDeletion(val entry: ClipboardEntry, val deleteSource: Boolean)
    private val pendingDeletedEntries = linkedMapOf<Int, PendingDeletion>()

    private suspend fun finalizeDeletion(deleted: List<PendingDeletion>) {
        val remoteContents = deleted.mapNotNull { ClipboardManager.remoteSuppressionContent(it.entry) }.distinct()
        if (remoteContents.isNotEmpty()) MainService.suppressRemoteClipboardContents(context, remoteContents)
        ClipboardManager.deleteClipboardSourceFiles(deleted.mapNotNull {
            if (it.deleteSource) ClipboardManager.mediaDeletionTarget(it.entry) else null
        })
        ClipboardManager.finalizeDeletion(deleted.map { it.entry.id })
    }

    private fun deleteEntry(entry: ClipboardEntry) {
        service.lifecycleScope.launch {
            val deleted = ClipboardManager.delete(entry.id, expectedFolderId = entry.folderId) ?: return@launch
            showUndoSnackbar(listOf(deleted))
        }
    }

    @SuppressLint("RestrictedApi")
    private suspend fun showUndoSnackbar(entries: List<ClipboardEntry>, deleteSource: Boolean = true) {
        if (entries.isEmpty()) return
        val deletedEntries = entries.map { PendingDeletion(it, deleteSource) }
        if (!attached) {
            finalizeDeletion(deletedEntries)
            return
        }
        deletedEntries.forEach { pendingDeletedEntries[it.entry.id] = it }
        val str = context.resources.getString(R.string.num_items_deleted, pendingDeletedEntries.size)
        snackbarInstance = Snackbar.make(snackbarCtx, ui.root, str, Snackbar.LENGTH_LONG)
            .setBackgroundTint(colors.snackbar)
            .setTextColor(colors.onSnackbar)
            .setActionTextColor(colors.snackbarAction)
            .setAction(R.string.undo) {
                val ids = pendingDeletedEntries.keys.toList()
                pendingDeletedEntries.clear()
                service.lifecycleScope.launch { ClipboardManager.undoDelete(ids) }
            }
            .addCallback(object : Snackbar.Callback() {
                override fun onDismissed(transientBottomBar: Snackbar, event: Int) {
                    if (snackbarInstance !== transientBottomBar) return
                    snackbarInstance = null
                    if (event == BaseCallback.DISMISS_EVENT_ACTION || event == BaseCallback.DISMISS_EVENT_CONSECUTIVE) return
                    val deleted = pendingDeletedEntries.values.toList()
                    pendingDeletedEntries.clear()
                    service.lifecycleScope.launch { finalizeDeletion(deleted) }
                }
            }).apply {
                val hMargin = snackbarCtx.dp(24)
                val vMargin = snackbarCtx.dp(16)
                view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    leftMargin = hMargin
                    rightMargin = hMargin
                    bottomMargin = vMargin
                }
                ((view as FrameLayout).getChildAt(0) as SnackbarContentLayout).apply {
                    messageView.letterSpacing = 0f
                    actionView.letterSpacing = 0f
                }
                show()
            }
    }

    fun onAttached() {
        attached = true
        val isEmpty = ClipboardManager.itemCount == 0
        val isListening = canBrowse()
        val initialState = when {
            !isListening -> EnableListening
            isEmpty -> AddMore
            else -> Normal
        }
        stateMachine = ClipboardStateMachine.new(initialState, isEmpty, isListening) {
            ui.switchUiByState(it)
        }
        // manually switch to initial ui
        ui.switchUiByState(initialState)
        adapter.addLoadStateListener {
            onLoadError((it.refresh as? LoadState.Error)?.error)
            if (it.refresh is LoadState.NotLoading) {
                val empty = it.append.endOfPaginationReached && adapter.itemCount < 1
                stateMachine.push(ClipboardDbUpdated, ClipboardDbEmpty to empty)
            }
        }
        submitCategory(currentCategory)
        scope.launch {
            ClipboardManager.favoriteFolders().collectLatest { folders ->
                namedFolders = folders
                ui.setFavoriteFolders(folders, ::showFolderMenu)
                if (currentFolderId != ClipboardFolder.DEFAULT_ID && folders.none { it.id == currentFolderId }) {
                    saveSelectedFolder(ClipboardFolder.DEFAULT_ID)
                    submitCategory(currentCategory)
                }
            }
        }
        scope.launch {
            filter.collectLatest { selection ->
                // The cancelled collector cannot publish an older query or category's page.
                if (selection.query.isNotEmpty()) delay(120)
                ui.recyclerView.scrollToPosition(0)
                entriesPager(selection).flow.collectLatest { adapter.submitData(it) }
            }
        }
        if (!searchMode) clipboardEnabledPref.registerOnChangeListener(clipboardEnabledListener)
    }

    fun onDetached() {
        attached = false
        if (!searchMode) clipboardEnabledPref.unregisterOnChangeListener(clipboardEnabledListener)
        adapter.onDetached()
        scope.cancel()
        promptMenu?.dismiss()
        snackbarInstance?.dismiss()
    }

}
