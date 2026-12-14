package com.eslite.android.util

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/** 选择外部应用打开文件：根据扩展名推断 MIME，生成带读权限的 ACTION_VIEW chooser */
object FileOpener {
    fun openWith(context: Context, path: String): Intent? {
        val file = File(path)
        if (!file.exists()) return null

        val ext = file.name.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: fallbackMime(ext)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(view, "选择打开方式")
    }

    /** 常见源码/文本扩展名的 MIME 兜底，MimeTypeMap 未收录时使用 */
    private fun fallbackMime(ext: String): String = when (ext) {
        "kt", "kts", "java", "py", "js", "ts", "json", "xml", "yaml", "yml",
        "ini", "cfg", "conf", "properties", "html", "htm", "css", "sh", "bat",
        "log", "c", "h", "cpp", "hpp", "go", "rs", "sql", "md", "csv" -> "text/plain"
        else -> "*/*"
    }
}
