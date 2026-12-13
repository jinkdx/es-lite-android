package com.eslite.android.data

import java.io.File

/** 文件分类，用于图标与后续分类视图 */
enum class FileCategory {
    FOLDER, IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APK, OTHER
}

/** 排序字段 */
enum class SortBy(val label: String) {
    NAME("名称"), SIZE("大小"), MODIFIED("时间"), TYPE("类型")
}

/** 视图模式 */
enum class ViewMode { LIST, GRID }

/** 一个文件/目录条目 */
data class FileItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
) {
    val extension: String
        get() = if (isDirectory || name.indexOf('.') <= 0) "" else name.substringAfterLast('.').lowercase()

    val category: FileCategory
        get() {
            if (isDirectory) return FileCategory.FOLDER
            return when (extension) {
                in IMAGE_EXTS -> FileCategory.IMAGE
                in VIDEO_EXTS -> FileCategory.VIDEO
                in AUDIO_EXTS -> FileCategory.AUDIO
                in DOC_EXTS -> FileCategory.DOCUMENT
                in ARCHIVE_EXTS -> FileCategory.ARCHIVE
                "apk", "xapk" -> FileCategory.APK
                else -> FileCategory.OTHER
            }
        }

    /** 是否隐藏文件（以 . 开头） */
    val isHidden: Boolean get() = name.startsWith(".")

    /** 是否可用内置文本编辑器打开 */
    val isTextEditable: Boolean get() = !isDirectory && extension in TEXT_EXTS

    companion object {
        val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic")
        val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm")
        val AUDIO_EXTS = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "wma")
        val DOC_EXTS = setOf("txt", "md", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv")
        val ARCHIVE_EXTS = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
        val TEXT_EXTS = setOf(
            "txt", "md", "json", "xml", "yaml", "yml", "ini", "cfg", "conf", "properties",
            "java", "kt", "kts", "py", "js", "ts", "html", "htm", "css", "sh", "bat", "log", "csv"
        )

        fun from(file: File) = FileItem(
            name = file.name,
            path = file.absolutePath,
            isDirectory = file.isDirectory,
            size = if (file.isFile) file.length() else 0L,
            lastModified = file.lastModified(),
        )
    }
}
