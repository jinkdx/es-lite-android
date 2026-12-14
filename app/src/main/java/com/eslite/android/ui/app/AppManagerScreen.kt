package com.eslite.android.ui.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eslite.android.data.AppInfo
import com.eslite.android.util.formatDate
import com.eslite.android.util.formatSize

/** 应用管理主界面 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppManagerScreen(
    vm: AppManagerViewModel,
    state: AppManagerUiState,
    onBack: () -> Unit,
) {
    var searching by remember { mutableStateOf(false) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { if (state.isLoading) vm.load() }
    LaunchedEffect(state.message?.id) {
        state.message?.let { snackbarHostState.showSnackbar(it.text); vm.consumeMessage() }
    }

    // 详情弹窗打开时返回先关闭弹窗；搜索中返回先收起搜索；否则切回文件浏览
    BackHandler {
        when {
            state.packageContent?.viewing != null -> vm.closePackageEntry()
            state.packageContent != null -> vm.closePackageContent()
            state.selected != null -> vm.dismissSelect()
            searching && state.query.isNotEmpty() -> vm.setQuery("")
            searching -> searching = false
            else -> onBack()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = { vm.setQuery(it) },
                            label = { Text("搜索应用") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text("应用管理")
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (searching && state.query.isEmpty()) searching = false else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (!searching) {
                        IconButton(onClick = { searching = true }) {
                            Icon(Icons.Filled.Search, contentDescription = "搜索")
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "排序")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("按名称") },
                                    onClick = { vm.setSort(AppSort.NAME); showSortMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("按大小") },
                                    onClick = { vm.setSort(AppSort.SIZE); showSortMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("按更新时间") },
                                    onClick = { vm.setSort(AppSort.INSTALL_TIME); showSortMenu = false },
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // 筛选标签
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip2("用户应用", state.filter == AppFilter.USER) { vm.setFilter(AppFilter.USER) }
                Spacer(Modifier.width(8.dp))
                FilterChip2("系统应用", state.filter == AppFilter.SYSTEM) { vm.setFilter(AppFilter.SYSTEM) }
                Spacer(Modifier.width(8.dp))
                FilterChip2("全部", state.filter == AppFilter.ALL) { vm.setFilter(AppFilter.ALL) }
                Spacer(Modifier.weight(1f))
                Text(
                    "${state.apps.size} 个",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // 诊断条：帮助定位「只看到自身应用」的问题
            if (!state.isLoading && state.apps.size <= 1) {
                val context = LocalContext.current
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(12.dp),
                ) {
                    Text(
                        "版本 v${com.eslite.android.BuildConfig.VERSION_NAME} · 系统读到全部应用 ${state.totalLoaded} 个 · 查询权限${if (state.permissionGranted) "已授予" else "未授予"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.size(6.dp))
                    if (state.totalLoaded > 2) {
                        Text(
                            "系统已读到全部应用，只是当前筛选下数量少。点上方「全部」标签即可查看系统应用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    } else {
                        Text(
                            "系统只读到极少应用，说明权限被系统限制。若为小米/华为/OPPO/vivo 等机型，请到 设置 → 应用管理 → ES Lite → 权限，开启「读取应用列表 / 获取应用列表」后返回重试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(onClick = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            }
                        }) { Text("前往应用设置") }
                    }
                }
            }

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.size(12.dp))
                        Text("正在读取应用列表...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                state.apps.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("没有符合条件的应用", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.apps, key = { it.packageName }) { app ->
                        AppRow(app = app, onClick = { vm.select(app) })
                    }
                }
            }
        }
    }

    state.selected?.let { AppDetailDialog(app = it, vm = vm) }
    state.packageContent?.let { PackageContentScreen(state = it, vm = vm) }
}

@Composable
private fun FilterChip2(label: String, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun AppRow(app: AppInfo, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (app.icon != null) {
            Image(
                bitmap = app.icon.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Icon(Icons.Filled.Android, contentDescription = null, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                app.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${app.versionName}   ·   ${formatSize(app.apkSize)}   ·   ${if (app.isSystem) "系统" else "用户"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AppDetailDialog(app: AppInfo, vm: AppManagerViewModel) {
    AlertDialog(
        onDismissRequest = { vm.dismissSelect() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (app.icon != null) {
                    Image(
                        bitmap = app.icon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                InfoRow("包名", app.packageName)
                InfoRow("版本", "${app.versionName} (${app.versionCode})")
                InfoRow("类型", if (app.isSystem) "系统应用" else "用户应用")
                InfoRow("大小", formatSize(app.apkSize))
                InfoRow("安装时间", formatDate(app.firstInstallTime))
                InfoRow("更新时间", formatDate(app.lastUpdateTime))
                InfoRow("SDK", "min ${app.minSdk} / target ${app.targetSdk}")
                Spacer(Modifier.size(8.dp))
                Text("安装位置", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
                PathRow("安装目录", app.apkDir)
                PathRow("数据目录", app.dataDir)
                Text(
                    "＊ 数据目录需 root 才能打开，未 root 仅显示路径",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 72.dp, top = 2.dp),
                )
                if (app.nativeLibraryDir.isNotBlank()) {
                    PathRow("原生库目录", app.nativeLibraryDir)
                }
                PathRow("APK 文件", app.apkPath)
                if (app.splitApkPaths.isNotEmpty()) {
                    app.splitApkPaths.forEachIndexed { idx, p -> PathRow("拆分 APK ${idx + 1}", p) }
                }
                Spacer(Modifier.size(12.dp))
                HorizontalDivider()
                Spacer(Modifier.size(4.dp))
                ActionRow(Icons.Filled.Archive, "查看 APK 包内容", true) { vm.openPackageContent() }
                ActionRow(Icons.AutoMirrored.Filled.Launch, "打开应用", app.hasLaunchIntent) { vm.launchSelected() }
                ActionRow(Icons.Filled.Info, "应用详情", true) { vm.detailsSelected() }
                ActionRow(Icons.Filled.Archive, "备份 APK 到下载目录", true) { vm.backupSelected() }
                ActionRow(Icons.Filled.Delete, "卸载", !app.isSystem) { vm.uninstallSelected() }
            }
        },
        confirmButton = { TextButton(onClick = { vm.dismissSelect() }) { Text("关闭") } },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
        Text(value, style = MaterialTheme.typography.bodySmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** 路径信息：完整换行显示，不省略（路径通常较长） */
@Composable
private fun PathRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
        Text(
            value.ifBlank { "-" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Text(label, color = if (enabled) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** APK 包内容浏览界面：列出包内文件，文本类条目可点击查看内容 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PackageContentScreen(state: PackageContentState, vm: AppManagerViewModel) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("APK 包内容", style = MaterialTheme.typography.titleMedium)
                        Text(state.appLabel, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { vm.closePackageContent() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        when {
            state.isLoading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.size(12.dp))
                    Text("正在读取 APK 内容...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state.entries.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("无法读取包内条目", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> Column(Modifier.fillMaxSize().padding(padding)) {
                val files = state.entries.count { !it.isDirectory }
                Text(
                    "共 ${state.entries.size} 项 · $files 个文件（点击文本类文件可查看内容）",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                HorizontalDivider()
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.entries, key = { it.name }) { entry ->
                        val isText = !entry.isDirectory && TEXT_VIEW_EXTS.any { entry.name.lowercase().endsWith(it) }
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = isText) { vm.viewPackageEntry(entry.name) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (entry.isDirectory) Icons.Filled.Folder
                                else if (isText) Icons.Filled.Description else Icons.Filled.Archive,
                                contentDescription = null,
                                tint = if (entry.isDirectory) Color(0xFFFFA726)
                                else if (isText) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!entry.isDirectory) {
                                    Text(formatSize(entry.size), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (isText) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 56.dp))
                    }
                }
            }
        }
    }

    // 文本内容预览弹窗
    state.viewing?.let { (name, content) ->
        AlertDialog(
            onDismissRequest = { vm.closePackageEntry() },
            title = { Text(name.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Text(name, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(8.dp))
                    Text(content, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { vm.closePackageEntry() }) { Text("关闭") } },
        )
    }
}

private val TEXT_VIEW_EXTS = listOf(
    ".txt", ".md", ".json", ".xml", ".html", ".htm", ".css", ".js", ".properties",
    ".ini", ".cfg", ".conf", ".yaml", ".yml", ".java", ".kt", ".py", ".sh", ".csv", ".log"
)
