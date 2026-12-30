package com.eslite.android.ui.browser

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eslite.android.data.FileCategory
import com.eslite.android.data.FileDetails
import com.eslite.android.data.FileItem
import com.eslite.android.data.FileRepository
import com.eslite.android.data.FileSorter
import com.eslite.android.data.JunkScanResult
import com.eslite.android.data.OpResult
import com.eslite.android.data.SortBy
import com.eslite.android.data.ZipEntryInfo
import com.eslite.android.data.ViewMode
import com.eslite.android.data.isTextTooLarge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    data object CleanJunk : ConfirmDialog()
    data object Exit : ConfirmDialog()
    /** 压缩：把选中的 paths 打包，zipName 为输入的压缩包名 */
    data class Compress(val paths: List<String>, val zipName: String) : ConfirmDialog()
    /** 解压：把 zipPath 解压到当前目录 */
    data class Extract(val zipPath: String) : ConfirmDialog()
}

/** 压缩包预览状态 */
data class ArchiveState(
    val zipPath: String,
    val entries: List<ZipEntryInfo> = emptyList(),
    val isLoading: Boolean = true,
)

/** 收藏项 */
data class Favorite(val path: String, val name: String, val isDirectory: Boolean)

/** 垃圾清理状态 */
data class JunkState(
    val scanning: Boolean = false,
    val result: JunkScanResult? = null,
    val selected: Set<String> = emptySet(),
)

/** 文本编辑器状态 */
data class EditorState(
    val path: String,
    val content: String,
    val original: String,
    val isLoading: Boolean = false,
) {
    val isDirty: Boolean get() = content != original
}

data class FileBrowserUiState(
    val currentPath: String = "",
    val items: List<FileItem> = emptyList(),
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val foldersFirst: Boolean = true,
    val viewMode: ViewMode = ViewMode.LIST,
    val isLoading: Boolean = false,
    val error: String? = null,
    // 选择 / 剪贴板
    val selectionMode: Boolean = false,
    val selected: Set<String> = emptySet(),
    val clipboard: Clipboard? = null,
    // 快传专用选文件模式：单击即选中（文本文件不打开），可跨目录累积，顶部有确定/取消
    val pickMode: Boolean = false,
    // 搜索 / 分类
    val isSearching: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<FileItem> = emptyList(),
    val categoryMode: FileCategory? = null,
    // 隐藏文件
    val showHidden: Boolean = false,
    // 编辑器显示选项
    val showLineNumbers: Boolean = true,
    val wrapLines: Boolean = false,
    // 预览 / 编辑
    val previewPath: String? = null,
    // 当前预览所在目录的图片序列（用于左右滑动切换）
    val previewPaths: List<String> = emptyList(),
    val previewIndex: Int = -1,
    val editor: EditorState? = null,
    // 属性 / 收藏 / 垃圾清理
    val details: FileDetails? = null,
    val favorites: List<Favorite> = emptyList(),
    val showFavorites: Boolean = false,
    val junk: JunkState = JunkState(),
    // ZIP 压缩包
    val archive: ArchiveState? = null,
    // 对话框 / 消息
    val confirmDialog: ConfirmDialog? = null,
    val message: UiMessage? = null,
)

class FileBrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = FileRepository()
    private val prefs = application.getSharedPreferences("eslite_settings", Application.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(FileBrowserUiState())
    val uiState: StateFlow<FileBrowserUiState> = _uiState.asStateFlow()

    // 退出应用的一次性事件（Activity 侧消费并 finish）
    private val _exitEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val exitEvent: SharedFlow<Unit> = _exitEvent.asSharedFlow()

    // 返回到首页的一次性事件（文件页在根目录按返回键时发出）
    private val _navigateHomeEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val navigateHomeEvent: SharedFlow<Unit> = _navigateHomeEvent.asSharedFlow()

    // 快传选文件模式下确定/取消 → 返回快传页的一次性事件（携带已选路径，取消为空）
    private val _pickFinishEvent = MutableSharedFlow<List<String>>(extraBufferCapacity = 1)
    val pickFinishEvent: SharedFlow<List<String>> = _pickFinishEvent.asSharedFlow()

    init {
        val savedSort = runCatching {
            SortBy.valueOf(prefs.getString(KEY_SORT_BY, SortBy.NAME.name) ?: SortBy.NAME.name)
        }.getOrDefault(SortBy.NAME)
        _uiState.value = _uiState.value.copy(
            sortBy = savedSort,
            ascending = prefs.getBoolean(KEY_SORT_ASCENDING, true),
            foldersFirst = prefs.getBoolean(KEY_FOLDERS_FIRST, true),
            showHidden = prefs.getBoolean(KEY_SHOW_HIDDEN, false),
            showLineNumbers = prefs.getBoolean(KEY_SHOW_LINE_NUMBERS, true),
            wrapLines = prefs.getBoolean(KEY_WRAP_LINES, false),
            favorites = loadFavorites(),
        )
        navigate(repo.defaultPath())
    }

    companion object {
        private const val KEY_SORT_BY = "sort_by"
        private const val KEY_SORT_ASCENDING = "sort_ascending"
        private const val KEY_FOLDERS_FIRST = "folders_first"
        private const val KEY_SHOW_HIDDEN = "show_hidden"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_SHOW_LINE_NUMBERS = "show_line_numbers"
        private const val KEY_WRAP_LINES = "wrap_lines"
    }

    // ------------------------------------------------------------------
    // 收藏（SharedPreferences 持久化，分隔符 | 与 ;; 转义）
    // ------------------------------------------------------------------

    private fun loadFavorites(): List<Favorite> {
        val raw = prefs.getString(KEY_FAVORITES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(";;").mapNotNull { part ->
            val p = part.split("|", limit = 3)
            if (p.size == 3) Favorite(p[0], p[1], p[2] == "1") else null
        }
    }

    private fun saveFavorites(list: List<Favorite>) {
        val raw = list.joinToString(";;") { "${it.path}|${it.name}|${if (it.isDirectory) 1 else 0}" }
        prefs.edit().putString(KEY_FAVORITES, raw).apply()
    }

    fun isFavorite(path: String): Boolean = _uiState.value.favorites.any { it.path == path }

    fun toggleFavorite(item: FileItem) {
        val current = _uiState.value.favorites.toMutableList()
        val existing = current.find { it.path == item.path }
        if (existing != null) {
            current.remove(existing)
            notify("已取消收藏")
        } else {
            current += Favorite(item.path, item.name, item.isDirectory)
            notify("已收藏")
        }
        saveFavorites(current)
        _uiState.value = _uiState.value.copy(favorites = current)
    }

    fun toggleFavoriteByPath(path: String) {
        val item = _uiState.value.items.find { it.path == path } ?: return
        toggleFavorite(item)
    }

    fun toggleFavoritesView() {
        val next = !_uiState.value.showFavorites
        _uiState.value = _uiState.value.copy(
            showFavorites = next,
            isSearching = false,
            categoryMode = null,
            selectionMode = false,
            selected = emptySet(),
        )
    }

    fun closeFavoritesView() {
        _uiState.value = _uiState.value.copy(showFavorites = false)
    }

    // ------------------------------------------------------------------
    // 导航与浏览
    // ------------------------------------------------------------------

    fun navigate(path: String) {
        val s = _uiState.value
        _uiState.value = s.copy(
            currentPath = path,
            error = null,
            // 快传选文件模式下跨目录累积保留已选项
            selectionMode = s.pickMode,
            selected = if (s.pickMode) s.selected else emptySet(),
            isSearching = false,
            searchQuery = "",
            searchResults = emptyList(),
            categoryMode = null,
        )
        loadItems()
    }

    fun navigateUp() {
        val state = _uiState.value
        repo.parentOf(state.currentPath)?.let { navigate(it) }
    }

    fun navigateRoot() = navigate(repo.defaultPath())

    fun canGoUp(): Boolean = repo.parentOf(_uiState.value.currentPath) != null

    // ------------------------------------------------------------------
    // 系统返回键：按层级依次回退；仅当无层级可退（根目录）时才弹退出确认
    // ------------------------------------------------------------------

    /** 请求退出：弹出确认对话框（由 Activity 消费 exitEvent 后真正 finish） */
    fun requestExit() {
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.Exit)
    }

    fun confirmExit() {
        dismissDialog()
        _exitEvent.tryEmit(Unit)
    }

    /**
     * 处理系统返回键，逐层回退。
     * 子目录连续快速返回只做纯导航，不再按时间判定退出；
     * 只有已在存储根目录、无法再向上导航时，返回才弹出退出确认。
     */
    fun handleBack() {
        val s = _uiState.value
        when {
            s.confirmDialog != null -> dismissDialog()
            s.details != null -> closeDetails()
            s.previewPath != null -> closePreview()
            s.editor != null -> closeEditor()
            s.junk.scanning || s.junk.result != null -> closeJunk()
            s.archive != null -> closeArchive()
            s.pickMode -> cancelPickMode()
            s.selectionMode -> clearSelection()
            s.isSearching -> stopSearch()
            s.showFavorites -> closeFavoritesView()
            s.categoryMode != null -> exitCategory()
            canGoUp() -> navigateUp()
            else -> _navigateHomeEvent.tryEmit(Unit) // 根目录：回到首页（首页才是退出点）
        }
    }

    fun setSortBy(sortBy: SortBy) {
        prefs.edit().putString(KEY_SORT_BY, sortBy.name).apply()
        _uiState.value = _uiState.value.copy(sortBy = sortBy)
        reloadCurrentView()
    }

    fun toggleSortDirection() {
        val next = !_uiState.value.ascending
        prefs.edit().putBoolean(KEY_SORT_ASCENDING, next).apply()
        _uiState.value = _uiState.value.copy(ascending = next)
        reloadCurrentView()
    }

    fun toggleFoldersFirst() {
        val next = !_uiState.value.foldersFirst
        prefs.edit().putBoolean(KEY_FOLDERS_FIRST, next).apply()
        _uiState.value = _uiState.value.copy(foldersFirst = next)
        reloadCurrentView()
    }

    fun setViewMode(mode: ViewMode) {
        _uiState.value = _uiState.value.copy(viewMode = mode)
    }

    fun refresh() = reloadCurrentView()

    private fun reloadCurrentView() {
        when {
            _uiState.value.isSearching -> performSearch(_uiState.value.searchQuery)
            _uiState.value.categoryMode != null -> loadItems()
            else -> loadItems()
        }
    }

    /** 根据当前模式（普通目录 / 分类 / 收藏）加载 items */
    private fun loadItems() {
        viewModelScope.launch {
            val state = _uiState.value
            if (state.showFavorites) {
                // 收藏视图：只保留仍存在的文件，按收藏顺序显示
                val valid = state.favorites.mapNotNull { fav ->
                    if (File(fav.path).exists()) {
                        FileItem(
                            path = fav.path, name = fav.name,
                            isDirectory = fav.isDirectory,
                            size = if (fav.isDirectory) 0L else File(fav.path).length(),
                            lastModified = File(fav.path).lastModified(),
                        )
                    } else null
                }
                val sorted = FileSorter.sort(valid, state.sortBy, state.ascending, state.foldersFirst)
                _uiState.value = _uiState.value.copy(items = sorted, isLoading = false, error = null)
                return@launch
            }
            _uiState.value = state.copy(isLoading = true, error = null)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cat = state.categoryMode
                    if (cat != null) {
                        repo.listByCategory(cat, state.sortBy, state.ascending, state.showHidden, state.foldersFirst)
                    } else {
                        repo.list(state.currentPath, state.sortBy, state.ascending, state.showHidden, state.foldersFirst)
                    }
                }
            }
            result.onSuccess { list ->
                _uiState.value = _uiState.value.copy(items = list, isLoading = false)
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(
                    items = emptyList(), isLoading = false, error = e.message ?: "读取失败",
                )
            }
        }
    }

    // ------------------------------------------------------------------
    // 隐藏文件开关
    // ------------------------------------------------------------------

    fun toggleShowHidden() {
        val next = !_uiState.value.showHidden
        prefs.edit().putBoolean(KEY_SHOW_HIDDEN, next).apply()
        _uiState.value = _uiState.value.copy(showHidden = next)
        reloadCurrentView()
        notify(if (next) "已显示隐藏文件" else "已隐藏隐藏文件")
    }

    /** 编辑器行号开关（持久化） */
    fun toggleShowLineNumbers() {
        val next = !_uiState.value.showLineNumbers
        prefs.edit().putBoolean(KEY_SHOW_LINE_NUMBERS, next).apply()
        _uiState.value = _uiState.value.copy(showLineNumbers = next)
        notify(if (next) "已显示行号" else "已隐藏行号")
    }

    /** 编辑器自动换行开关（持久化） */
    fun toggleWrapLines() {
        val next = !_uiState.value.wrapLines
        prefs.edit().putBoolean(KEY_WRAP_LINES, next).apply()
        _uiState.value = _uiState.value.copy(wrapLines = next)
        notify(if (next) "已开启自动换行" else "已关闭自动换行")
    }

    // ------------------------------------------------------------------
    // 分类视图
    // ------------------------------------------------------------------

    fun enterCategory(category: FileCategory) {
        _uiState.value = _uiState.value.copy(
            categoryMode = category,
            isSearching = false,
            searchQuery = "",
            searchResults = emptyList(),
            selectionMode = false,
            selected = emptySet(),
        )
        loadItems()
    }

    fun exitCategory() {
        _uiState.value = _uiState.value.copy(categoryMode = null)
        loadItems()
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

    // ------------------------------------------------------------------
    // 快传专用选文件模式
    // ------------------------------------------------------------------

    /** 进入快传选文件模式：单击即选中，可跨目录累积，完成/取消后返回快传页 */
    fun startPickMode() {
        _uiState.value = _uiState.value.copy(
            pickMode = true,
            selectionMode = true,
            selected = emptySet(),
            isSearching = false,
            categoryMode = null,
            showFavorites = false,
            previewPath = null,
            editor = null,
            archive = null,
        )
    }

    /** 退出选文件模式并清空选择 */
    fun stopPickMode() {
        _uiState.value = _uiState.value.copy(pickMode = false, selectionMode = false, selected = emptySet())
    }

    /** 选文件模式下点确定：携带已选路径返回快传页 */
    fun finishPickMode() {
        val paths = _uiState.value.selected.toList()
        stopPickMode()
        _pickFinishEvent.tryEmit(paths)
    }

    /** 选文件模式下取消：不回传任何选择，直接返回快传页 */
    fun cancelPickMode() {
        stopPickMode()
        _pickFinishEvent.tryEmit(emptyList())
    }

    fun selectAll() {
        val s = _uiState.value
        _uiState.value = s.copy(selected = s.items.map { it.path }.toSet())
    }

    fun onItemClick(item: FileItem) {
        val s = _uiState.value
        if (s.pickMode) {
            // 快传选文件模式：单击目录进入（保留已选），单击文件切换选中（绝不打开预览）
            if (item.isDirectory) navigate(item.path) else toggleSelection(item.path)
        } else if (s.selectionMode) {
            toggleSelection(item.path)
        } else if (item.isDirectory && s.categoryMode == null) {
            // 收藏视图下点目录：退出收藏并进入该目录
            if (s.showFavorites) _uiState.value = s.copy(showFavorites = false)
            navigate(item.path)
        } else if (item.category == FileCategory.IMAGE) {
            openPreview(item.path)
        } else if (item.extension == "zip") {
            openArchive(item.path)
        } else if (item.isTextEditable) {
            openEditor(item.path)
        } else {
            notify("该文件类型暂不支持预览或编辑")
        }
    }

    // ------------------------------------------------------------------
    // ZIP 压缩 / 解压
    // ------------------------------------------------------------------

    /** 打开压缩包预览：读取条目列表 */
    fun openArchive(path: String) {
        _uiState.value = _uiState.value.copy(archive = ArchiveState(zipPath = path, isLoading = true))
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.listZipEntries(path) }
            when (result) {
                is OpResult.Success -> _uiState.value = _uiState.value.copy(
                    archive = ArchiveState(zipPath = path, entries = result.data, isLoading = false),
                )
                is OpResult.Failure -> {
                    closeArchive()
                    notify(result.message, isError = true)
                }
            }
        }
    }

    fun closeArchive() {
        _uiState.value = _uiState.value.copy(archive = null)
    }

    /** 请求压缩：弹出命名对话框，压缩包默认落在当前目录 */
    fun showCompressDialog() {
        val paths = _uiState.value.selected.toList()
        if (paths.isEmpty()) { notify("请先选择要压缩的文件"); return }
        val defaultName = if (paths.size == 1) File(paths.first()).nameWithoutExtension else "新建压缩包"
        _uiState.value = _uiState.value.copy(
            confirmDialog = ConfirmDialog.Compress(paths, defaultName),
        )
    }

    /** 执行压缩：在当前目录生成 zip，完成后刷新并清除选择 */
    fun compress(paths: List<String>, zipName: String) {
        if (zipName.isBlank()) { notify("压缩包名称不能为空", isError = true); return }
        val name = if (zipName.endsWith(".zip", ignoreCase = true)) zipName else "$zipName.zip"
        val destDir = _uiState.value.currentPath
        val zipPath = File(destDir, name).absolutePath
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = withContext(Dispatchers.IO) { repo.compress(paths, zipPath) }
            dismissDialog()
            _uiState.value = _uiState.value.copy(selectionMode = false, selected = emptySet())
            when (result) {
                is OpResult.Success -> { notify("已压缩 ${paths.size} 项 → ${File(result.data).name}"); loadItems() }
                is OpResult.Failure -> {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                    notify(result.message, isError = true)
                }
            }
        }
    }

    /** 请求解压：弹出确认对话框 */
    fun showExtractDialog() {
        val zipPath = _uiState.value.archive?.zipPath ?: return
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.Extract(zipPath))
    }

    /** 执行解压：解压到压缩包所在目录 */
    fun extract(zipPath: String) {
        val destDir = File(zipPath).parentFile?.absolutePath ?: run {
            notify("无法确定解压目录", isError = true); return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.extract(zipPath, destDir) }
            dismissDialog()
            when (result) {
                is OpResult.Success -> {
                    closeArchive()
                    notify("已解压 ${result.data} 个文件到当前目录")
                    loadItems()
                }
                is OpResult.Failure -> notify(result.message, isError = true)
            }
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
                    loadItems()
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

    fun showNewFolderDialog() { _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.NewFolder) }
    fun showNewFileDialog() { _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.NewFile) }
    fun showRenameDialog(path: String, currentName: String) {
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.Rename(path, currentName))
    }
    fun showDeleteDialog() {
        val paths = _uiState.value.selected.toList()
        if (paths.isEmpty()) return
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.Delete(paths))
    }
    fun dismissDialog() { _uiState.value = _uiState.value.copy(confirmDialog = null) }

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
                is OpResult.Success -> { notify("已创建 $name"); loadItems() }
                is OpResult.Failure -> notify(result.message, isError = true)
            }
        }
    }

    fun rename(path: String, newName: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.rename(path, newName) }
            dismissDialog()
            when (result) {
                is OpResult.Success -> {
                    notify("已重命名为 $newName")
                    clearSelection()
                    // 若正在编辑该文件，同步更新编辑器路径，避免保存回旧文件名
                    _uiState.value.editor?.let { ed ->
                        if (ed.path == path) {
                            _uiState.value = _uiState.value.copy(editor = ed.copy(path = result.data))
                        }
                    }
                    loadItems()
                }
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
                is OpResult.Success -> { notify("已删除 ${result.data}/${paths.size} 项"); loadItems() }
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
        _uiState.value = _uiState.value.copy(
            isSearching = true, categoryMode = null,
            selectionMode = false, selected = emptySet(),
        )
    }

    fun performSearch(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        if (query.isBlank()) {
            _uiState.value = _uiState.value.copy(searchResults = emptyList())
            return
        }
        val path = _uiState.value.currentPath
        val hidden = _uiState.value.showHidden
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = withContext(Dispatchers.IO) { repo.search(query, path, hidden) }
            when (result) {
                is OpResult.Success -> {
                    val s = _uiState.value
                    val sorted = FileSorter.sort(result.data, s.sortBy, s.ascending, s.foldersFirst)
                    _uiState.value = _uiState.value.copy(searchResults = sorted, isLoading = false)
                }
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
    // 图片预览
    // ------------------------------------------------------------------

    fun openPreview(path: String) {
        val s = _uiState.value
        // 基于当前可见列表构建图片序列；分类图片视图本身即图片列表
        val source = if (s.isSearching && s.searchResults.isNotEmpty()) s.searchResults else s.items
        val imagePaths = source.filter { !it.isDirectory && it.category == FileCategory.IMAGE }
            .map { it.path }
        val index = imagePaths.indexOf(path)
        _uiState.value = s.copy(
            previewPath = path,
            previewPaths = imagePaths,
            previewIndex = if (index >= 0) index else 0,
        )
    }

    /** 切换上一张(-1)/下一张(+1)，越界时保持不变 */
    fun switchPreview(delta: Int) {
        val s = _uiState.value
        if (s.previewPaths.isEmpty()) return
        val target = s.previewIndex + delta
        if (target !in s.previewPaths.indices) return
        _uiState.value = s.copy(
            previewIndex = target,
            previewPath = s.previewPaths[target],
        )
    }

    fun closePreview() {
        _uiState.value = _uiState.value.copy(previewPath = null)
    }

    // ------------------------------------------------------------------
    // 文本编辑
    // ------------------------------------------------------------------

    fun openEditor(path: String) {
        // 大文件提前拦截，避免 readText 一次性读入内存导致 OOM 闪退
        val size = runCatching { File(path).length() }.getOrDefault(0L)
        if (isTextTooLarge(size)) {
            notify("文件超过 2 MB，无法用内置编辑器打开，请在菜单「打开方式」中交给其他应用", isError = true)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                editor = EditorState(path = path, content = "", original = "", isLoading = true),
            )
            val result = withContext(Dispatchers.IO) { repo.readText(path) }
            when (result) {
                is OpResult.Success -> _uiState.value = _uiState.value.copy(
                    editor = EditorState(path = path, content = result.data, original = result.data),
                )
                is OpResult.Failure -> {
                    _uiState.value = _uiState.value.copy(editor = null)
                    notify(result.message, isError = true)
                }
            }
        }
    }

    fun updateEditorContent(content: String) {
        _uiState.value.editor?.let { editor ->
            _uiState.value = _uiState.value.copy(editor = editor.copy(content = content))
        }
    }

    fun saveEditor() {
        val editor = _uiState.value.editor ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.writeText(editor.path, editor.content) }
            when (result) {
                is OpResult.Success -> {
                    notify("已保存")
                    _uiState.value = _uiState.value.copy(
                        editor = editor.copy(original = editor.content),
                        items = _uiState.value.items.map {
                            if (it.path == editor.path) it.copy(
                                size = editor.content.toByteArray(Charsets.UTF_8).size.toLong(),
                                lastModified = System.currentTimeMillis(),
                            ) else it
                        },
                    )
                }
                is OpResult.Failure -> notify(result.message, isError = true)
            }
        }
    }

    fun closeEditor() {
        _uiState.value = _uiState.value.copy(editor = null)
    }

    // ------------------------------------------------------------------
    // 属性详情
    // ------------------------------------------------------------------

    fun showDetails(path: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.details(path) }
            when (result) {
                is OpResult.Success -> _uiState.value = _uiState.value.copy(details = result.data)
                is OpResult.Failure -> notify(result.message, isError = true)
            }
        }
    }

    fun closeDetails() {
        _uiState.value = _uiState.value.copy(details = null)
    }

    // ------------------------------------------------------------------
    // 垃圾清理
    // ------------------------------------------------------------------

    fun scanJunk() {
        _uiState.value = _uiState.value.copy(junk = JunkState(scanning = true))
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.scanJunk() }
            when (result) {
                is OpResult.Success -> _uiState.value = _uiState.value.copy(
                    junk = JunkState(
                        scanning = false,
                        result = result.data,
                        selected = result.data.items.map { it.path }.toSet(),
                    ),
                )
                is OpResult.Failure -> {
                    _uiState.value = _uiState.value.copy(junk = JunkState())
                    notify(result.message, isError = true)
                }
            }
        }
    }

    fun toggleJunkSelection(path: String) {
        val junk = _uiState.value.junk
        val next = if (path in junk.selected) junk.selected - path else junk.selected + path
        _uiState.value = _uiState.value.copy(junk = junk.copy(selected = next))
    }

    fun closeJunk() {
        _uiState.value = _uiState.value.copy(junk = JunkState())
    }

    fun showCleanJunkDialog() {
        val count = _uiState.value.junk.selected.size
        if (count == 0) { notify("请先选择要清理的文件"); return }
        _uiState.value = _uiState.value.copy(confirmDialog = ConfirmDialog.CleanJunk)
    }

    fun cleanSelectedJunk() {
        val paths = _uiState.value.junk.selected.toList()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { repo.deleteAll(paths) }
            dismissDialog()
            when (result) {
                is OpResult.Success -> {
                    notify("已清理 ${result.data}/${paths.size} 个垃圾文件")
                    scanJunk() // 重新扫描刷新列表
                }
                is OpResult.Failure -> notify(result.message, isError = true)
            }
        }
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
