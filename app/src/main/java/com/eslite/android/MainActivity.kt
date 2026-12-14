package com.eslite.android

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eslite.android.data.FileCategory
import com.eslite.android.data.FileItem
import com.eslite.android.ui.app.AppAction
import com.eslite.android.ui.app.AppManagerScreen
import com.eslite.android.ui.app.AppManagerViewModel
import com.eslite.android.ui.browser.ConfirmDialog
import com.eslite.android.ui.browser.FileBrowserScreen
import com.eslite.android.ui.browser.FileBrowserViewModel
import com.eslite.android.ui.home.HomeScreen
import com.eslite.android.ui.home.HomeViewModel
import com.eslite.android.ui.permission.PermissionScreen
import com.eslite.android.ui.transfer.TransferScreen
import com.eslite.android.ui.transfer.TransferViewModel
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

/** 顶层页面：首页 / 文件浏览 / 应用管理 / 快传 */
private enum class TopScreen { HOME, FILES, APPS, TRANSFER }

@Composable
private fun AppContent() {
    val context = LocalContext.current
    val viewModel: FileBrowserViewModel = viewModel()
    val state by viewModel.uiState.collectAsState()
    val appVm: AppManagerViewModel = viewModel()
    val appState by appVm.uiState.collectAsState()
    val homeVm: HomeViewModel = viewModel()
    val homeState by homeVm.uiState.collectAsState()
    val transferVm: TransferViewModel = viewModel()

    var screen by remember { mutableStateOf(TopScreen.HOME) }
    var transferTab by remember { mutableStateOf(0) }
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

    // 快传：相机 + WiFi（建热点/扫码）运行时权限
    val transferPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { /* 用户拒绝时功能内会给出提示，不强制 */ }
    val ensureTransferPermissions = {
        val perms = mutableListOf<String>()
        if (android.content.pm.PackageManager.PERMISSION_GRANTED !=
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA)) {
            perms.add(android.Manifest.permission.CAMERA)
        }
        val wifiPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            android.Manifest.permission.NEARBY_WIFI_DEVICES
        else android.Manifest.permission.ACCESS_FINE_LOCATION
        if (android.content.pm.PackageManager.PERMISSION_GRANTED !=
            androidx.core.content.ContextCompat.checkSelfPermission(context, wifiPerm)) {
            perms.add(wifiPerm)
        }
        if (perms.isNotEmpty()) transferPermissionLauncher.launch(perms.toTypedArray())
    }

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

    // 文件页在根目录按返回键 → 回到首页
    LaunchedEffect(Unit) {
        viewModel.navigateHomeEvent.collect { screen = TopScreen.HOME }
    }

    // 快传选文件模式完成/取消 → 回传选择并跳回快传页
    LaunchedEffect(Unit) {
        viewModel.pickFinishEvent.collect { paths ->
            if (paths.isNotEmpty()) {
                val appending = transferVm.appendOnNextPick
                transferVm.appendOnNextPick = false
                if (appending) transferVm.appendFiles(paths) else transferVm.setSelection(paths)
                val tip = if (appending) "已追加 ${paths.size} 项到共享列表" else "已选择 ${paths.size} 项，点开始快传"
                android.widget.Toast.makeText(context, tip, android.widget.Toast.LENGTH_SHORT).show()
            }
            transferTab = 0
            screen = TopScreen.TRANSFER
        }
    }

    // 快传一次性提示
    LaunchedEffect(Unit) {
        transferVm.message.collect { msg ->
            android.widget.Toast.makeText(context, msg.text, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // 进入快传页时申请相机/WiFi 权限
    LaunchedEffect(screen) {
        if (screen == TopScreen.TRANSFER) ensureTransferPermissions()
    }

    // 进入首页时刷新聚合数据，并注入应用数/收藏数
    LaunchedEffect(screen, appState.totalLoaded, state.favorites.size) {
        if (screen == TopScreen.HOME && hasPermission) {
            homeVm.load(state.showHidden)
            homeVm.updateCounts(appState.totalLoaded, state.favorites.size)
        }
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

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = screen == TopScreen.HOME,
                    onClick = { screen = TopScreen.HOME },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text("首页") },
                )
                NavigationBarItem(
                    selected = screen == TopScreen.FILES,
                    onClick = { screen = TopScreen.FILES },
                    icon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                    label = { Text("文件") },
                )
                NavigationBarItem(
                    selected = screen == TopScreen.APPS,
                    onClick = { screen = TopScreen.APPS },
                    icon = { Icon(Icons.Filled.Apps, contentDescription = null) },
                    label = { Text("应用") },
                )
                NavigationBarItem(
                    selected = screen == TopScreen.TRANSFER,
                    onClick = { screen = TopScreen.TRANSFER },
                    icon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                    label = { Text("快传") },
                )
            }
        },
    ) { padding ->
        androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
        when (screen) {
            TopScreen.HOME -> {
                // 首页按返回键：弹出退出确认；已弹出时则关闭
                BackHandler {
                    if (state.confirmDialog != null) viewModel.dismissDialog()
                    else viewModel.requestExit()
                }
                HomeScreen(
                    state = homeState,
                    onOpenCategory = { category ->
                        viewModel.enterCategory(category)
                        screen = TopScreen.FILES
                    },
                    onOpenRecent = { item -> openRecent(item, viewModel) { screen = it } },
                    onOpenJunk = {
                        viewModel.scanJunk()
                        screen = TopScreen.FILES
                    },
                    onOpenApps = { screen = TopScreen.APPS },
                    onOpenFavorites = {
                        viewModel.toggleFavoritesView()
                        screen = TopScreen.FILES
                    },
                    onOpenTransfer = {
                        transferTab = 0
                        screen = TopScreen.TRANSFER
                    },
                )
            }
            TopScreen.FILES -> {
                val breadcrumbs = remember(state.currentPath) {
                    com.eslite.android.data.FileRepository().breadcrumbs(state.currentPath)
                }
                // 系统返回键 / 手势返回：逐层回退；在根目录时回到首页（首页才是退出点）。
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
                    onBackToHome = { screen = TopScreen.HOME },
                    onShareSelected = { paths ->
                        val appending = transferVm.appendOnNextPick
                        transferVm.appendOnNextPick = false
                        if (appending) {
                            transferVm.appendFiles(paths)
                        } else {
                            transferVm.setSelection(paths)
                        }
                        transferTab = 0
                        screen = TopScreen.TRANSFER
                        val tip = if (appending) "已追加 ${paths.size} 项到共享列表" else "已选择 ${paths.size} 项，点开始快传"
                        android.widget.Toast.makeText(context, tip, android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onPickConfirm = { viewModel.finishPickMode() },
                    onPickCancel = { viewModel.cancelPickMode() },
                )
            }
            TopScreen.APPS -> {
                AppManagerScreen(vm = appVm, state = appState, onBack = { screen = TopScreen.HOME })
            }
            TopScreen.TRANSFER -> {
                TransferScreen(
                    vm = transferVm,
                    initialTab = transferTab,
                    onPickFiles = {
                        viewModel.startPickMode()
                        screen = TopScreen.FILES
                    },
                    onBack = { screen = TopScreen.HOME },
                )
            }
        }
        }
    }

    // 退出确认框放在顶层统一渲染：首页没有 HandleDialog，无法自行渲染该对话框。
    // 菜单退出与首页返回键都通过设置 confirmDialog=Exit 触发这里。
    if (state.confirmDialog is ConfirmDialog.Exit && screen != TopScreen.FILES) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissDialog() },
            title = { Text("退出 ES Lite") },
            text = { Text("确定要退出应用吗？") },
            confirmButton = { TextButton(onClick = { viewModel.confirmExit() }) { Text("退出") } },
            dismissButton = { TextButton(onClick = { viewModel.dismissDialog() }) { Text("取消") } },
        )
    }
}

/** 首页点击最近文件：图片进预览、可编辑文本进编辑器、目录进入、其余定位到所在目录 */
private fun openRecent(item: FileItem, viewModel: FileBrowserViewModel, screenSetter: (TopScreen) -> Unit) {
    when {
        item.isDirectory -> viewModel.navigate(item.path)
        item.category == FileCategory.IMAGE -> {
            viewModel.navigate(java.io.File(item.path).parentFile?.absolutePath ?: "")
            viewModel.openPreview(item.path)
        }
        item.isTextEditable -> {
            viewModel.navigate(java.io.File(item.path).parentFile?.absolutePath ?: "")
            viewModel.openEditor(item.path)
        }
        else -> viewModel.navigate(java.io.File(item.path).parentFile?.absolutePath ?: "")
    }
    screenSetter(TopScreen.FILES)
}
