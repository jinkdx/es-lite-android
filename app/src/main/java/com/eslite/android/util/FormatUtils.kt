package com.eslite.android.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatSize(size: Long): String = when {
    size < 1024 -> "$size B"
    size < 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f KB", size / 1024f)
    size < 1024 * 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f MB", size / (1024f * 1024f))
    else -> String.format(Locale.getDefault(), "%.2f GB", size / (1024f * 1024f * 1024f))
}

fun formatDate(timestamp: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}
