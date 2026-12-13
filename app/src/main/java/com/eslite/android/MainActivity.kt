package com.eslite.android

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eslite.android.ui.browser.FileBrowserScreen
import com.eslite.android.ui.browser.FileBrowserViewModel
import com.eslite.android.ui.permission.PermissionScreen
import com.eslite.android.ui.theme.ESLiteTheme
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

@Composable
private fun AppContent() {
    val context = LocalContext.current
    val viewModel: FileBrowserViewModel = viewModel()
    val state by viewModel.uiState.collectAsState()

    var hasPermission by remember { mutableStateOf(PermissionUtils.hasStoragePermission(context)) }

    // Android 6~10 的运行时权限
    val runtimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted || PermissionUtils.hasStoragePermission(context) }

    // Android 11+ 跳转系统设置页授权
    val settingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { hasPermission = PermissionUtils.hasStoragePermission(context) }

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

    val breadcrumbs = remember(state.currentPath) {
        com.eslite.android.data.FileRepository().breadcrumbs(state.currentPath)
    }

    FileBrowserScreen(
        state = state,
        breadcrumbs = breadcrumbs,
        canGoUp = viewModel.canGoUp(),
        onNavigate = { viewModel.navigate(it) },
        onUp = { viewModel.navigateUp() },
        onSort = { viewModel.setSortBy(it) },
        onToggleDirection = { viewModel.toggleSortDirection() },
        onViewMode = { viewModel.setViewMode(it) },
        onRefresh = { viewModel.refresh() },
    )
}
