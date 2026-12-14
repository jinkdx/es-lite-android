package com.eslite.android.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eslite.android.data.FileCategory
import com.eslite.android.data.FileItem
import com.eslite.android.ui.browser.categoryIcon
import com.eslite.android.util.formatDate
import com.eslite.android.util.formatSize

/** 首页聚合界面：存储概览 + 分类入口 + 最近文件 + 工具入口 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenRecent: (FileItem) -> Unit,
    onOpenJunk: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenTransfer: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(20.dp))
        Text("ES Lite", style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary)
        Text("无广告 · 本地文件管理", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))

        StorageCard(state)

        Spacer(Modifier.height(20.dp))
        SectionTitle("分类浏览")
        Spacer(Modifier.height(10.dp))
        CategoryGrid(state.summary.categoryCounts, onOpenCategory)

        Spacer(Modifier.height(20.dp))
        SectionTitle("快捷工具")
        Spacer(Modifier.height(10.dp))
        ToolRow(
            onJunk = onOpenJunk,
            onApps = onOpenApps,
            onFavorites = onOpenFavorites,
            onTransfer = onOpenTransfer,
            appCount = state.appCount,
            favoriteCount = state.favoriteCount,
        )

        Spacer(Modifier.height(20.dp))
        SectionTitle("最近文件")
        Spacer(Modifier.height(10.dp))
        RecentFiles(state.summary.recentFiles, state.isLoading, onOpenRecent)

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun StorageCard(state: HomeUiState) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Storage, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(8.dp))
                Text("内部存储", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(12.dp))
            val usedPct = if (state.storageTotal > 0) {
                state.storageUsed.toFloat() / state.storageTotal.toFloat()
            } else 0f
            LinearProgressIndicator(
                progress = { usedPct.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("已用 ${formatSize(state.storageUsed)}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("可用 ${formatSize(state.storageFree)} / ${formatSize(state.storageTotal)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

private data class CategoryDef(val category: FileCategory, val label: String)

private val HOME_CATEGORIES = listOf(
    CategoryDef(FileCategory.IMAGE, "图片"),
    CategoryDef(FileCategory.VIDEO, "视频"),
    CategoryDef(FileCategory.AUDIO, "音乐"),
    CategoryDef(FileCategory.DOCUMENT, "文档"),
    CategoryDef(FileCategory.APK, "安装包"),
    CategoryDef(FileCategory.ARCHIVE, "压缩包"),
)

@Composable
private fun CategoryGrid(
    counts: Map<FileCategory, Int>,
    onOpenCategory: (FileCategory) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HOME_CATEGORIES.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { def ->
                    Card(
                        Modifier.weight(1f).clickable { onOpenCategory(def.category) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(categoryIcon(def.category), contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(def.label, style = MaterialTheme.typography.labelMedium)
                            Text("${counts[def.category] ?: 0} 个",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolRow(
    onJunk: () -> Unit,
    onApps: () -> Unit,
    onFavorites: () -> Unit,
    onTransfer: () -> Unit,
    appCount: Int,
    favoriteCount: Int,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolCard("垃圾清理", Icons.Filled.CleaningServices, Modifier.weight(1f), onJunk, null)
            ToolCard("应用管理", Icons.Filled.Apps, Modifier.weight(1f), onApps,
                if (appCount > 0) "$appCount 个" else null)
            ToolCard("我的收藏", Icons.Filled.Favorite, Modifier.weight(1f), onFavorites,
                if (favoriteCount > 0) "$favoriteCount 项" else null)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolCard("快传", Icons.Filled.SwapHoriz, Modifier.weight(1f), onTransfer, "免流量")
        }
    }
}

@Composable
private fun ToolCard(
    label: String,
    icon: ImageVector,
    modifier: Modifier,
    onClick: () -> Unit,
    badge: String?,
) {
    Card(modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
            if (badge != null) {
                Text(badge, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RecentFiles(
    files: List<FileItem>,
    isLoading: Boolean,
    onOpenRecent: (FileItem) -> Unit,
) {
    Card(Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        when {
            isLoading -> Box(Modifier.fillMaxWidth().height(100.dp),
                contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            }
            files.isEmpty() -> Box(Modifier.fillMaxWidth().height(80.dp),
                contentAlignment = Alignment.Center) {
                Text("暂无文件", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                files.forEachIndexed { index, item ->
                    if (index > 0) {
                        androidx.compose.material3.HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenRecent(item) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(categoryIcon(item.category), contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatSize(item.size)} · ${formatDate(item.lastModified)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
