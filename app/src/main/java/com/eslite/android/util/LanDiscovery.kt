package com.eslite.android.util

import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/** 局域网发现的一台设备 */
data class PeerDevice(
    val name: String,
    val ip: String,
    val port: Int,
    val lastSeenMillis: Long = System.currentTimeMillis(),
) {
    val baseUrl: String get() = "http://$ip:$port/"
}

/**
 * 广播帧的纯逻辑编解码（无 Android 依赖，便于单测）。
 * 格式：ESLITE1|<设备名>|<ip>|<port>，字段用 | 分隔，设备名里的 | 会被替换为空格。
 */
internal object DiscoveryFrame {
    const val MAGIC = "ESLITE1"
    private const val SEP = "|"

    fun encode(name: String, ip: String, port: Int): String {
        val safeName = name.replace(SEP, " ").replace("\n", " ").take(64)
        return listOf(MAGIC, safeName, ip, port.toString()).joinToString(SEP)
    }

    fun parse(raw: String, now: Long = System.currentTimeMillis()): PeerDevice? {
        val parts = raw.split(SEP)
        if (parts.size != 4) return null
        if (parts[0] != MAGIC) return null
        val port = parts[3].toIntOrNull() ?: return null
        if (port <= 0 || port > 65535) return null
        if (parts[2].isEmpty()) return null
        return PeerDevice(
            name = parts[1].ifEmpty { "未知设备" },
            ip = parts[2],
            port = port,
            lastSeenMillis = now,
        )
    }
}

/**
 * 附近设备表的纯逻辑：按 IP 去重、超时剔除。独立出来便于单测。
 */
internal class PeerTable(private val timeoutMs: Long = PEER_TIMEOUT_MS) {
    private val map = ConcurrentHashMap<String, PeerDevice>()

    fun update(peer: PeerDevice, now: Long = System.currentTimeMillis()) {
        map[peer.ip] = peer
    }

    /** 剔除超时项并返回快照（按最近可见时间降序） */
    fun pruneAndSnapshot(now: Long = System.currentTimeMillis()): List<PeerDevice> {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            if (now - it.next().value.lastSeenMillis > timeoutMs) it.remove()
        }
        return map.values.sortedByDescending { it.lastSeenMillis }
    }

    fun clear() = map.clear()
}

const val DISCOVERY_PORT = 8978
const val DISCOVERY_INTERVAL_MS = 2_000L
const val PEER_TIMEOUT_MS = 7_000L

/**
 * 局域网设备发现：周期性 UDP 广播本机信息，同时监听同类广播维护附近设备表。
 *
 * - 广播地址 255.255.255.255（本地广播，无需组播锁），端口 8978。
 * - 帧内容含设备名/IP/HTTP 端口，端口 0 表示本机当前未开启共享（仅接收端扫描）。
 * - 发送/接收各一个协程，均在前台服务提升的进程优先级下运行。
 */
class LanDiscovery(
    private val deviceName: String = "ES Lite (${Build.MODEL})",
    private val getPort: () -> Int = { 0 },
    private val getIp: () -> String? = { null },
    private val onPeers: (List<PeerDevice>) -> Unit = {},
) {
    private var sendSocket: DatagramSocket? = null
    private var recvSocket: DatagramSocket? = null
    private var sendJob: Job? = null
    private var recvJob: Job? = null
    private val table = PeerTable()
    @Volatile
    private var running = false

    fun start(scope: CoroutineScope) {
        if (running) return
        try {
            sendSocket = DatagramSocket().apply { broadcast = true }
            recvSocket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(DISCOVERY_PORT))
                soTimeout = 1_000
            }
        } catch (e: Exception) {
            Log.w("LanDiscovery", "无法绑定发现端口：$e")
            closeSockets()
            return
        }
        running = true
        sendJob = scope.launch(Dispatchers.IO) { sendLoop() }
        recvJob = scope.launch(Dispatchers.IO) { receiveLoop() }
    }

    private suspend fun sendLoop() {
        val target = try {
            InetAddress.getByName("255.255.255.255")
        } catch (e: Exception) {
            return
        }
        while (running) {
            val ip = getIp() ?: "0.0.0.0"
            val frame = DiscoveryFrame.encode(deviceName, ip, getPort())
            val data = frame.toByteArray(StandardCharsets.UTF_8)
            try {
                sendSocket?.send(DatagramPacket(data, data.size, target, DISCOVERY_PORT))
            } catch (e: Exception) {
                // 单次广播失败不影响循环
            }
            delay(DISCOVERY_INTERVAL_MS)
        }
    }

    private suspend fun receiveLoop() {
        val buf = ByteArray(512)
        while (running && recvSocket != null) {
            val packet = DatagramPacket(buf, buf.size)
            try {
                recvSocket?.receive(packet)
            } catch (e: SocketTimeoutException) {
                continue
            } catch (e: Exception) {
                if (!running) break
                continue
            }
            val raw = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
            val peer = DiscoveryFrame.parse(raw) ?: continue
            // 用自己的源 IP 覆盖帧内 IP（防止伪造/旧 IP），发送端端口为 0 的不展示为可连接设备
            val sourceIp = packet.address?.hostAddress ?: peer.ip
            // 本机发出的广播本机也会收到，过滤掉，避免“自己发现自己”
            val myIp = getIp()
            if (myIp != null && myIp == sourceIp) continue
            if (sourceIp == "0.0.0.0" || sourceIp == "127.0.0.1") continue
            table.update(peer.copy(ip = sourceIp))
            onPeers(table.pruneAndSnapshot())
        }
    }

    /** 供 UI 定时调用，剔除离线设备 */
    fun refresh() {
        if (running) onPeers(table.pruneAndSnapshot())
    }

    fun stop() {
        running = false
        sendJob?.cancel()
        recvJob?.cancel()
        sendJob = null
        recvJob = null
        closeSockets()
        table.clear()
        onPeers(emptyList())
    }

    private fun closeSockets() {
        try { sendSocket?.close() } catch (_: Exception) {}
        try { recvSocket?.close() } catch (_: Exception) {}
        sendSocket = null
        recvSocket = null
    }
}
