package com.eslite.android

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eslite.android.ui.app.AppAction
import com.eslite.android.ui.app.AppManagerScreen
import com.eslite.android.ui.app.AppManagerViewModel
import com.eslite.android.ui.browser.FileBrowserScreen
import com.eslite.android.ui.browser.FileBrowserViewModel
import com.eslite.android.ui.permission.PermissionScreen
import com.eslite.android.ui.theme.ESLiteTheme
import com.eslite.android.util.AppActions
import com.eslite.android.util.FileOpener
import com.eslite.android.util.PermissionUtils

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ESLiteTheme {
                AppContent()
            }
        }
    }
}

/** 顶层页面：文件浏览 / 应用管理 */
private enum class TopScreen { FILES, APPS }

@Composable
private fun AppContent() {
    val context = LocalContext.current
    val viewModel: FileBrowserViewModel = viewModel()
    val state by viewModel.uiState.collectAsState()
    val appVm: AppManagerViewModel = viewModel()
    val appState by appVm.uiState.collectAsState()

    var screen by remember { mutableStateOf(TopScreen.FILES) }
    var hasPermission by remember { mutableStateOf(PermissionUtils.hasStoragePermission(context)) }

    // Android 6~10 的运行时权限
    val runtimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted || PermissionUtils.hasStoragePermission(context) }

    // Android 11+ 跳转系统设置页授权
    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { hasPermission = PermissionUtils.hasStoragePermission(context) }

    // 卸载应用：结果返回后刷新列表
    val uninstallLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { appVm.reload() }

    // 回到前台时重新检测权限（设置页授权后返回）
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasPermission = PermissionUtils.hasStoragePermission(context)
                if (hasPermission) viewModel.refresh()
            }
        }
        val lifecycle = lifecycleOwner.lifecycle
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    if (!hasPermission) {
        PermissionScreen(
            onRequest = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    settingsLauncher.launch(PermissionUtils.manageExternalStorageIntent(context))
                } else {
                    runtimeLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            }
        )
        return
    }

    // 退出确认事件：ViewModel 发出后真正结束 Activity
    val activity = context as? ComponentActivity
    LaunchedEffect(Unit) {
        viewModel.exitEvent.collect { activity?.finish() }
    }

    // 应用管理的一次性操作
    LaunchedEffect(Unit) {
        appVm.action.collect { action ->
            when (action) {
                is AppAction.Launch -> {
                    if (!AppActions.launch(context, action.packageName)) {
                        appVm.notify("该应用没有可打开的入口", isError = true)
                    }
                    appVm.dismissSelect()
                }
                is AppAction.Details -> {
                    AppActions.appDetails(context, action.packageName)
                    appVm.dismissSelect()
                }
                is AppAction.Uninstall -> {
                    runCatching { uninstallLauncher.launch(AppActions.uninstallIntent(action.packageName)) }
                        .onFailure { appVm.notify("无法调起卸载", isError = true) }
                    appVm.dismissSelect()
                }
                is AppAction.Backup -> {
                    val result = runCatching { AppActions.backupApk(context, action.app) }
                    result.onSuccess { appVm.notify("已备份到 下载/ESLite/应用备份/${it.name}") }
                        .onFailure { appVm.notify("备份失败：${it.message}", isError = true) }
                    appVm.dismissSelect()
                }
            }
        }
    }

    when (screen) {
        TopScreen.FILES -> {
            val breadcrumbs = remember(state.currentPath) {
                com.eslite.android.data.FileRepository().breadcrumbs(state.currentPath)
            }
            // 系统返回键 / 手势返回：逐层回退；仅在根目录（无层级可退）时弹出退出确认。
            BackHandler { viewModel.handleBack() }

            FileBrowserScreen(
                vm = viewModel,
                state = state,
                breadcrumbs = breadcrumbs,
                canGoUp = viewModel.canGoUp(),
                onOpenWith = { path ->
                    FileOpener.openWith(context, path)?.let { intent -> activity?.startActivity(intent) }
                },
                onOpenAppManager = { screen = TopScreen.APPS },
            )
        }
        TopScreen.APPS -> {
            AppManagerScreen(vm = appVm, state = appState, onBack = { screen = TopScreen.FILES })
        }
    }
}
