package com.eslite.android.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import java.io.File

/**
 * 应用访问层：通过 PackageManager 读取已安装应用信息。
 * 只读系统 API，不需要存储权限；备份/卸载的 Intent 由 ViewModel 结合 Context 发出。
 */
class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    /** 列出已安装应用；包含系统应用与应用应用，图标按需解码为小尺寸 Bitmap */
    fun listInstalledApps(includeSystem: Boolean = true): List<AppInfo> {
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }
        return packages.mapNotNull { pkg -> toAppInfo(pkg, includeSystem) }
    }

    private fun toAppInfo(pkg: PackageInfo, includeSystem: Boolean): AppInfo? {
        val app = pkg.applicationInfo ?: return null
        val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        if (isSystem && !includeSystem) return null

        val label = runCatching { pm.getApplicationLabel(app).toString() }
            .getOrDefault(pkg.packageName)
        val apkPath = app.sourceDir ?: ""
        val apkDir = apkPath.substringBeforeLast('/', "")
        val dataDir = app.dataDir ?: ""
        val nativeLibDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            app.nativeLibraryDir ?: ""
        } else ""
        val apkSize = runCatching { apkSizeOf(app) }.getOrDefault(0L)

        val hasLaunch = pm.getLaunchIntentForPackage(pkg.packageName) != null
        val splits = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            app.splitSourceDirs?.toList() ?: emptyList()
        } else emptyList()
        return AppInfo(
            packageName = pkg.packageName,
            label = label,
            versionName = pkg.versionName ?: "-",
            versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkg.longVersionCode
            else @Suppress("DEPRECATION") pkg.versionCode.toLong(),
            apkPath = apkPath,
            apkSize = apkSize,
            firstInstallTime = pkg.firstInstallTime,
            lastUpdateTime = pkg.lastUpdateTime,
            isSystem = isSystem,
            minSdk = app.minSdkVersion,
            targetSdk = app.targetSdkVersion,
            icon = runCatching { app.loadIcon(pm) }.getOrNull()?.let { drawableToBitmap(it) },
            splitApkPaths = splits,
            hasLaunchIntent = hasLaunch,
            apkDir = apkDir,
            dataDir = dataDir,
            nativeLibraryDir = nativeLibDir,
        )
    }

    /** APK 大小：基础 APK + split APK（Android 5+ 模块化应用） */
    private fun apkSizeOf(app: ApplicationInfo): Long {
        var size = File(app.sourceDir ?: return 0L).length()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            app.splitSourceDirs?.forEach { size += File(it).length() }
        }
        return size
    }

    /** Drawable → 小尺寸 Bitmap（限制 96dp 级别，避免大量应用图标占用内存） */
    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) return drawable.bitmap
        val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 96
        val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 96
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return bitmap
    }
}
