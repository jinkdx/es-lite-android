package com.eslite.android.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 接收端连接发送端热点：
 * - Android 10+ 用 WifiNetworkSpecifier 系统弹窗连接，无需手动进设置。
 * - Android 9 及以下无法用该 API，返回 false，UI 引导手动连接。
 *
 * 注意：requestNetwork 的网络在回调持有的 Network 对象被释放前保持连接，
 * 因此本类持有 network 引用直到 disconnect。
 */
class WifiConnector(private val context: Context) {
    private var network: Network? = null
    private var callback: ConnectivityManager.NetworkCallback? = null

    val isConnected: Boolean get() = network != null

    suspend fun connect(ssid: String, password: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (ssid.isBlank()) return false
        disconnect()

        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(ssid)
            .apply { if (password.isNotBlank()) setWpa2Passphrase(password) }
            .build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        return suspendCancellableCoroutine { cont ->
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(net: Network) {
                    network = net
                    if (cont.isActive) cont.resume(true)
                }

                override fun onUnavailable() {
                    if (cont.isActive) cont.resume(false)
                }

                override fun onLost(net: Network) {
                    if (network == net) network = null
                }
            }
            callback = cb
            try {
                cm.requestNetwork(request, cb)
            } catch (e: SecurityException) {
                if (cont.isActive) cont.resume(false)
            }
            cont.invokeOnCancellation {
                runCatching { cm.unregisterNetworkCallback(cb) }
            }
        }
    }

    fun disconnect() {
        val cb = callback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cb != null) {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        callback = null
        network = null
    }
}
