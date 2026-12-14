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
import com.eslite.android.util.downloadKey
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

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
    val downloading: String? = null,
    val error: String? = null,
)

/** 一次性提示 */
data class TransferMessage(val text: String, val id: Long = System.currentTimeMillis())

class TransferViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val hotspotManager = HotspotManager(application)
    private val wifiConnector = WifiConnector(application)
    // 已下载文件标识（文件名|大小）持久化，用于在发送端列表中标记已下载 / NEW
    private val downloadPrefs = application.getSharedPreferences("eslite_transfer_downloads", Application.MODE_PRIVATE)

    private val _send = MutableStateFlow(SendState())
    val send: StateFlow<SendState> = _send.asStateFlow()

    private val _receive = MutableStateFlow(ReceiveState())
    val receive: StateFlow<ReceiveState> = _receive.asStateFlow()

    private val _message = MutableSharedFlow<TransferMessage>(extraBufferCapacity = 8)
    val message: SharedFlow<TransferMessage> = _message.asSharedFlow()

    // 已下载标记版本号：每次新增标记后 +1，UI 据此立即重新注入网页（无需断开重连）
    private val _downloadMarksVersion = MutableStateFlow(0)
    val downloadMarksVersion: StateFlow<Int> = _downloadMarksVersion.asStateFlow()

    // 文件选择用途：false=作为初始共享集替换，true=运行中追加
    @Volatile
    var appendOnNextPick: Boolean = false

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

    // ---------------- 已下载标识（用于网页列表标记 NEW / 已下载） ----------------

    companion object {
        private const val KEY_DOWNLOAD_MARKS = "download_marks"
    }

    private fun loadDownloadMarks(): Set<String> =
        downloadPrefs.getStringSet(KEY_DOWNLOAD_MARKS, null) ?: emptySet()

    private fun addDownloadMark(name: String, size: Long) {
        val set = loadDownloadMarks().toMutableSet()
        set.add(downloadKey(name, size))
        downloadPrefs.edit().putStringSet(KEY_DOWNLOAD_MARKS, set).apply()
        // 通知 UI 立即把新标记注入网页，无需断开重连
        _downloadMarksVersion.value = _downloadMarksVersion.value + 1
    }

    /**
     * 供 WebView 注入的已下载标识 JSON 数组。
     * 用 stale 字段区分：key 里含特殊字符时 JS 端按字符串精确比较。
     */
    fun downloadedJson(): String {
        val items = loadDownloadMarks().map { mark ->
            // 手动 JSON 转义，避免引入 org.json 依赖
            "\"" + mark.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }
        return "[" + items.joinToString(",") + "]"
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
        val had = _send.value.selected.isNotEmpty()
        _send.value = _send.value.copy(selected = emptyList(), error = null)
        // 运行中同步清空服务端共享列表，接收端网页轮询后会自动清空下载列表
        if (had && _send.value.running) {
            val removed = TransferController.clearFiles()
            _message.tryEmit(TransferMessage("已清空共享列表（$removed 项），接收端将自动刷新"))
        }
    }

    /** 运行中移除单个共享项（目录会连同展开的文件一起移除），接收端自动同步 */
    fun removeSelected(file: File) {
        val cur = _send.value.selected.toMutableList()
        val existed = cur.removeAll { it.absolutePath == file.absolutePath }
        if (!existed) return
        _send.value = _send.value.copy(selected = cur, error = null)
        if (_send.value.running) {
            val removed = TransferController.removeFiles(listOf(file))
            _message.tryEmit(TransferMessage("已移除「${file.name}」（$removed 项），接收端将自动刷新"))
        }
    }

    /** 用当前目录下全部文件作为共享集（快捷入口） */
    fun setSelection(files: List<String>) {
        _send.value = _send.value.copy(
            selected = files.map { File(it) }.distinctBy { it.absolutePath },
            error = null,
        )
    }

    /** 运行中追加共享文件：更新 UI 列表，并同步到已启动的 HTTP 服务，接收端网页会自动刷新 */
    fun appendFiles(files: List<String>) {
        val incoming = files.map { File(it) }
        val cur = _send.value.selected.toMutableList()
        val known = cur.map { it.absolutePath }.toHashSet()
        var uiAdded = 0
        for (f in incoming) {
            if (known.add(f.absolutePath)) {
                cur.add(f)
                uiAdded++
            }
        }
        _send.value = _send.value.copy(selected = cur, error = null)
        val serverAdded = TransferController.addFiles(incoming)
        val total = maxOf(uiAdded, serverAdded)
        if (total > 0) {
            _message.tryEmit(TransferMessage("已追加 $total 个文件，接收端将自动刷新"))
        } else {
            _message.tryEmit(TransferMessage("所选文件均已在共享列表中"))
        }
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

    /**
     * 下载发送端的文件（WebView DownloadListener 触发）。
     * url 形如 http://ip:port/download?i=N，文件名从响应头 Content-Disposition 解析。
     */
    fun downloadFile(url: String, contentDisposition: String? = null) {
        viewModelScope.launch {
            _receive.value = _receive.value.copy(downloading = "开始下载…", error = null)
            val result = withContext(Dispatchers.IO) {
                try {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 15_000
                    conn.readTimeout = 30_000
                    conn.requestMethod = "GET"
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        conn.disconnect()
                        "下载失败：服务器返回 $code"
                    } else {
                        val disposition = conn.getHeaderField("Content-Disposition")
                        val rawName = com.eslite.android.util.fileNameFromContentDisposition(disposition)
                            ?: com.eslite.android.util.fileNameFromContentDisposition(contentDisposition)
                            ?: run {
                                val i = url.substringAfter("i=", "0").substringBefore("&")
                                "download_$i.bin"
                            }
                        val name = sanitizeDownloadName(rawName)
                        val dir = uploadDir()
                        if (!dir.exists()) dir.mkdirs()
                        var dest = File(dir, name)
                        var counter = 1
                        while (dest.exists()) {
                            val dot = name.lastIndexOf('.')
                            val base = if (dot > 0) name.substring(0, dot) else name
                            val ext = if (dot > 0) name.substring(dot) else ""
                            dest = File(dir, "$base ($counter)$ext")
                            counter++
                        }
                        conn.inputStream.use { input ->
                            FileOutputStream(dest).use { out -> input.copyTo(out) }
                        }
                        conn.disconnect()
                        // 记录已下载标识：用只解码一次的原始文件名（= 发送端 f.name）+ 实际字节数，
                        // 与网页 keyOf(f)=f.n+'|'+f.s 严格对齐。切勿用二次解码的本地保存名 name。
                        val markName = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
                        addDownloadMark(markName, dest.length())
                        // 通知媒体扫描，让下载的文件立即出现在相册/文件列表
                        android.media.MediaScannerConnection.scanFile(
                            app, arrayOf(dest.absolutePath), null, null
                        )
                        "已保存到 下载/ESLite/快传接收：$name"
                    }
                } catch (e: Exception) {
                    "下载失败：${e.message ?: "未知错误"}"
                }
            }
            _receive.value = _receive.value.copy(downloading = null)
            _message.tryEmit(TransferMessage(result))
        }
    }

    /** 下载文件名安全化：解码 + 去路径 + 去穿越，与发送端规则一致 */
    private fun sanitizeDownloadName(name: String): String {
        val decoded = try {
            URLDecoder.decode(name, "UTF-8")
        } catch (e: Exception) {
            name
        }
        val base = decoded.substringAfterLast('/').substringAfterLast('\\')
            .replace("..", "").trim()
        return base.ifEmpty { "download.bin" }.take(180)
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
