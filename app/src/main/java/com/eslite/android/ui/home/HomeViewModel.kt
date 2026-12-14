package com.eslite.android.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eslite.android.data.FileRepository
import com.eslite.android.data.HomeSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val storageTotal: Long = 0L,
    val storageUsed: Long = 0L,
    val storageFree: Long = 0L,
    val summary: HomeSummary = HomeSummary(emptyMap(), emptyList()),
    val isLoading: Boolean = true,
    val junkSize: Long = 0L,
    val appCount: Int = 0,
    val favoriteCount: Int = 0,
)

/** 首页聚合 ViewModel：存储用量、分类统计、最近文件、快捷入口数据 */
class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = FileRepository()

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    fun load(showHidden: Boolean = false) {
        _uiState.value = _uiState.value.copy(isLoading = true)
        viewModelScope.launch {
            val (storage, summary) = withContext(Dispatchers.IO) {
                repo.storageUsage() to repo.homeSummary()
            }
            _uiState.value = _uiState.value.copy(
                storageTotal = storage.first,
                storageUsed = storage.second,
                storageFree = storage.third,
                summary = summary,
                isLoading = false,
            )
        }
    }

    /** 由外部（Activity）注入应用数 / 收藏数，避免首页重复读取 */
    fun updateCounts(appCount: Int, favoriteCount: Int) {
        _uiState.value = _uiState.value.copy(appCount = appCount, favoriteCount = favoriteCount)
    }
}
