package com.eslite.android.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * 传输控制器（进程级单例）：
 * 持有 HTTP 服务实例与传输记录流，让 ViewModel 与前台服务解耦。
 * 前台服务只负责保活通知，真正的服务生命周期由这里管理。
 */
object TransferController {
    private var server: TransferServer? = null

    private val _records = MutableSharedFlow<TransferRecord>(extraBufferCapacity = 64)
    val records: SharedFlow<TransferRecord> = _records

    val isRunning: Boolean get() = server != null
    val port: Int get() = server?.port ?: 0

    // ---------------- 局域网发现 ----------------
    private val discoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var discovery: LanDiscovery? = null
    @Volatile
    private var advertisePort: Int = 0
    @Volatile
    private var advertiseIp: String? = null
    private val _peers = MutableStateFlow<List<PeerDevice>>(emptyList())
    val peers: StateFlow<List<PeerDevice>> = _peers.asStateFlow()

    /** 启动局域网发现（幂等）。deviceName 为本机展示名。 */
    fun startDiscovery(deviceName: String) {
        if (discovery != null) return
        val d = LanDiscovery(
            deviceName = deviceName,
            getPort = { advertisePort },
            getIp = { advertiseIp },
            onPeers = { list -> _peers.value = list },
        )
        discovery = d
        d.start(discoveryScope)
    }

    /** 开始共享后广播本机真实端口与 IP；停止共享时传 port=0。 */
    fun setAdvertisement(ip: String?, port: Int) {
        advertiseIp = ip
        advertisePort = port
    }

    /** 剔除离线设备 */
    fun refreshPeers() = discovery?.refresh()

    fun stopDiscovery() {
        discovery?.stop()
        discovery = null
        advertisePort = 0
        advertiseIp = null
        _peers.value = emptyList()
    }

    /**
     * 启动 HTTP 服务。files 为要共享的文件/目录，uploadDir 为上传保存目录。
     * 返回实际监听端口；若已在运行则返回当前端口。
     */
    fun start(files: List<File>, uploadDir: File, preferredPort: Int = 8977): Int {
        if (server != null) return port
        val s = TransferServer(files, uploadDir) { record ->
            _records.tryEmit(record)
        }
        val p = s.start(preferredPort)
        server = s
        return p
    }

    /** 运行中追加共享文件，返回实际新增数量 */
    fun addFiles(files: List<File>): Int = server?.addFiles(files) ?: 0

    /** 运行中移除共享文件（目录按展开后的绝对路径移除），返回实际移除数量 */
    fun removeFiles(files: List<File>): Int = server?.removeFiles(files) ?: 0

    /** 运行中清空共享列表，返回实际移除数量 */
    fun clearFiles(): Int = server?.clearFiles() ?: 0

    fun stop() {
        server?.stop()
        server = null
    }
}
