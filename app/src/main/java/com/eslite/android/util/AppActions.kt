package com.eslite.android.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import com.eslite.android.data.AppInfo
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** 应用管理需要的系统交互：打开、详情、卸载、备份 APK */
object AppActions {

    fun launch(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun appDetails(context: Context, packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun uninstallIntent(packageName: String): Intent =
        Intent(Intent.ACTION_UNINSTALL_PACKAGE).apply { data = Uri.parse("package:$packageName") }

    /**
     * 备份 APK 到公共 Download/ESLite/应用备份 目录。
     * 处理基础 APK + split APK：主 APK 复制为「名称_版本.apk」，split APK 放同一目录。
     * @return 备份出的主文件，失败抛异常由调用方捕获
     */
    fun backupApk(context: Context, app: AppInfo): File {
        val base = File(app.apkPath)
        if (!base.exists()) throw IllegalStateException("APK 文件不存在，无法备份")

        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "ESLite/应用备份",
        )
        if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("无法创建备份目录")

        val safeName = app.label.replace(Regex("[^\\w\\-.\u4e00-\u9fa5]"), "_")
        val target = uniquePath(File(dir, "${safeName}_${app.versionName}.apk"))
        copyFile(base, target)

        // split APK：与主 APK 放同一目录，保持文件名
        app.splitApkPaths.forEach { path ->
            val split = File(path)
            if (split.exists()) copyFile(split, uniquePath(File(dir, split.name)))
        }
        return target
    }

    private fun copyFile(src: File, dst: File) {
        FileInputStream(src).use { input -> FileOutputStream(dst).use { out -> input.copyTo(out) } }
    }

    private fun uniquePath(base: File): File {
        if (!base.exists()) return base
        val name = base.nameWithoutExtension
        val ext = base.extension
        var i = 2
        var candidate: File
        do {
            candidate = File(base.parentFile, "${name}($i).$ext")
            i++
        } while (candidate.exists())
        return candidate
    }
}
