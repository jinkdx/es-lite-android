package com.eslite.android.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eslite.android.data.FileItem
import com.eslite.android.data.FileRepository
import com.eslite.android.data.OpResult
import com.eslite.android.data.SortBy
import com.eslite.android.data.ViewMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 剪贴板操作类型 */
enum class ClipMode { COPY, MOVE }

/** 剪贴板：待粘贴的路径集合 */
data class Clipboard(val paths: List<String>, val mode: ClipMode)

/** 一次性提示消息 */
data class UiMessage(val text: String, val isError: Boolean = false, val id: Long = System.currentTimeMillis())

/** 确认对话框类型 */
sealed class ConfirmDialog {
    data class Delete(val paths: List<String>) : ConfirmDialog()
    data class Rename(val path: String, val currentName: String) : ConfirmDialog()
    data object NewFolder : ConfirmDialog()
    data object NewFile : ConfirmDialog()
}

data class FileBrowserUiState(
    val currentPath: String = "",
    val items: List<FileItem> = emptyList(),
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val viewMode: ViewMode = ViewMode.LIST,
    val isLoading: Boolean = false,
    val error: String? = null,
    // v0.3.0 新增
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
    val clipboard: Clipboard? = null,
    val isSearching: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<FileItem> = emptyList(),
    val confirmDialog: ConfirmDialog? = null,
    val message: UiMessage? = null,
)

class FileBrowserViewModel : ViewModel() {
    private val repo = FileRepository()

    private val _uiState = MutableStateFlow(FileBrowserUiState())
    val uiState: StateFlow<FileBrowserUiState> = _uiState.asStateFlow()

    init {
        navigate(repo.defaultPath())
    }

    // ------------------------------------------------------------------
    // 导航与浏览（沿用 v0.2.0）
    // ------------------------------------------------------------------

    fun navigate(path: String) {
        _uiState.value = _uiState.value.copy(
            currentPath = path,
            error = null,
            selectionMode = false,
            selected = emptySet(),
            isSearching = false,
            searchQuery = "",
            searchResults = emptyList(),
        )
        load()
    }

    fun navigateUp() {
        val state = _uiState.value
        repo.parentOf(state.currentPath)?.let { navigate(it) }
    }

    fun navigateRoot() = navigate(repo.defaultPath())

    fun canGoUp(): Boolean = repo.parentOf(_uiState.value.currentPath) != null

    fun setSortBy(sortBy: SortBy) {
        _uiState.value = _uiState.value.copy(sortBy = sortBy)
        if (_uiState.value.isSearching) performSearch(_uiState.value.searchQuery) else load()
    }

    fun toggleSortDirection() {
        _uiState.value = _uiState.value.copy(ascending = !_uiState.value.ascending)
        if (_uiState.value.isSearching) performSearch(_uiState.value.searchQuery) else load()
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.value = _uiState.value.copy(viewMode = mode)
    }

    fun refresh() = load()

    private fun load() {
        viewModelScope.launch {
            val state = _uiState.value
            _uiState.value = state.copy(isLoading = true, error = null)
            val result = withContext(Dispatchers.IO) {
                runCatching { repo.list(state.currentPath, state.sortBy, state.ascending) }
            }
            result.onSuccess { list ->
                _uiState.value = _uiState.value.copy(items = list, isLoading = false)
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(
                    items = emptyList(),
                    isLoading = false,
                    error = e.message ?: "读取目录失败",
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // 多选
    // ------------------------------------------------------------------

    fun enterSelection(path: String) {
        _uiState.value = _uiState.value.copy(selectionMode = true, selected = setOf(path))
    }

    fun toggleSelection(path: String) {
        val s = _uiState.value
        if (!s.selectionMode) return
        val next = if (path in s.selected) s.selected - path else s.selected + path
        _uiState.value = s.copy(selected = next)
    }

    fun clearSelection() {
        _uiState.value = _uiState.value.copy(selectionMode = false, selected = emptySet())
    }

    fun selectAll() {
        val s = _uiState.value
        val paths = (if (s.isSearching) s.searchResults else s.items).map { it.path }.toSet()
        _uiState.value = s.copy(selected = paths)
    }

    /** 单击行为：选择模式下切换选中，否则打开 */
    fun onItemClick(item: FileItem) {
        if (_uiState.value.selectionMode) {
            toggleSelection(item.path)
        } else if (item.isDirectory) {
            navigate(item.path)
        } else {
            notify("暂不支持预览该文件", isError = false)
        }
    }

    // ------------------------------------------------------------------
    // 剪贴板：复制 / 剪切 / 粘贴
    // ------------------------------------------------------------------

    fun copySelection() = setClipboard(ClipMode.COPY)

    fun moveSelection() = setClipboard(ClipMode.MOVE)

    private fun setClipboard(mode: ClipMode) {
        val s = _uiState.value
        if (s.selected.isEmpty()) return
        _uiState.value = s.copy(
            clipboard = Clipboard(s.selected.toList(), mode),
            selectionMode = false,
            selected = emptySet(),
        )
        notify("已${if (mode == ClipMode.COPY) "复制" else "剪切"} ${s.selected.size} 项，请到目标目录粘贴")
    }

    fun clearClipboard() {
        _uiState.value = _uiState.value.copy(clipboard = null)
        notify("已取消粘贴")
    }

    fun paste() {
        val s = _uiState.value
        val clip = s.clipboard ?: return
        val dest = s.currentPath
        val mode = clip.mode
        val count = clip.paths.size
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = withContext(Dispatchers.IO) {
                repo.copyAll(clip.paths, dest, move = mode == ClipMode.MOVE)
            }
            when (result) {
                is OpResult.Success -> {
                    val action = if (mode == ClipMode.COPY) "复制" else "移动"
                    notify("${action}完成：${result.data}/$count 项成功")
                    if (mode == ClipMode.MOVE) _uiState.value = _uiState.value.copy(clipboard = null)
                    load()
                }
                is OpResult.Failure -> {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    notify(result.message, isError = true)
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 对话框：新建 / 重命名 / 删除
    // ------------------------------------------------------------------

    fun showNewFolderDialog() {
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.NewFolder)
    }

    fun showNewFileDialog() {
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.NewFile)
    }

    fun showRenameDialog(path: String, currentName: String) {
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.Rename(path, currentName))
    }

    fun showDeleteDialog() {
        val paths = _uiState.value.selected.toList()
        if (paths.isEmpty()) return
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.Delete(paths))
    }

    fun dismissDialog() {
        _uiState.value = _uiState.value.copy(confirmDialog = null)
    }

    fun createFolder(name: String) = create(name, isFolder = true)

    fun createFile(name: String) = create(name, isFolder = false)

    private fun create(name: String, isFolder: Boolean) {
        val parent = _uiState.value.currentPath
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                if (isFolder) repo.mkdir(parent, name) else repo.createFile(parent, name)
            }
            dismissDialog()
            when (result) {
                is OpResult.Success -> { notify("已创建 $name"); load() }
                is OpResult.Failure -> notify(result.message, isError = true)
            }
        }
    }

    fun rename(path: String, newName: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.rename(path, newName) }
            dismissDialog()
            when (result) {
                is OpResult.Success -> { notify("已重命名为 $newName"); clearSelection(); load() }
                is OpResult.Failure -> notify(result.message, isError = true)
            }
        }
    }

    fun delete(paths: List<String>) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = withContext(Dispatchers.IO) { repo.deleteAll(paths) }
            _uiState.value = _uiState.value.copy(confirmDialog = null, selectionMode = false, selected = emptySet())
            when (result) {
                is OpResult.Success -> { notify("已删除 ${result.data}/${paths.size} 项"); load() }
                is OpResult.Failure -> {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    notify(result.message, isError = true)
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 搜索
    // ------------------------------------------------------------------

    fun startSearch() {
        _uiState.value = _uiState.value.copy(isSearching = true, selectionMode = false, selected = emptySet())
    }

    fun performSearch(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        if (query.isBlank()) {
            _uiState.value = _uiState.value.copy(searchResults = emptyList())
            return
        }
        val path = _uiState.value.currentPath
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = withContext(Dispatchers.IO) { repo.search(query, path) }
            when (result) {
                is OpResult.Success -> _uiState.value = _uiState.value.copy(
                    searchResults = result.data, isLoading = false,
                )
                is OpResult.Failure -> {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    notify(result.message, isError = true)
                }
            }
        }
    }

    fun stopSearch() {
        _uiState.value = _uiState.value.copy(
            isSearching = false, searchQuery = "", searchResults = emptyList(),
        )
    }

    // ------------------------------------------------------------------
    // 消息
    // ------------------------------------------------------------------

    fun notify(text: String, isError: Boolean = false) {
        _uiState.value = _uiState.value.copy(message = UiMessage(text, isError))
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }
}
