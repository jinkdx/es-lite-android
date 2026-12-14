package com.eslite.android.ui.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eslite.android.data.AppInfo
import com.eslite.android.data.AppRepository
import com.eslite.android.data.FileRepository
import com.eslite.android.data.ZipEntryInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 应用筛选范围 */
enum class AppFilter { ALL, USER, SYSTEM }

/** 应用排序字段 */
enum class AppSort { NAME, SIZE, INSTALL_TIME }

data class AppMessage(val text: String, val id: Long = System.currentTimeMillis())

/** APK 包内容浏览状态 */
data class PackageContentState(
    val appLabel: String,
    val apkPath: String,
    val entries: List<ZipEntryInfo> = emptyList(),
    val isLoading: Boolean = true,
    /** 当前正在查看的文本条目：路径 -> 内容 */
    val viewing: Pair<String, String>? = null,
)

data class AppManagerUiState(
    val apps: List<AppInfo> = emptyList(),
    val totalLoaded: Int = 0,
    val permissionGranted: Boolean = false,
    val isLoading: Boolean = true,
    val filter: AppFilter = AppFilter.USER,
    val sort: AppSort = AppSort.NAME,
    val ascending: Boolean = true,
    val query: String = "",
    val selected: AppInfo? = null,
    val message: AppMessage? = null,
    val packageContent: PackageContentState? = null,
)

/** 需要 Activity 侧执行的一次性意图 */
sealed class AppAction {
    data class Launch(val packageName: String) : AppAction()
    data class Details(val packageName: String) : AppAction()
    data class Uninstall(val packageName: String) : AppAction()
    data class Backup(val app: AppInfo) : AppAction()
}

class AppManagerViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = AppRepository(application)
    private val fileRepo = FileRepository()

    private val _uiState = MutableStateFlow(AppManagerUiState())
    val uiState: StateFlow<AppManagerUiState> = _uiState.asStateFlow()

    private val _action = MutableSharedFlow<AppAction>(extraBufferCapacity = 1)
    val action: SharedFlow<AppAction> = _action.asSharedFlow()

    private var allApps: List<AppInfo> = emptyList()

    fun load() {
        _uiState.value = _uiState.value.copy(isLoading = true)
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { repo.listInstalledApps(includeSystem = true) }
            val granted = withContext(Dispatchers.IO) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    getApplication(), Manifest.permission.QUERY_ALL_PACKAGES
                ) == PackageManager.PERMISSION_GRANTED
            }
            allApps = apps
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                totalLoaded = apps.size,
                permissionGranted = granted,
            )
            applyFilters()
        }
    }

    fun setFilter(filter: AppFilter) {
        _uiState.value = _uiState.value.copy(filter = filter)
        applyFilters()
    }

    fun setSort(sort: AppSort) {
        val s = _uiState.value
        val ascending = if (s.sort == sort) !s.ascending else true
        _uiState.value = s.copy(sort = sort, ascending = ascending)
        applyFilters()
    }

    fun setQuery(query: String) {
        _uiState.value = _uiState.value.copy(query = query)
        applyFilters()
    }

    private fun applyFilters() {
        val s = _uiState.value
        var list = allApps.filter { app ->
            val inScope = when (s.filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystem
                AppFilter.SYSTEM -> app.isSystem
            }
            val match = s.query.isBlank() ||
                app.label.contains(s.query, ignoreCase = true) ||
                app.packageName.contains(s.query, ignoreCase = true)
            inScope && match
        }
        list = when (s.sort) {
            AppSort.NAME -> list.sortedBy { it.label.lowercase() }
            AppSort.SIZE -> list.sortedByDescending { it.apkSize }
            AppSort.INSTALL_TIME -> list.sortedByDescending { it.lastUpdateTime }
        }
        if (!s.ascending) list = list.reversed()
        _uiState.value = _uiState.value.copy(apps = list)
    }

    fun select(app: AppInfo) { _uiState.value = _uiState.value.copy(selected = app) }
    fun dismissSelect() { _uiState.value = _uiState.value.copy(selected = null) }

    fun launchSelected() {
        _uiState.value.selected?.let { _action.tryEmit(AppAction.Launch(it.packageName)) }
    }

    fun detailsSelected() {
        _uiState.value.selected?.let { _action.tryEmit(AppAction.Details(it.packageName)) }
    }

    fun uninstallSelected() {
        val app = _uiState.value.selected ?: return
        if (app.isSystem) {
            notify("系统应用无法卸载", isError = true)
            return
        }
        _action.tryEmit(AppAction.Uninstall(app.packageName))
    }

    fun backupSelected() {
        _uiState.value.selected?.let { _action.tryEmit(AppAction.Backup(it)) }
    }

    // ------------------------------------------------------------------
    // APK 包内容浏览（APK 本质是 ZIP，复用 FileRepository 的 zip 能力）
    // ------------------------------------------------------------------

    /** 打开选中应用的 APK 包内容 */
    fun openPackageContent() {
        val app = _uiState.value.selected ?: return
        if (app.apkPath.isBlank()) { notify("无法获取该应用的 APK 路径", isError = true); return }
        _uiState.value = _uiState.value.copy(
            selected = null,
            packageContent = PackageContentState(appLabel = app.label, apkPath = app.apkPath),
        )
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { fileRepo.listZipEntries(app.apkPath) }
            val current = _uiState.value.packageContent ?: return@launch
            when (result) {
                is com.eslite.android.data.OpResult.Success -> _uiState.value = _uiState.value.copy(
                    packageContent = current.copy(entries = result.data, isLoading = false),
                )
                is com.eslite.android.data.OpResult.Failure -> {
                    _uiState.value = _uiState.value.copy(packageContent = null)
                    notify(result.message, isError = true)
                }
            }
        }
    }

    fun closePackageContent() {
        _uiState.value = _uiState.value.copy(packageContent = null)
    }

    /** 查看包内某个文本条目；二进制/超大文件会返回错误提示 */
    fun viewPackageEntry(name: String) {
        val content = _uiState.value.packageContent ?: return
        if (content.viewing?.first == name) {
            _uiState.value = _uiState.value.copy(packageContent = content.copy(viewing = null))
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                fileRepo.readZipEntryText(content.apkPath, name)
            }
            val current = _uiState.value.packageContent ?: return@launch
            when (result) {
                is com.eslite.android.data.OpResult.Success -> _uiState.value = _uiState.value.copy(
                    packageContent = current.copy(viewing = name to result.data),
                )
                is com.eslite.android.data.OpResult.Failure -> notify(result.message, isError = true)
            }
        }
    }

    fun closePackageEntry() {
        val content = _uiState.value.packageContent ?: return
        _uiState.value = _uiState.value.copy(packageContent = content.copy(viewing = null))
    }

    /** 备份完成（或失败）后由 Activity 回调，刷新提示 */
    fun notify(text: String, isError: Boolean = false) {
        _uiState.value = _uiState.value.copy(message = AppMessage(text))
    }

    fun consumeMessage() { _uiState.value = _uiState.value.copy(message = null) }

    /** 卸载结果返回后重新加载列表 */
    fun reload() = load()
}
