package com.eslite.android.util

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlin.coroutines.resume

/** 已建立热点的信息 */
data class HotspotInfo(
    val ssid: String,
    val password: String,
    val ip: String,
)

/**
 * 本地热点管理：基于 WifiManager.startLocalOnlyHotspot（API 26+）。
 * 该热点无互联网访问，但连接到它的设备之间可互相通信，正适合快传。
 */
@Suppress("DEPRECATION")
class HotspotManager(private val context: Context) {
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    val isRunning: Boolean get() = reservation != null

    /**
     * 启动热点。成功返回 HotspotInfo（含本机 IP）。
     * 失败时返回 null，调用方应降级到"同一 WiFi"方案。
     */
    suspend fun start(): HotspotInfo? = suspendCancellableCoroutine { cont ->
        if (wifiManager == null) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        try {
            wifiManager.startLocalOnlyHotspot(
                object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                        reservation = res
                        val ssid: String
                        val password: String
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val cfg = res.softApConfiguration
                            ssid = cfg.ssid.orEmpty()
                            password = cfg.passphrase.orEmpty()
                        } else {
                            @Suppress("DEPRECATION")
                            val cfg = res.wifiConfiguration
                            ssid = cfg?.SSID?.trim('"').orEmpty()
                            password = cfg?.preSharedKey?.trim('"').orEmpty()
                        }
                        val ip = localIpAddress() ?: "192.168.137.1"
                        if (cont.isActive) cont.resume(HotspotInfo(ssid, password, ip))
                    }

                    override fun onStopped() {
                        reservation = null
                    }

                    override fun onFailed(reason: Int) {
                        Log.w("HotspotManager", "热点启动失败 reason=$reason")
                        if (cont.isActive) cont.resume(null)
                    }
                },
                null, // 直接用主线程 Handler 可省略；null 表示调用线程
            )
        } catch (e: SecurityException) {
            Log.w("HotspotManager", "无权限启动热点：${e.message}")
            if (cont.isActive) cont.resume(null)
        } catch (e: IllegalStateException) {
            Log.w("HotspotManager", "热点状态异常：${e.message}")
            if (cont.isActive) cont.resume(null)
        }
    }

    fun stop() {
        try {
            reservation?.close()
        } catch (e: Exception) {
            Log.w("HotspotManager", "关闭热点异常：${e.message}")
        }
        reservation = null
    }

    /**
     * 获取本机在热点网络中的 IP。
     * LocalOnlyHotspot 创建后本机 IP 通常为 192.168.137.1，但不同机型网段不同，
     * 这里遍历所有网卡，优先 192.168.137.x，其次其它私有网段，排除回环/虚拟网卡。
     */
    private fun localIpAddress(): String? {
        val candidates = mutableListOf<String>()
        try {
            NetworkInterface.getNetworkInterfaces().toList().forEach { nif ->
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) return@forEach
                val name = nif.name.lowercase()
                // 排除明显无关的虚拟网卡
                if (name.contains("dummy") || name.contains("rmnet") || name.contains("ccmni")) return@forEach
                nif.inetAddresses.toList().forEach { addr ->
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val host = addr.hostAddress ?: return@forEach
                        candidates.add(host)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("HotspotManager", "枚举网卡失败：${e.message}")
        }
        return candidates.firstOrNull { it.startsWith("192.168.137.") }
            ?: candidates.firstOrNull { it.startsWith("192.168.") || it.startsWith("10.") }
            ?: candidates.firstOrNull()
    }

    /** 不带热点、仅用当前 WiFi 时，尝试读取本机局域网 IP */
    fun currentWifiIp(): String? = localIpAddress()

    companion object {
        /** 是否有建/连热点所需的权限（由 UI 在启动前申请） */
        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(android.Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
            }
    }
}
