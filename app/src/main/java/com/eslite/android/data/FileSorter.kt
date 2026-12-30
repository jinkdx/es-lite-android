package com.eslite.android.data

/**
 * 文件列表统一排序：目录优先与字段/升降序解耦，供目录、分类、收藏、搜索共用。
 * 次关键字按名称排序，保证同大小/同时间条目顺序稳定。
 */
object FileSorter {
    fun comparator(
        sortBy: SortBy,
        ascending: Boolean,
        foldersFirst: Boolean = true,
    ): Comparator<FileItem> {
        val base: Comparator<FileItem> = when (sortBy) {
            SortBy.NAME -> compareBy<FileItem> { it.name.lowercase() }.thenBy { it.name }
            SortBy.SIZE -> compareBy<FileItem> { it.size }.thenBy { it.name.lowercase() }
            SortBy.MODIFIED -> compareBy<FileItem> { it.lastModified }.thenBy { it.name.lowercase() }
            SortBy.TYPE -> compareBy<FileItem> { it.category.name }.thenBy { it.name.lowercase() }
        }
        val ordered = if (ascending) base else base.reversed()
        val dirGroup: Comparator<FileItem> =
            if (foldersFirst) compareBy<FileItem> { !it.isDirectory }
            else compareBy<FileItem> { 0 }
        return dirGroup.then(ordered)
    }

    fun sort(
        items: List<FileItem>,
        sortBy: SortBy,
        ascending: Boolean,
        foldersFirst: Boolean = true,
    ): List<FileItem> = items.sortedWith(comparator(sortBy, ascending, foldersFirst))
}
