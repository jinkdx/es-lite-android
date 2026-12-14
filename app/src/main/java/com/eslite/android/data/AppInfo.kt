package com.eslite.android.data

import android.graphics.Bitmap

/** 一个已安装应用的信息 */
data class AppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val apkSize: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val isSystem: Boolean,
    val minSdk: Int,
    val targetSdk: Int,
    val icon: Bitmap?,
    /** split APK 路径（模块化应用） */
    val splitApkPaths: List<String> = emptyList(),
    /** 是否有可启动的入口 Activity */
    val hasLaunchIntent: Boolean = false,
)
