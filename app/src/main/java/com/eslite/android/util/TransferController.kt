package com.eslite.android.util

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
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

    fun stop() {
        server?.stop()
        server = null
    }
}
