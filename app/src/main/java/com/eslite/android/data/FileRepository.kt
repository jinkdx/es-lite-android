package com.eslite.android.data

import android.os.Environment
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 内置文本编辑器可安全打开的最大文件（2 MB），超过则拒绝读取以防 OOM 闪退 */
internal const val MAX_TEXT_BYTES: Long = 2L * 1024 * 1024

/** 文件大小是否超过内置文本编辑器可安全读取的上限 */
internal fun isTextTooLarge(sizeBytes: Long): Boolean = sizeBytes > MAX_TEXT_BYTES

/** 文件操作结果 */
sealed class OpResult<out T> {
    data class Success<out T>(val data: T) : OpResult<T>()
    data class Failure(val message: String) : OpResult<Nothing>()
}

/** 文件属性详情 */
data class FileDetails(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val canRead: Boolean,
    val canWrite: Boolean,
    val canExecute: Boolean,
    val parent: String,
    val category: FileCategory,
    val childCount: Int,
)

/** 垃圾扫描结果 */
data class JunkScanResult(val items: List<FileItem>, val totalSize: Long)

/** 首页聚合数据：各分类文件数 + 最近修改的文件 */
data class HomeSummary(
    val categoryCounts: Map<FileCategory, Int>,
    val recentFiles: List<FileItem>,
)

/** ZIP 压缩包内的条目 */
data class ZipEntryInfo(
    val name: String,
    val size: Long,
    val isDirectory: Boolean,
)

/** 文件系统访问层：列目录、导航、增删改查、搜索 */
class FileRepository {

    /** 内部存储根 */
    fun storageRoot(): File = Environment.getExternalStorageDirectory()

    /** 默认起始路径 */
    fun defaultPath(): String = storageRoot().absolutePath

    fun exists(path: String): Boolean = File(path).exists()

    /** 列出目录下所有条目，目录在前，按指定字段排序；showHidden=false 时过滤点开头的隐藏文件 */
    fun list(path: String, sortBy: SortBy, ascending: Boolean, showHidden: Boolean = false): List<FileItem> {
        val dir = File(path)
        var files = dir.listFiles()?.map { FileItem.from(it) } ?: emptyList()
        if (!showHidden) files = files.filterNot { it.isHidden }
        val cmp = comparatorFor(sortBy, ascending)
        return files.sortedWith(compareBy<FileItem> { !it.isDirectory }.then(cmp))
    }

    /** 按分类递归聚合内部存储中的所有文件（如所有图片），上限 500 条 */
    fun listByCategory(
        category: FileCategory,
        sortBy: SortBy,
        ascending: Boolean,
        showHidden: Boolean = false,
    ): List<FileItem> {
        val result = mutableListOf<FileItem>()
        fun walk(dir: File) {
            if (result.size >= 500) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (result.size >= 500) return
                if (!showHidden && child.name.startsWith(".")) continue
                val item = FileItem.from(child)
                if (item.category == category) result += item
                if (child.isDirectory) walk(child)
            }
        }
        walk(storageRoot())
        return result.sortedWith(comparatorFor(sortBy, ascending))
    }

    private fun comparatorFor(sortBy: SortBy, ascending: Boolean): Comparator<FileItem> {
        val base = when (sortBy) {
            SortBy.NAME -> compareBy<FileItem> { it.name.lowercase() }
            SortBy.SIZE -> compareBy<FileItem> { it.size }
            SortBy.MODIFIED -> compareBy<FileItem> { it.lastModified }
            SortBy.TYPE -> compareBy<FileItem> { it.category.name }
        }
        return if (ascending) base else base.reversed()
    }

    /** 上级路径；已到存储根返回 null（此时应按系统返回键退出应用） */
    fun parentOf(path: String): String? {
        val root = storageRoot().absolutePath
        // 已在根目录时没有上级，避免 canGoUp 永远为 true 导致返回键无法退出
        if (path == root) return null
        val parent = File(path).parentFile ?: return null
        // 父目录比根还浅时不再上溯；等于根时正常返回根
        return if (parent.absolutePath.length < root.length) null else parent.absolutePath
    }

    /** 生成面包屑：从存储根到当前路径 */
    fun breadcrumbs(path: String): List<Pair<String, String>> {
        val root = storageRoot().absolutePath
        val result = mutableListOf(root to "内部存储")
        if (path == root || !path.startsWith(root)) return result
        val relative = path.removePrefix(root).trimStart(File.separatorChar)
        var acc = root
        relative.split(File.separatorChar).filter { it.isNotEmpty() }.forEach { seg ->
            acc += File.separator + seg
            result += acc to seg
        }
        return result
    }

    fun canWrite(path: String): Boolean = File(path).canWrite()

    // ------------------------------------------------------------------
    // 增删改
    // ------------------------------------------------------------------

    /** 新建文件夹，重名时自动加 (2)(3) 后缀，返回最终路径 */
    fun mkdir(parent: String, name: String): OpResult<String> = runCatchingIO {
        val dir = File(parent)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法访问父目录")
        val target = uniquePath(File(dir, name))
        if (!target.mkdir()) throw IOException("创建文件夹失败")
        target.absolutePath
    }

    /** 新建空文件 */
    fun createFile(parent: String, name: String): OpResult<String> = runCatchingIO {
        val dir = File(parent)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法访问父目录")
        val target = uniquePath(File(dir, name))
        if (!target.createNewFile()) throw IOException("创建文件失败")
        target.absolutePath
    }

    /** 重命名（同目录内），renameTo 失败时退回 NIO move / 复制+删除 */
    fun rename(path: String, newName: String): OpResult<String> = runCatchingIO {
        if (newName.isBlank()) throw IOException("名称不能为空")
        if (newName.contains(File.separatorChar) || newName.contains('/')) throw IOException("名称不能包含路径分隔符")
        val src = File(path)
        if (!src.exists()) throw IOException("文件不存在")
        if (newName == src.name) return@runCatchingIO src.absolutePath
        val target = File(src.parentFile, newName)
        if (target.exists()) throw IOException("同名文件已存在")
        if (!src.renameTo(target)) {
            runCatching { java.nio.file.Files.move(src.toPath(), target.toPath()) }
                .onFailure {
                    if (src.isDirectory) throw IOException("重命名失败（可能权限不足）")
                    src.copyTo(target)
                    if (!src.delete()) throw IOException("重命名失败：已复制但无法删除原文件")
                }
        }
        target.absolutePath
    }

    /** 删除文件或目录（目录递归删除） */
    fun delete(path: String): OpResult<Unit> = runCatchingIO {
        val file = File(path)
        when {
            !file.exists() -> Unit
            file.isDirectory -> if (!file.deleteRecursively()) throw IOException("删除文件夹失败")
            else -> if (!file.delete()) throw IOException("删除文件失败")
        }
    }

    /** 批量删除，返回成功数量 */
    fun deleteAll(paths: List<String>): OpResult<Int> = runCatchingIO {
        var count = 0
        paths.forEach { path ->
            val file = File(path)
            val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
            if (ok) count++
        }
        count
    }

    /** 复制单个文件或整个目录到目标目录，返回新路径 */
    fun copy(srcPath: String, destDirPath: String): OpResult<String> = runCatchingIO {
        val src = File(srcPath)
        val destDir = File(destDirPath)
        if (!src.exists()) throw IOException("源不存在")
        if (!destDir.exists() && !destDir.mkdirs()) throw IOException("目标目录不可访问")
        if (src.absolutePath == destDir.absolutePath || destDir.absolutePath.startsWith(src.absolutePath + File.separator)) {
            throw IOException("不能把文件夹复制到它自己内部")
        }
        val target = uniquePath(File(destDir, src.name))
        if (src.isDirectory) copyRecursively(src, target) else copyFile(src, target)
        target.absolutePath
    }

    /** 移动：先尝试 renameTo（同分区瞬时），失败则复制后删除 */
    fun move(srcPath: String, destDirPath: String): OpResult<String> = runCatchingIO {
        val src = File(srcPath)
        val destDir = File(destDirPath)
        if (!src.exists()) throw IOException("源不存在")
        if (!destDir.exists() && !destDir.mkdirs()) throw IOException("目标目录不可访问")
        if (src.absolutePath == destDir.absolutePath || destDir.absolutePath.startsWith(src.absolutePath + File.separator)) {
            throw IOException("不能把文件夹移动到它自己内部")
        }
        val target = uniquePath(File(destDir, src.name))
        if (src.renameTo(target)) return@runCatchingIO target.absolutePath
        // 跨分区或 rename 失败：复制 + 删除源
        if (src.isDirectory) copyRecursively(src, target) else copyFile(src, target)
        val removed = if (src.isDirectory) src.deleteRecursively() else src.delete()
        if (!removed) throw IOException("已复制但删除源失败")
        target.absolutePath
    }

    /** 批量复制/移动到目标目录，返回成功数量 */
    fun copyAll(paths: List<String>, destDir: String, move: Boolean): OpResult<Int> = runCatchingIO {
        var count = 0
        paths.forEach { path ->
            val r = if (move) move(path, destDir) else copy(path, destDir)
            if (r is OpResult.Success) count++
        }
        count
    }

    /** 递归搜索文件名（不区分大小写），限制返回 500 条 */
    fun search(keyword: String, startPath: String, showHidden: Boolean = false): OpResult<List<FileItem>> = runCatchingIO {
        if (keyword.isBlank()) return@runCatchingIO emptyList()
        val q = keyword.trim().lowercase()
        val result = mutableListOf<FileItem>()
        fun walk(dir: File) {
            if (result.size >= 500) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (result.size >= 500) return
                if (!showHidden && child.name.startsWith(".")) continue
                if (child.name.lowercase().contains(q)) result += FileItem.from(child)
                if (child.isDirectory) walk(child)
            }
        }
        walk(File(startPath))
        result
    }

    /** 读取文本文件内容 */
    fun readText(path: String): OpResult<String> = runCatchingIO {
        val file = File(path)
        if (isTextTooLarge(file.length())) {
            throw IOException("文件超过 ${MAX_TEXT_BYTES / 1024 / 1024} MB，无法用内置编辑器打开，请用「打开方式」交给其他应用")
        }
        file.readText(Charsets.UTF_8)
    }

    /** 写入文本内容 */
    fun writeText(path: String, content: String): OpResult<Unit> = runCatchingIO {
        File(path).writeText(content, Charsets.UTF_8)
    }

    /** 文件属性详情 */
    fun details(path: String): OpResult<FileDetails> = runCatchingIO {
        val f = File(path)
        if (!f.exists()) throw IOException("文件不存在")
        FileDetails(
            path = f.absolutePath,
            name = f.name,
            isDirectory = f.isDirectory,
            size = if (f.isDirectory) 0L else f.length(),
            lastModified = f.lastModified(),
            canRead = f.canRead(),
            canWrite = f.canWrite(),
            canExecute = f.canExecute(),
            parent = f.parentFile?.absolutePath ?: "-",
            category = FileItem.from(f).category,
            childCount = if (f.isDirectory) (f.listFiles()?.size ?: 0) else 0,
        )
    }

    /** 垃圾文件扫描：临时文件、日志、崩溃堆栈、空目录缓存，返回可清理项 */
    fun scanJunk(): OpResult<JunkScanResult> = runCatchingIO {
        val root = storageRoot()
        val found = mutableListOf<FileItem>()
        val junkExt = setOf("tmp", "temp", "log", "bak", "old", "gc", "trace")
        val junkNames = setOf(".DS_Store", "thumbs.db", "Thumbs.db")
        var visited = 0
        fun walk(dir: File, depth: Int) {
            if (depth > 5 || visited > 6000) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                visited++
                if (visited > 6000) return
                if (child.isDirectory) {
                    // 跳过常见应用私有/系统目录，避免误扫
                    val name = child.name
                    if (name == "Android" || name == ".android_secure") continue
                    walk(child, depth + 1)
                } else {
                    val ext = child.extension.lowercase()
                    val isJunk = ext in junkExt || child.name in junkNames ||
                        child.name.startsWith(".") && (child.name.endsWith(".tmp") || child.name.endsWith(".swp"))
                    if (isJunk && child.length() < 200L * 1024 * 1024) {
                        found += FileItem.from(child)
                    }
                }
            }
        }
        walk(root, 0)
        JunkScanResult(items = found, totalSize = found.sumOf { it.size })
    }

    // ------------------------------------------------------------------
    // 首页聚合
    // ------------------------------------------------------------------

    /** 存储用量：总容量 / 已用 / 可用（基于内部存储根所在分区） */
    fun storageUsage(): Triple<Long, Long, Long> = runCatching {
        val stat = android.os.StatFs(storageRoot().absolutePath)
        val total = stat.blockCountLong * stat.blockSizeLong
        val available = stat.availableBlocksLong * stat.blockSizeLong
        Triple(total, total - available, available)
    }.getOrDefault(Triple(0L, 0L, 0L))

    /**
     * 首页聚合数据：各分类文件数与最近修改的文件。
     * 复用统一遍历，限制深度与数量，跳过系统私有目录，避免卡顿。
     */
    fun homeSummary(recentLimit: Int = 8): HomeSummary {
        val counts = mutableMapOf<FileCategory, Int>()
        val recent = mutableListOf<FileItem>()
        var visited = 0
        val skipDirs = setOf("Android", ".android_secure")
        fun walk(dir: File, depth: Int) {
            if (depth > 5 || visited > 8000) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                visited++
                if (visited > 8000) return
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (child.name in skipDirs) continue
                    walk(child, depth + 1)
                } else {
                    val item = FileItem.from(child)
                    counts[item.category] = (counts[item.category] ?: 0) + 1
                    recent += item
                }
            }
        }
        walk(storageRoot(), 0)
        val topRecent = recent.sortedByDescending { it.lastModified }.take(recentLimit)
        return HomeSummary(counts.toMap(), topRecent)
    }

    // ------------------------------------------------------------------
    // ZIP 压缩 / 解压
    // ------------------------------------------------------------------

    /**
     * 把若干文件或目录压缩为一个 ZIP。
     * ZIP 内以每个源条目的文件名为顶层名称；目录递归写入并保留层级。
     * 返回生成的 ZIP 路径。
     */
    fun compress(sourcePaths: List<String>, zipPath: String): OpResult<String> = runCatchingIO {
        val out = File(zipPath)
        out.parentFile?.let { if (!it.exists() && !it.mkdirs()) throw IOException("无法创建目标目录") }
        val usedNames = mutableSetOf<String>()
        ZipOutputStream(FileOutputStream(out)).use { zos ->
            sourcePaths.forEach { srcPath ->
                val src = File(srcPath)
                if (!src.exists()) return@forEach
                val topName = uniqueEntryName(src.name, usedNames)
                if (src.isDirectory) {
                    writeDirEntry(zos, src, topName)
                } else {
                    writeFileEntry(zos, src, topName)
                }
            }
        }
        out.absolutePath
    }

    /** 列出 ZIP 内条目（最多 500 条） */
    fun listZipEntries(zipPath: String, limit: Int = 500): OpResult<List<ZipEntryInfo>> = runCatchingIO {
        ZipFile(zipPath).use { zip ->
            val result = mutableListOf<ZipEntryInfo>()
            val entries = zip.entries()
            while (entries.hasMoreElements() && result.size < limit) {
                val e = entries.nextElement()
                result += ZipEntryInfo(
                    name = e.name,
                    size = if (e.isDirectory) 0L else e.size,
                    isDirectory = e.isDirectory,
                )
            }
            result
        }
    }

    /**
     * 解压 ZIP 到指定目录，返回写入的文件数。
     * 含 Zip Slip 防护：拒绝任何逃出目标目录的条目；对已存在文件追加 (2) 避免覆盖。
     */
    fun extract(zipPath: String, destDirPath: String): OpResult<Int> = runCatchingIO {
        val destDir = File(destDirPath)
        if (!destDir.exists() && !destDir.mkdirs()) throw IOException("无法创建解压目录")
        val canonicalDest = destDir.canonicalPath
        var count = 0
        ZipFile(zipPath).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                val entryName = e.name
                val target = File(destDir, entryName)

                // Zip Slip 防护：条目解析后必须仍在目标目录内
                val canonicalTarget = target.canonicalPath
                if (canonicalTarget != canonicalDest && !canonicalTarget.startsWith(canonicalDest + File.separator)) {
                    throw IOException("压缩包含不安全路径，已阻止：$entryName")
                }
                if (e.isDirectory) {
                    if (!target.exists() && !target.mkdirs()) throw IOException("创建目录失败：$entryName")
                    continue
                }
                target.parentFile?.let { if (!it.exists() && !it.mkdirs()) throw IOException("创建父目录失败") }
                val finalTarget = uniquePath(target)
                zip.getInputStream(e).use { input ->
                    FileOutputStream(finalTarget).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                count++
            }
        }
        count
    }

    /**
     * 读取 ZIP/APK 内某个文本条目的内容（用于查看应用包内文本资源）。
     * 限制读取大小，避免超大文件导致 OOM；非文本或超限返回失败。
     */
    fun readZipEntryText(zipPath: String, entryName: String, maxBytes: Long = 1024L * 1024L): OpResult<String> = runCatchingIO {
        ZipFile(zipPath).use { zip ->
            val entry = zip.getEntry(entryName) ?: throw IOException("条目不存在：$entryName")
            if (entry.isDirectory) throw IOException("这是一个文件夹")
            if (entry.size > maxBytes) throw IOException("文件过大（${entry.size / 1024} KB），超过 1 MB 无法预览")
            zip.getInputStream(entry).use { input ->
                val bytes = input.readBytes()
                String(bytes, Charsets.UTF_8)
            }
        }
    }

    /** 目录条目名去重：重名时加 (2)(3) */
    private fun uniqueEntryName(name: String, used: MutableSet<String>): String {
        if (used.add(name)) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 2
        while (true) {
            val candidate = "$base ($i)$ext"
            if (used.add(candidate)) return candidate
            i++
        }
    }

    private fun writeDirEntry(zos: ZipOutputStream, dir: File, entryName: String) {
        zos.putNextEntry(ZipEntry("$entryName/"))
        zos.closeEntry()
        dir.listFiles()?.sortedBy { it.name }?.forEach { child ->
            val childEntry = "$entryName/${child.name}"
            if (child.isDirectory) writeDirEntry(zos, child, childEntry) else writeFileEntry(zos, child, childEntry)
        }
    }

    private fun writeFileEntry(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { it.copyTo(zos, bufferSize = 64 * 1024) }
        zos.closeEntry()
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    /** 若目标已存在，追加 (2)(3) 生成唯一路径 */
    private fun uniquePath(target: File): File {
        if (!target.exists()) return target
        val name = target.nameWithoutExtension
        val ext = target.extension
        var i = 2
        while (true) {
            val candidate = if (ext.isEmpty()) File(target.parentFile, "$name ($i)")
                            else File(target.parentFile, "$name ($i).$ext")
            if (!candidate.exists()) return candidate
            i++
        }
    }

    private fun copyFile(src: File, dst: File) {
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }
    }

    private fun copyRecursively(srcDir: File, dstDir: File) {
        if (!dstDir.mkdirs() && !dstDir.exists()) throw IOException("创建目录失败: ${dstDir.name}")
        srcDir.listFiles()?.forEach { child ->
            val target = File(dstDir, child.name)
            if (child.isDirectory) copyRecursively(child, target) else copyFile(child, target)
        }
    }

    private inline fun <T> runCatchingIO(block: () -> T): OpResult<T> = try {
        OpResult.Success(block())
    } catch (e: IOException) {
        OpResult.Failure(e.message ?: "操作失败")
    } catch (e: SecurityException) {
        OpResult.Failure("权限不足：${e.message ?: "无访问权限"}")
    } catch (e: Exception) {
        OpResult.Failure(e.message ?: "未知错误")
    }
}
