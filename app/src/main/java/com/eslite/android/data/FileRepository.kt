package com.eslite.android.data

import java.io.File

/** 文件系统访问层：负责列目录、排序、路径导航 */
class FileRepository {

    /** 可用的根目录（内部存储根） */
    fun storageRoot(): File = android.os.Environment.getExternalStorageDirectory()

    /** 默认起始路径：优先内部存储根 */
    fun defaultPath(): String = storageRoot().absolutePath

    /** 列出目录下所有条目，目录在前，按指定字段排序 */
    fun list(path: String, sortBy: SortBy, ascending: Boolean): List<FileItem> {
        val dir = File(path)
        val files = dir.listFiles()?.map { FileItem.from(it) } ?: emptyList()
        val comparator = compareBy<FileItem> { !it.isDirectory }.then(
            when (sortBy) {
                SortBy.NAME -> compareBy<FileItem> { it.name.lowercase() }
                SortBy.SIZE -> compareBy<FileItem> { it.size }
                SortBy.MODIFIED -> compareBy<FileItem> { it.lastModified }
                SortBy.TYPE -> compareBy<FileItem> { it.category.name }
            }
        )
        val sorted = files.sortedWith(comparator)
        return if (ascending) sorted else sorted.sortedWith(
            compareBy<FileItem> { !it.isDirectory }.then(
                when (sortBy) {
                    SortBy.NAME -> compareByDescending<FileItem> { it.name.lowercase() }
                    SortBy.SIZE -> compareByDescending<FileItem> { it.size }
                    SortBy.MODIFIED -> compareByDescending<FileItem> { it.lastModified }
                    SortBy.TYPE -> compareByDescending<FileItem> { it.category.name }
                }
            )
        )
    }

    /** 上级路径；到根返回 null */
    fun parentOf(path: String): String? {
        val file = File(path)
        val parent = file.parentFile ?: return null
        // 不允许跳到存储根之上
        val root = storageRoot().absolutePath
        return if (parent.absolutePath.length < root.length) root else parent.absolutePath
    }

    /** 生成面包屑：从存储根到当前路径 */
    fun breadcrumbs(path: String): List<Pair<String, String>> {
        val root = storageRoot().absolutePath
        val result = mutableListOf<Pair<String, String>>()
        result += root to "内部存储"
        if (path == root || !path.startsWith(root)) return result
        val relative = path.removePrefix(root).trimStart(File.separatorChar)
        var acc = root
        relative.split(File.separatorChar).filter { it.isNotEmpty() }.forEach { seg ->
            acc += File.separator + seg
            result += acc to seg
        }
        return result
    }

    /** 可写检测 */
    fun canWrite(path: String): Boolean = File(path).canWrite()
}
