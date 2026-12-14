package com.eslite.android.ui.transfer

import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eslite.android.util.HotspotInfo
import com.eslite.android.util.HotspotManager
import com.eslite.android.util.PeerDevice
import com.eslite.android.util.QrCodeUtil
import com.eslite.android.util.ScannedPayload
import com.eslite.android.util.TransferController
import com.eslite.android.util.TransferRecord
import com.eslite.android.util.WifiConnector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** 发送端状态 */
data class SendState(
    val selected: List<File> = emptyList(),
    val hotspot: HotspotInfo? = null,
    val qrText: String? = null,
    val port: Int = 0,
    val running: Boolean = false,
    val starting: Boolean = false,
    val records: List<TransferRecord> = emptyList(),
    val error: String? = null,
)

/** 接收端状态 */
data class ReceiveState(
    val scanned: ScannedPayload? = null,
    val connecting: Boolean = false,
    val connectedUrl: String? = null,
    val manualInput: String = "",
    val nearby: List<PeerDevice> = emptyList(),
    val discovering: Boolean = false,
    val error: String? = null,
)

/** 一次性提示 */
data class TransferMessage(val text: String, val id: Long = System.currentTimeMillis())

class TransferViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val hotspotManager = HotspotManager(application)
    private val wifiConnector = WifiConnector(application)

    private val _send = MutableStateFlow(SendState())
    val send: StateFlow<SendState> = _send.asStateFlow()

    private val _receive = MutableStateFlow(ReceiveState())
    val receive: StateFlow<ReceiveState> = _receive.asStateFlow()

    private val _message = MutableSharedFlow<TransferMessage>(extraBufferCapacity = 8)
    val message: SharedFlow<TransferMessage> = _message.asSharedFlow()

    init {
        viewModelScope.launch {
            TransferController.records.collect { record ->
                _send.value = _send.value.copy(records = listOf(record) + _send.value.records)
            }
        }
        viewModelScope.launch {
            TransferController.peers.collect { peers ->
                _receive.value = _receive.value.copy(nearby = peers)
            }
        }
    }

    /** 上传目录：Download/ESLite/快传接收 */
    private fun uploadDir(): File {
        val base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return File(base, "ESLite/快传接收")
    }

    // ---------------- 发送端 ----------------

    fun toggleSelection(path: String) {
        val file = File(path)
        val cur = _send.value.selected.toMutableList()
        if (cur.any { it.absolutePath == file.absolutePath }) {
            cur.removeAll { it.absolutePath == file.absolutePath }
        } else {
            cur.add(file)
        }
        _send.value = _send.value.copy(selected = cur, error = null)
    }

    fun clearSelection() {
        _send.value = _send.value.copy(selected = emptyList())
    }

    /** 用当前目录下全部文件作为共享集（快捷入口） */
    fun setSelection(files: List<String>) {
        _send.value = _send.value.copy(
            selected = files.map { File(it) }.distinctBy { it.absolutePath },
            error = null,
        )
    }

    fun startSending() {
        if (_send.value.selected.isEmpty()) {
            _message.tryEmit(TransferMessage("请先选择要分享的文件"))
            return
        }
        viewModelScope.launch {
            _send.value = _send.value.copy(starting = true, error = null)
            // 尝试建立本地热点，失败则降级为当前 WiFi
            val hotspot = hotspotManager.start()
            val port = TransferController.start(_send.value.selected, uploadDir())
            val ip = hotspot?.ip ?: hotspotManager.currentWifiIp()
            if (ip == null) {
                TransferController.stop()
                hotspotManager.stop()
                _send.value = _send.value.copy(
                    starting = false,
                    error = "无法获取本机 IP，请确认已连接 WiFi 或开启热点后重试",
                )
                return@launch
            }
            // 把自己的真实 IP 与端口广播出去，供同一网络的其他设备自动发现
            TransferController.setAdvertisement(ip, port)
            val payload = QrCodeUtil.buildPayload(ip, port, hotspot?.ssid.orEmpty(), hotspot?.password.orEmpty())
            _send.value = _send.value.copy(
                starting = false,
                running = true,
                hotspot = hotspot,
                port = port,
                qrText = payload,
            )
            val tip = if (hotspot != null) "热点已开启，扫描二维码连接" else "未开热点，请确保双方在同一 WiFi"
            _message.tryEmit(TransferMessage(tip))
        }
    }

    fun stopSending() {
        TransferController.stop()
        TransferController.setAdvertisement(null, 0)
        hotspotManager.stop()
        _send.value = SendState()
        _message.tryEmit(TransferMessage("快传已停止"))
    }

    // ---------------- 局域网发现 ----------------

    /** 进入快传页时开启发现；以 Build.MODEL 作为本机展示名 */
    fun startDiscovery() {
        TransferController.startDiscovery(android.os.Build.MODEL)
        _receive.value = _receive.value.copy(discovering = true)
    }

    /** 定时剔除离线设备 */
    fun refreshDiscovery() = TransferController.refreshPeers()

    /** 直连附近设备（同一网络，无需扫码） */
    fun connectToPeer(peer: PeerDevice) {
        _receive.value = _receive.value.copy(
            connectedUrl = peer.baseUrl,
            connecting = false,
            error = null,
        )
        _message.tryEmit(TransferMessage("已连接 ${peer.name}"))
    }

    // ---------------- 接收端 ----------------

    fun onScanned(text: String) {
        val payload = QrCodeUtil.parsePayload(text)
        if (payload == null) {
            _receive.value = _receive.value.copy(error = "无法识别的快传二维码")
            return
        }
        _receive.value = _receive.value.copy(scanned = payload, error = null)
        connectTo(payload)
    }

    private fun connectTo(payload: ScannedPayload) {
        viewModelScope.launch {
            _receive.value = _receive.value.copy(connecting = true, error = null)
            var connected = false
            if (payload.ssid.isNotBlank()) {
                connected = wifiConnector.connect(payload.ssid, payload.password)
            }
            if (!connected && payload.ssid.isNotBlank()) {
                // 自动连接失败：Android 9 以下或用户拒绝，引导手动连
                _receive.value = _receive.value.copy(
                    connecting = false,
                    error = "无法自动连接热点，请在系统 WiFi 设置中连接「${payload.ssid}」后，点击下方“打开页面”",
                )
                return@launch
            }
            _receive.value = _receive.value.copy(
                connecting = false,
                connectedUrl = payload.url,
            )
        }
    }

    fun openManual() {
        val raw = _receive.value.manualInput.trim()
        if (raw.isBlank()) {
            _message.tryEmit(TransferMessage("请输入发送端显示的地址"))
            return
        }
        val url = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "http://$raw"
        _receive.value = _receive.value.copy(connectedUrl = url, error = null)
    }

    fun setManualInput(value: String) {
        _receive.value = _receive.value.copy(manualInput = value)
    }

    fun resetReceive() {
        wifiConnector.disconnect()
        _receive.value = ReceiveState()
    }

    fun clearError(isSend: Boolean) {
        if (isSend) _send.value = _send.value.copy(error = null)
        else _receive.value = _receive.value.copy(error = null)
    }

    override fun onCleared() {
        super.onCleared()
        // 注意：不清 TransferController（服务仍在运行），仅释放 WiFi 连接引用
        wifiConnector.disconnect()
    }
}
