package com.nearserver.app.ui.files

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nearserver.app.core.files.FileRepository
import com.nearserver.app.core.files.StorageRoot
import com.nearserver.app.core.model.FileModel
import com.nearserver.app.core.model.MediaCategory
import com.nearserver.app.core.util.StoragePermission
import com.nearserver.app.server.ServerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class SortMode { NAME, DATE, SIZE }

data class FilesUiState(
    val hasPermission: Boolean = false,
    val roots: List<StorageRoot> = emptyList(),
    val currentPath: String? = null,          // non-null = inside a folder
    val currentCategory: MediaCategory? = null, // non-null = inside a category view
    val showingShared: Boolean = false,        // true = "Shared with clients" view
    val entries: List<FileModel> = emptyList(),
    val sharedPaths: Set<String> = emptySet(),
    val serverRunning: Boolean = false,
    val baseUrl: String? = null,
    val query: String = "",
    val sort: SortMode = SortMode.NAME,
    val sortAscending: Boolean = true,
    val loading: Boolean = false,
) {
    val inList: Boolean get() = currentPath != null || currentCategory != null || showingShared

    /** Entries after search filter + sort (folders always first). */
    val visibleEntries: List<FileModel>
        get() {
            val filtered = if (query.isBlank()) entries
            else entries.filter { it.name.contains(query, ignoreCase = true) }
            val dirs = filtered.filter { it.isDirectory }.sortedBy { it.name.lowercase() }
            val files = filtered.filter { !it.isDirectory }
            val sorted = when (sort) {
                SortMode.NAME -> files.sortedBy { it.name.lowercase() }
                SortMode.DATE -> files.sortedBy { it.lastModified }
                SortMode.SIZE -> files.sortedBy { it.sizeBytes }
            }
            val ordered = if (sortAscending) sorted else sorted.asReversed()
            return dirs + ordered
        }
}

class FilesViewModel(app: Application) : AndroidViewModel(app) {

    private val _ui = MutableStateFlow(FilesUiState())
    val ui: StateFlow<FilesUiState> = _ui.asStateFlow()

    init {
        refreshPermission()
        viewModelScope.launch {
            ServerManager.state.collect { s ->
                _ui.update { it.copy(serverRunning = s.isRunning, baseUrl = s.baseUrl) }
            }
        }
    }

    fun refreshPermission() {
        val granted = StoragePermission.hasAccess(getApplication())
        _ui.update { it.copy(hasPermission = granted) }
        if (granted) {
            if (_ui.value.roots.isEmpty()) {
                _ui.update { it.copy(roots = FileRepository.roots(getApplication())) }
            }
            refreshShared()
        }
    }

    fun openRoot(path: String) = loadDir(path)

    fun open(model: FileModel) {
        if (model.isDirectory) loadDir(model.path)
    }

    /** Virtual folder listing every file currently shared with clients. */
    fun openShared() {
        val items = ServerManager.registry.all().map { FileModel.from(it.file) }
        _ui.update {
            it.copy(
                showingShared = true,
                currentPath = null,
                currentCategory = null,
                query = "",
                entries = items,
                sharedPaths = ServerManager.registry.sharedPaths(),
                loading = false,
            )
        }
    }

    fun openCategory(category: MediaCategory) {
        _ui.update { it.copy(currentCategory = category, currentPath = null, showingShared = false, query = "", entries = emptyList(), loading = true) }
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) { FileRepository.queryCategory(getApplication(), category) }
            _ui.update {
                // Ignore if the user navigated away while loading.
                if (it.currentCategory != category) it
                else it.copy(entries = items, sharedPaths = ServerManager.registry.sharedPaths(), loading = false)
            }
        }
    }

    fun goUp() {
        val st = _ui.value
        when {
            st.showingShared ->
                _ui.update { it.copy(showingShared = false, entries = emptyList(), query = "") }
            st.currentCategory != null ->
                _ui.update { it.copy(currentCategory = null, entries = emptyList(), query = "") }
            st.currentPath != null && st.roots.any { it.path == st.currentPath } ->
                _ui.update { it.copy(currentPath = null, entries = emptyList(), query = "") }
            st.currentPath != null -> {
                val parent = File(st.currentPath).parentFile
                if (parent != null && FileRepository.canList(parent.absolutePath)) {
                    loadDir(parent.absolutePath)
                } else {
                    _ui.update { it.copy(currentPath = null, entries = emptyList(), query = "") }
                }
            }
        }
    }

    fun setQuery(q: String) = _ui.update { it.copy(query = q) }

    fun setSort(mode: SortMode) = _ui.update { st ->
        if (st.sort == mode) st.copy(sortAscending = !st.sortAscending)
        else st.copy(sort = mode, sortAscending = true)
    }

    fun toggleShare(model: FileModel) {
        if (model.isDirectory) return
        val reg = ServerManager.registry
        val existing = reg.itemForPath(model.path)
        if (existing != null) reg.remove(existing.token) else reg.share(File(model.path))
        ServerManager.onRegistryChanged()
        refreshShared()
        // In the "Shared" view, drop files that are no longer shared.
        if (_ui.value.showingShared) {
            _ui.update { it.copy(entries = reg.all().map { item -> FileModel.from(item.file) }) }
        }
    }

    /** Share, or un-share, every file in the current view (all types, not just media). */
    fun toggleShareAllHere() {
        val files = _ui.value.entries.filter { !it.isDirectory }
        if (files.isEmpty()) return
        val reg = ServerManager.registry
        val shared = reg.sharedPaths()
        val allShared = files.all { it.path in shared }
        if (allShared) {
            files.forEach { f -> reg.itemForPath(f.path)?.let { reg.remove(it.token) } }
        } else {
            files.forEach { reg.share(File(it.path)) }
        }
        ServerManager.onRegistryChanged()
        refreshShared()
        if (_ui.value.showingShared) {
            _ui.update { it.copy(entries = reg.all().map { item -> FileModel.from(item.file) }) }
        }
    }

    fun allFilesSharedHere(): Boolean {
        val files = _ui.value.entries.filter { !it.isDirectory }
        if (files.isEmpty()) return false
        val shared = _ui.value.sharedPaths
        return files.all { it.path in shared }
    }

    fun linkFor(model: FileModel): String? {
        val base = _ui.value.baseUrl ?: return null
        val item = ServerManager.registry.itemForPath(model.path) ?: return null
        val suffix = if (model.category in MEDIA_CATEGORIES) "/player?t=${item.token}" else "/stream/${item.token}"
        return base + suffix
    }

    private fun loadDir(path: String) {
        _ui.update {
            it.copy(
                currentPath = path,
                currentCategory = null,
                showingShared = false,
                query = "",
                entries = FileRepository.list(File(path)),
                sharedPaths = ServerManager.registry.sharedPaths(),
                loading = false,
            )
        }
    }

    private fun refreshShared() {
        _ui.update { it.copy(sharedPaths = ServerManager.registry.sharedPaths()) }
    }

    companion object {
        private val MEDIA_CATEGORIES = setOf(MediaCategory.VIDEO, MediaCategory.AUDIO, MediaCategory.IMAGE)
    }
}
