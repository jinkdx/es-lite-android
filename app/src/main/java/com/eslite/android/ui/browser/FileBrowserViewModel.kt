package com.eslite.android.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eslite.android.data.FileItem
import com.eslite.android.data.FileRepository
import com.eslite.android.data.SortBy
import com.eslite.android.data.ViewMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FileBrowserUiState(
    val currentPath: String = "",
    val items: List<FileItem> = emptyList(),
    val sortBy: SortBy = SortBy.NAME,
    val ascending: Boolean = true,
    val viewMode: ViewMode = ViewMode.LIST,
    val isLoading: Boolean = false,
    val error: String? = null,
)

class FileBrowserViewModel : ViewModel() {
    private val repo = FileRepository()

    private val _uiState = MutableStateFlow(FileBrowserUiState())
    val uiState: StateFlow<FileBrowserUiState> = _uiState.asStateFlow()

    init {
        navigate(repo.defaultPath())
    }

    /** 进入指定目录（或跳转到任意路径） */
    fun navigate(path: String) {
        _uiState.value = _uiState.value.copy(currentPath = path, error = null)
        load()
    }

    /** 返回上级目录 */
    fun navigateUp() {
        val state = _uiState.value
        repo.parentOf(state.currentPath)?.let { navigate(it) }
    }

    /** 回到存储根 */
    fun navigateRoot() = navigate(repo.defaultPath())

    fun canGoUp(): Boolean = repo.parentOf(_uiState.value.currentPath) != null

    fun setSortBy(sortBy: SortBy) {
        _uiState.value = _uiState.value.copy(sortBy = sortBy)
        load()
    }

    fun toggleSortDirection() {
        _uiState.value = _uiState.value.copy(ascending = !_uiState.value.ascending)
        load()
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
                    error = e.message ?: "读取目录失败"
                )
            }
        }
    }
}
