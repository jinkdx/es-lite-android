package com.eslite.android.ui.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eslite.android.data.FileCategory
import com.eslite.android.data.FileDetails
import com.eslite.android.data.FileItem
import com.eslite.android.data.SortBy
import com.eslite.android.data.ViewMode
import com.eslite.android.util.formatDate
import com.eslite.android.util.formatSize
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    vm: FileBrowserViewModel,
    state: FileBrowserUiState,
    breadcrumbs: List<Pair<String, String>>,
    canGoUp: Boolean,
    onOpenWith: (String) -> Unit,
    onOpenAppManager: () -> Unit,
    onBackToHome: () -> Unit,
    onShareSelected: (List<String>) -> Unit = {},
    onPickConfirm: (List<String>) -> Unit = {},
    onPickCancel: () -> Unit = {},
) {
    var showSortMenuTop by remember { mutableStateOf(false) }
    var showSortMenuBar by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }
    var itemMenu by remember { mutableStateOf<FileItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // 预览 / 编辑 / 垃圾清理屏作为覆盖层
    state.previewPath?.let { path ->
        ImagePreviewScreen(
            path = path,
            onClose = { vm.closePreview() },
            position = if (state.previewPaths.size > 1)
                "${state.previewIndex + 1} / ${state.previewPaths.size}" else null,
            hasPrev = state.previewIndex > 0,
            hasNext = state.previewIndex >= 0 && state.previewIndex < state.previewPaths.size - 1,
            onPrev = { vm.switchPreview(-1) },
            onNext = { vm.switchPreview(1) },
            details = state.details,
            onShowDetails = { vm.showDetails(path) },
            onCloseDetails = { vm.closeDetails() },
        )
        return
    }
    state.editor?.let { editor ->
        TextEditorScreen(
            state = editor,
            showLineNumbers = state.showLineNumbers,
            wrapLines = state.wrapLines,
            onToggleLineNumbers = { vm.toggleShowLineNumbers() },
            onToggleWrapLines = { vm.toggleWrapLines() },
            onOpenWith = { onOpenWith(editor.path) },
            onContentChange = { vm.updateEditorContent(it) },
            onSave = { vm.saveEditor() },
            onRename = { vm.showRenameDialog(editor.path, File(editor.path).name) },
            onClose = { vm.closeEditor() },
        )
        return
    }
    if (state.junk.scanning || state.junk.result != null) {
        JunkCleanScreen(
            state = state.junk,
            confirmDialog = state.confirmDialog,
            vm = vm,
        )
        return
    }
    state.archive?.let { archive ->
        ArchiveScreen(
            state = archive,
            confirmDialog = state.confirmDialog,
            vm = vm,
        )
        return
    }

    // 一次性消息 → Snackbar
    LaunchedEffect(state.message?.id) {
        state.message?.let { msg ->
            snackbarHostState.showSnackbar(msg.text)
            vm.consumeMessage()
        }
    }

    // 对话框初始化输入框
    LaunchedEffect(state.confirmDialog) {
        nameInput = when (val d = state.confirmDialog) {
            is ConfirmDialog.Rename -> d.currentName
            is ConfirmDialog.Compress -> d.zipName
            else -> ""
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    if (state.pickMode) {
                        Text("选文件 · 已选 ${state.selected.size} 项")
                    } else if (state.selectionMode) {
                        Text("已选择 ${state.selected.size} 项")
                    } else if (state.isSearching) {
                        Text("搜索结果")
                    } else if (state.showFavorites) {
                        Text("我的收藏")
                    } else if (state.categoryMode != null) {
                        Text("分类浏览")
                    } else {
                        Text("ES Lite", style = MaterialTheme.typography.titleLarge)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            state.pickMode -> onPickCancel()
                            state.selectionMode -> vm.clearSelection()
                            state.isSearching -> vm.stopSearch()
                            state.showFavorites -> vm.closeFavoritesView()
                            state.categoryMode != null -> vm.exitCategory()
                            canGoUp -> vm.navigateUp()
                            else -> onBackToHome() // 已在存储根目录：回到首页
                        }
                    }) {
                        Icon(
                            if (state.selectionMode) Icons.Filled.Close
                            else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                actions = {
                    if (state.pickMode) {
                        TextButton(
                            onClick = { vm.selectAll() },
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text("全选")
                        }
                        TextButton(
                            onClick = { onPickConfirm(state.selected.toList()) },
                            enabled = state.selected.isNotEmpty(),
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f),
                            ),
                        ) {
                            Text("确定(${state.selected.size})")
                        }
                    } else if (state.selectionMode) {
                        IconButton(onClick = { vm.selectAll() }) {
                            Icon(Icons.Filled.SelectAll, contentDescription = "全选")
                        }
                        IconButton(onClick = { vm.copySelection() }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "复制")
                        }
                        IconButton(onClick = { vm.moveSelection() }) {
                            Icon(Icons.Filled.ContentCut, contentDescription = "剪切")
                        }
                        IconButton(onClick = { vm.showDeleteDialog() }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除")
                        }
                        IconButton(onClick = { vm.showCompressDialog() }) {
                            Icon(Icons.Filled.FolderZip, contentDescription = "压缩")
                        }
                        IconButton(onClick = { onShareSelected(state.selected.toList()) }) {
                            Icon(Icons.Filled.Share, contentDescription = "快传分享")
                        }
                        if (state.selected.size == 1) {
                            val path = state.selected.first()
                            val name = path.substringAfterLast('/')
                            val selectedItem = state.items.find { it.path == path }
                            if (selectedItem != null && !selectedItem.isDirectory) {
                                IconButton(onClick = { onOpenWith(path) }) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "打开方式")
                                }
                            }
                            IconButton(onClick = { vm.showDetails(path) }) {
                                Icon(Icons.Filled.Info, contentDescription = "属性")
                            }
                            IconButton(onClick = { vm.toggleFavoriteByPath(path) }) {
                                Icon(
                                    if (vm.isFavorite(path)) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = "收藏",
                                )
                            }
                            IconButton(onClick = { vm.showRenameDialog(path, name) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "重命名")
                            }
                        }
                    } else {
                        IconButton(onClick = {
                            searchText = ""
                            vm.startSearch()
                        }) {
                            Icon(Icons.Filled.Search, contentDescription = "搜索")
                        }
                        IconButton(onClick = {
                            onViewModeClick(vm, state.viewMode)
                        }) {
                            Icon(
                                if (state.viewMode == ViewMode.LIST) Icons.Filled.GridView else Icons.AutoMirrored.Filled.ViewList,
                                contentDescription = "切换视图",
                            )
                        }
                        IconButton(onClick = { vm.refresh() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                        }
                        Box {
                            IconButton(onClick = { showSortMenuTop = true }) {
                                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "排序")
                            }
                            SortMenu(showSortMenuTop, state, vm, onDismiss = { showSortMenuTop = false })
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("新建文件夹") },
                                    leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                                    onClick = { vm.showNewFolderDialog(); showOverflowMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("新建文件") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null) },
                                    onClick = { vm.showNewFileDialog(); showOverflowMenu = false },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("显示隐藏文件") },
                                    leadingIcon = {
                                        Checkbox(
                                            checked = state.showHidden,
                                            onCheckedChange = null,
                                        )
                                    },
                                    onClick = { vm.toggleShowHidden(); showOverflowMenu = false },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (state.showFavorites) "退出收藏" else "我的收藏") },
                                    leadingIcon = {
                                        Icon(
                                            if (state.showFavorites) Icons.Filled.Star else Icons.Filled.StarBorder,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = { vm.toggleFavoritesView(); showOverflowMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("垃圾清理") },
                                    leadingIcon = { Icon(Icons.Filled.CleaningServices, contentDescription = null) },
                                    onClick = { vm.scanJunk(); showOverflowMenu = false },
                                )
                                DropdownMenuItem(
                                    text = { Text("应用管理") },
                                    leadingIcon = { Icon(Icons.Filled.Apps, contentDescription = null) },
                                    onClick = { onOpenAppManager(); showOverflowMenu = false },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("退出应用") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null) },
                                    onClick = { vm.requestExit(); showOverflowMenu = false },
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            state.clipboard?.let { clip ->
                ExtendedFloatingActionButton(
                    onClick = { vm.paste() },
                    icon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) },
                    text = {
                        Text("粘贴 ${clip.paths.size} 项 (${if (clip.mode == ClipMode.COPY) "复制" else "移动"})")
                    },
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.isSearching) {
                SearchBar(
                    query = searchText,
                    onQueryChange = { searchText = it },
                    onSearch = { vm.performSearch(searchText) },
                    onClear = { searchText = ""; vm.performSearch("") },
                )
            } else if (state.categoryMode != null) {
                CategoryBar(
                    current = state.categoryMode!!,
                    onSelect = { vm.enterCategory(it) },
                    onExit = { vm.exitCategory() },
                )
            } else {
                BreadcrumbBar(breadcrumbs = breadcrumbs, onNavigate = { vm.navigate(it) })
                CategoryBar(
                    current = null,
                    onSelect = { vm.enterCategory(it) },
                    onExit = {},
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 排序状态栏：明确显示当前排序字段、方向与目录优先，点击即可切换排序
            val displayItems = if (state.isSearching) state.searchResults else state.items
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .clickable { showSortMenuBar = true }
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "排序方式",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "${state.sortBy.label} ${if (state.ascending) "↑" else "↓"}${if (state.foldersFirst) " · 目录优先" else ""}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                        )
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    SortMenu(showSortMenuBar, state, vm, onDismiss = { showSortMenuBar = false })
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (state.pickMode) "${displayItems.size} 项 · 选完点右上确定"
                    else "${displayItems.size} 个项目${if (state.selectionMode) " · 长按可多选" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        Text(state.error!!, color = MaterialTheme.colorScheme.error)
                    }
                }
                else -> {
                    if (displayItems.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    if (state.isSearching) Icons.Filled.SearchOff else Icons.Filled.FolderOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(64.dp),
                                    tint = MaterialTheme.colorScheme.outline,
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    if (state.isSearching) "没有匹配的结果" else "此文件夹为空",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        FileList(
                            items = displayItems,
                            viewMode = state.viewMode,
                            selected = state.selected,
                            selectionMode = state.selectionMode,
                            onClick = { vm.onItemClick(it) },
                            onLongClick = {
                                if (state.pickMode) vm.toggleSelection(it.path)
                                else vm.enterSelection(it.path)
                            },
                            onMoreClick = { itemMenu = it },
                        )
                    }
                }
            }
        }
    }

    // 单文件快捷菜单（无需先进入多选模式即可重命名/属性/删除等）
    itemMenu?.let { item ->
        DropdownMenu(expanded = true, onDismissRequest = { itemMenu = null }) {
            DropdownMenuItem(
                text = { Text("重命名") },
                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                onClick = { vm.showRenameDialog(item.path, item.name); itemMenu = null },
            )
            DropdownMenuItem(
                text = { Text("属性") },
                leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                onClick = { vm.showDetails(item.path); itemMenu = null },
            )
            DropdownMenuItem(
                text = { Text(if (vm.isFavorite(item.path)) "取消收藏" else "收藏") },
                leadingIcon = {
                    Icon(
                        if (vm.isFavorite(item.path)) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = null,
                    )
                },
                onClick = { vm.toggleFavoriteByPath(item.path); itemMenu = null },
            )
            if (!item.isDirectory) {
                DropdownMenuItem(
                    text = { Text("打开方式…") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = { onOpenWith(item.path); itemMenu = null },
                )
            }
            DropdownMenuItem(
                text = { Text("快传分享") },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = { onShareSelected(listOf(item.path)); itemMenu = null },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("删除") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = { vm.delete(listOf(item.path)); itemMenu = null },
            )
        }
    }

    // 对话框
    HandleDialog(state, vm, nameInput, onNameChange = { nameInput = it })
    state.details?.let { DetailsDialog(details = it, onClose = { vm.closeDetails() }) }
}

private fun onViewModeClick(vm: FileBrowserViewModel, current: ViewMode) {
    vm.setViewMode(if (current == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST)
}

@Composable
private fun SortMenu(
    show: Boolean,
    state: FileBrowserUiState,
    vm: FileBrowserViewModel,
    onDismiss: () -> Unit,
) {
    DropdownMenu(expanded = show, onDismissRequest = onDismiss) {
        SortBy.entries.forEach { sort ->
            DropdownMenuItem(
                text = { Text(sort.label) },
                onClick = { vm.setSortBy(sort); onDismiss() },
                leadingIcon = {
                    if (state.sortBy == sort) Icon(Icons.Filled.Check, contentDescription = null)
                },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(if (state.ascending) "升序 ↑" else "降序 ↓") },
            onClick = { vm.toggleSortDirection(); onDismiss() },
            leadingIcon = { Icon(Icons.Filled.SwapVert, contentDescription = null) },
        )
        DropdownMenuItem(
            text = { Text("目录优先") },
            onClick = { vm.toggleFoldersFirst(); onDismiss() },
            leadingIcon = {
                Checkbox(checked = state.foldersFirst, onCheckedChange = null)
            },
        )
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("搜索文件名（递归当前目录）") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(onClick = onSearch) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "搜索")
        }
        Spacer(Modifier.width(6.dp))
        IconButton(onClick = onClear) {
            Icon(Icons.Filled.Close, contentDescription = "清空")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileList(
    items: List<FileItem>,
    viewMode: ViewMode,
    selected: Set<String>,
    selectionMode: Boolean,
    onClick: (FileItem) -> Unit,
    onLongClick: (FileItem) -> Unit,
    onMoreClick: (FileItem) -> Unit,
) {
    if (viewMode == ViewMode.LIST) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(items, key = { it.path }) { item ->
                FileRow(
                    item = item,
                    isSelected = item.path in selected,
                    selectionMode = selectionMode,
                    onClick = { onClick(item) },
                    onLongClick = { onLongClick(item) },
                    onMore = { onMoreClick(item) },
                )
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
            items(items, key = { it.path }) { item ->
                FileGridItem(
                    item = item,
                    isSelected = item.path in selected,
                    selectionMode = selectionMode,
                    onClick = { onClick(item) },
                    onLongClick = { onLongClick(item) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FileItem,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit,
) {
    val icon = categoryIcon(item.category)
    val tint = categoryTint(item.category)
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
             else Color.Unspecified
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Checkbox(checked = isSelected, onCheckedChange = { onClick() })
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            if (item.category == FileCategory.IMAGE) {
                ImageThumbnail(item.path, modifier = Modifier.fillMaxSize())
            } else {
                Icon(icon, contentDescription = null, tint = tint)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    if (item.isHidden) append("隐藏 · ")
                    if (item.isDirectory) append("文件夹")
                    else append("${formatSize(item.size)} · ${formatDate(item.lastModified)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (item.isHidden) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (!selectionMode) {
            IconButton(onClick = onMore, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "更多操作",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 70.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridItem(
    item: FileItem,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val icon = categoryIcon(item.category)
    val tint = categoryTint(item.category)
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = Modifier
            .padding(6.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            .then(if (isSelected) Modifier.background(primaryContainerBg()) else Modifier)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            if (item.category == FileCategory.IMAGE) {
                ImageThumbnail(item.path, modifier = Modifier.fillMaxSize())
            } else {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (item.isDirectory) "文件夹" else formatSize(item.size),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun primaryContainerBg() = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)

@Composable
private fun HandleDialog(
    state: FileBrowserUiState,
    vm: FileBrowserViewModel,
    nameInput: String,
    onNameChange: (String) -> Unit,
) {
    when (val dialog = state.confirmDialog) {
        is ConfirmDialog.Delete -> AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("确认删除") },
            text = { Text("确定删除选中的 ${dialog.paths.size} 项吗？此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = { vm.delete(dialog.paths) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
        is ConfirmDialog.Rename -> AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("重命名") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = onNameChange,
                    label = { Text("新名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.rename(dialog.path, nameInput.trim()) }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
        ConfirmDialog.NewFolder, ConfirmDialog.NewFile -> {
            val isFolder = dialog is ConfirmDialog.NewFolder
            AlertDialog(
                onDismissRequest = { vm.dismissDialog() },
                title = { Text(if (isFolder) "新建文件夹" else "新建文件") },
                text = {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = onNameChange,
                        label = { Text(if (isFolder) "文件夹名称" else "文件名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (nameInput.isNotBlank()) {
                            if (isFolder) vm.createFolder(nameInput.trim()) else vm.createFile(nameInput.trim())
                        }
                    }) { Text("创建") }
                },
                dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
            )
        }
        ConfirmDialog.CleanJunk -> AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("确认清理") },
            text = { Text("确定删除选中的 ${state.junk.selected.size} 个垃圾文件吗？此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = { vm.cleanSelectedJunk() }) {
                    Text("清理", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
        is ConfirmDialog.Compress -> AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("压缩为 ZIP") },
            text = {
                Column {
                    Text("将选中的 ${dialog.paths.size} 项压缩到当前目录，名称：")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = onNameChange,
                        label = { Text("压缩包名称") },
                        suffix = { Text(".zip") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (nameInput.isNotBlank()) vm.compress(dialog.paths, nameInput.trim())
                }) { Text("压缩") }
            },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
        is ConfirmDialog.Extract -> AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("解压压缩包") },
            text = { Text("将「${dialog.zipPath.substringAfterLast('/')}」中的文件解压到当前目录吗？同名文件会自动改名，不会覆盖。") },
            confirmButton = { TextButton(onClick = { vm.extract(dialog.zipPath) }) { Text("解压") } },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
        ConfirmDialog.Exit -> AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("退出 ES Lite") },
            text = { Text("确定要退出应用吗？") },
            confirmButton = { TextButton(onClick = { vm.confirmExit() }) { Text("退出") } },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
        null -> {}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryBar(
    current: FileCategory?,
    onSelect: (FileCategory) -> Unit,
    onExit: () -> Unit,
) {
    val categories = listOf(
        FileCategory.IMAGE to "图片",
        FileCategory.VIDEO to "视频",
        FileCategory.AUDIO to "音乐",
        FileCategory.DOCUMENT to "文档",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = current == null,
            onClick = onExit,
            label = { Text("全部文件") },
            leadingIcon = {
                Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
            },
        )
        Spacer(Modifier.width(6.dp))
        categories.forEach { (cat, label) ->
            FilterChip(
                selected = current == cat,
                onClick = { onSelect(cat) },
                label = { Text(label) },
            )
            Spacer(Modifier.width(6.dp))
        }
    }
}

@Composable
private fun BreadcrumbBar(breadcrumbs: List<Pair<String, String>>, onNavigate: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        breadcrumbs.forEachIndexed { index, (path, label) ->
            if (index > 0) Icon(Icons.Filled.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            val isLast = index == breadcrumbs.lastIndex
            Text(
                text = label,
                color = if (isLast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !isLast) { onNavigate(path) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun categoryTint(category: FileCategory) = when (category) {
    FileCategory.FOLDER -> Color(0xFFFFA726)
    FileCategory.IMAGE -> Color(0xFFE53935)
    FileCategory.VIDEO -> Color(0xFF8E24AA)
    FileCategory.AUDIO -> Color(0xFF00897B)
    FileCategory.DOCUMENT -> Color(0xFF1E88E5)
    FileCategory.ARCHIVE -> Color(0xFF6D4C41)
    FileCategory.APK -> Color(0xFF43A047)
    FileCategory.OTHER -> Color(0xFF78909C)
}

/** 文件属性详情弹窗（extraLine 用于附加图片分辨率等额外信息） */
@Composable
internal fun DetailsDialog(details: FileDetails, onClose: () -> Unit, extraLine: String? = null) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("文件属性") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                InfoRow("名称", details.name)
                InfoRow("类型", when {
                    details.isDirectory -> "文件夹（${details.childCount} 项）"
                    else -> details.category.name
                })
                if (!details.isDirectory) InfoRow("大小", formatSize(details.size))
                if (extraLine != null) InfoRow("分辨率", extraLine)
                InfoRow("修改时间", formatDate(details.lastModified))
                InfoRow("位置", details.parent)
                InfoRow("权限", buildString {
                    append(if (details.canRead) "r" else "-")
                    append(if (details.canWrite) "w" else "-")
                    append(if (details.canExecute) "x" else "-")
                })
                Spacer(Modifier.height(8.dp))
                Text("完整路径：${details.path}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("关闭") } },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.3f))
        Text(value, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(0.7f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** 垃圾清理界面 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JunkCleanScreen(state: JunkState, confirmDialog: ConfirmDialog?, vm: FileBrowserViewModel) {
    // 清理确认框必须在本覆盖层内渲染：本屏 return 后外层 HandleDialog 不会执行
    if (confirmDialog is ConfirmDialog.CleanJunk) {
        AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("确认清理") },
            text = { Text("确定删除选中的 ${state.selected.size} 个垃圾文件吗？此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = { vm.cleanSelectedJunk() }) {
                    Text("清理", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("垃圾清理") },
                navigationIcon = {
                    IconButton(onClick = { vm.closeJunk() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.scanning -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("正在扫描垃圾文件...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state.result == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("未扫描到垃圾文件")
            }
            else -> {
                val result = state.result!!
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if (result.items.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.CleaningServices, contentDescription = null,
                                    modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(12.dp))
                                Text("没有发现垃圾文件", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("发现 ${result.items.size} 个文件 · ${formatSize(result.totalSize)}")
                            TextButton(onClick = {
                                val all = result.items.map { it.path }.toSet()
                                val allSelected = state.selected.size == all.size
                                result.items.forEach {
                                    if ((it.path in state.selected) == allSelected) vm.toggleJunkSelection(it.path)
                                }
                            }) {
                                Text(if (state.selected.size == result.items.size) "取消全选" else "全选")
                            }
                        }
                        LazyColumn(Modifier.weight(1f)) {
                            items(result.items, key = { it.path }) { item ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { vm.toggleJunkSelection(item.path) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = item.path in state.selected, onCheckedChange = null)
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(formatSize(item.size), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = { vm.showCleanJunkDialog() },
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            enabled = state.selected.isNotEmpty(),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("清理选中 (${state.selected.size})")
                        }
                    }
                }
            }
        }
    }
}

/** ZIP 压缩包内容预览 / 解压入口 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArchiveScreen(state: ArchiveState, confirmDialog: ConfirmDialog?, vm: FileBrowserViewModel) {
    if (confirmDialog is ConfirmDialog.Extract) {
        AlertDialog(
            onDismissRequest = { vm.dismissDialog() },
            title = { Text("解压压缩包") },
            text = { Text("将「${state.zipPath.substringAfterLast('/')}」中的文件解压到当前目录吗？同名文件会自动改名，不会覆盖。") },
            confirmButton = { TextButton(onClick = { vm.extract(state.zipPath) }) { Text("解压") } },
            dismissButton = { TextButton(onClick = { vm.dismissDialog() }) { Text("取消") } },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("压缩包内容") },
                navigationIcon = {
                    IconButton(onClick = { vm.closeArchive() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (!state.isLoading && state.entries.isNotEmpty()) {
                        IconButton(onClick = { vm.showExtractDialog() }) {
                            Icon(Icons.Filled.Unarchive, contentDescription = "解压到当前目录")
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!state.isLoading && state.entries.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { vm.showExtractDialog() },
                    icon = { Icon(Icons.Filled.Unarchive, contentDescription = null) },
                    text = { Text("解压到当前目录") },
                )
            }
        },
    ) { padding ->
        when {
            state.isLoading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("正在读取压缩包...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state.entries.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("压缩包为空或无法读取")
            }
            else -> {
                Column(Modifier.fillMaxSize().padding(padding)) {
                    val files = state.entries.count { !it.isDirectory }
                    val dirs = state.entries.size - files
                    Text(
                        "共 ${state.entries.size} 项 · $files 个文件 · $dirs 个文件夹",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    HorizontalDivider()
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(state.entries, key = { it.name }) { entry ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.Description,
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) Color(0xFFFFA726) else MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!entry.isDirectory) {
                                        Text(formatSize(entry.size), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 56.dp))
                        }
                    }
                }
            }
        }
    }
}
