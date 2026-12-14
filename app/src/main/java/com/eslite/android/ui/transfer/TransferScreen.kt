package com.eslite.android.ui.transfer

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eslite.android.service.TransferService
import com.eslite.android.util.QrCodeUtil
import com.eslite.android.util.formatSize

/** 快传主界面：发送 / 接收 两个 Tab */
@Composable
fun TransferScreen(
    vm: TransferViewModel,
    initialTab: Int = 0,
    onPickFiles: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(initialTab) }
    val sendState by vm.send.collectAsStateWithLifecycle()
    val receiveState by vm.receive.collectAsStateWithLifecycle()

    // 进入快传页即开启局域网发现，并定时剔除离线设备
    LaunchedEffect(Unit) {
        vm.appendOnNextPick = false
        vm.startDiscovery()
        while (true) {
            kotlinx.coroutines.delay(3000)
            vm.refreshDiscovery()
        }
    }

    BackHandler { onBack() }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 },
                text = { Text("发送文件") }, icon = { Icon(Icons.Filled.Download, null) })
            Tab(selected = tab == 1, onClick = { tab = 1 },
                text = { Text("接收文件") }, icon = { Icon(Icons.Filled.QrCodeScanner, null) })
        }

        when (tab) {
            0 -> SendTab(vm, sendState, onPickFiles, context)
            1 -> ReceiveTab(vm, receiveState, onBack)
        }
    }
}

@Composable
private fun SendTab(
    vm: TransferViewModel,
    state: com.eslite.android.ui.transfer.SendState,
    onPickFiles: () -> Unit,
    context: android.content.Context,
) {
    val clipboard = LocalClipboardManager.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        Text("分享本机文件", style = MaterialTheme.typography.titleMedium)
        Text(
            "选择文件后开始，对方扫码或输入地址即可下载；对方也能上传文件到本机。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))

        Row {
            Button(onClick = {
                vm.appendOnNextPick = state.running
                onPickFiles()
            }) {
                Text(if (state.running) "添加文件" else "选择文件")
            }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { vm.clearSelection() }, enabled = state.selected.isNotEmpty()) {
                Text("清空")
            }
        }
        if (state.running) {
            Text("快传进行中，可追加、移除单个或清空文件，接收端页面会自动同步。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "已选 ${state.selected.size} 项" +
                if (state.selected.isNotEmpty()) " · ${formatSize(state.selected.sumOf { if (it.isFile) it.length() else 0L })}" else "",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(Modifier.height(160.dp)) {
            items(state.selected, key = { it.absolutePath }) { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(f.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formatSize(if (f.isFile) f.length() else 0L),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = { vm.removeSelected(f) }) {
                        Icon(Icons.Filled.Close, "移除 ${f.name}",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (state.error != null) {
            Text(state.error, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
        }

        if (!state.running) {
            Button(
                onClick = {
                    vm.startSending()
                    TransferService.start(context)
                },
                enabled = !state.starting && state.selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.starting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.ArrowUpward, null)
                    Spacer(Modifier.width(8.dp))
                    Text("开始快传")
                }
            }
        } else {
            // 二维码与连接信息
            state.qrText?.let { qr ->
                val bitmap = remember(qr) { QrCodeUtil.encode(qr) }
                bitmap?.let { bmp: Bitmap ->
                    Card(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(bmp.asImageBitmap(), contentDescription = "快传二维码",
                                modifier = Modifier.size(200.dp))
                            Spacer(Modifier.height(10.dp))
                            Text("用 ES Lite 或相机扫码连接", style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Wifi, null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                Text("已在本网络自动广播，对方可直接在“接收文件”页发现本机",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.height(8.dp))
                            val addr = "http://${state.hotspot?.ip ?: ""}:${state.port}/"
                            Text(addr, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary)
                            TextButton(onClick = {
                                clipboard.setText(AnnotatedString(addr))
                            }) {
                                Icon(Icons.Filled.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("复制地址")
                            }
                            state.hotspot?.let { hs ->
                                if (hs.ssid.isNotBlank()) {
                                    Text("热点：${hs.ssid}　密码：${hs.password.ifBlank { "无" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    vm.stopSending()
                    TransferService.stop(context)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error),
            ) {
                Icon(Icons.Filled.Stop, null)
                Spacer(Modifier.width(8.dp))
                Text("停止快传")
            }

            Spacer(Modifier.height(16.dp))
            Text("传输记录", style = MaterialTheme.typography.titleSmall)
            if (state.records.isEmpty()) {
                Text("暂无传输", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                state.records.take(20).forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (r.incoming) "⬇" else "⬆")
                        Spacer(Modifier.width(8.dp))
                        Text(r.name, Modifier.weight(1f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(formatSize(r.size), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiveTab(
    vm: TransferViewModel,
    state: com.eslite.android.ui.transfer.ReceiveState,
    onBack: () -> Unit,
) {
    var scanning by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // 持有 WebView 引用，下载完成后立即注入已下载标记（无需断开重连）
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val marksVersion by vm.downloadMarksVersion.collectAsStateWithLifecycle()

    // 下载成功后标记版本递增 → 立即把最新的已下载集合注入网页并重绘
    LaunchedEffect(marksVersion) {
        if (marksVersion > 0) {
            webViewRef?.evaluateJavascript(
                "javascript:if(window.setDownloaded)window.setDownloaded(${vm.downloadedJson()})",
                null,
            )
        }
    }

    // WebView 上传：网页 <input type=file> 触发 onShowFileChooser，选好文件后回调给网页
    var filePathCallback by remember {
        mutableStateOf<ValueCallback<Array<Uri>>?>(null)
    }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        filePathCallback?.onReceiveValue(uris.toTypedArray())
        filePathCallback = null
    }

    when {
        state.connectedUrl != null -> {
            // WebView 显示发送端的文件列表页面
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.resetReceive() }) { Text("断开") }
                    Text("快传页面", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall)
                }
                if (state.downloading != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(state.downloading, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
                AndroidView(
                    factory = {
                        WebView(it).apply {
                            webViewRef = this
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    // 注入本机已下载标识，网页据此标记「已下载 / NEW」
                                    view?.evaluateJavascript(
                                        "javascript:if(window.setDownloaded)window.setDownloaded(${vm.downloadedJson()})",
                                        null,
                                    )
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCb: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?,
                                ): Boolean {
                                    filePathCallback?.onReceiveValue(null)
                                    filePathCallback = filePathCb
                                    try {
                                        filePicker.launch(arrayOf("*/*"))
                                    } catch (e: Exception) {
                                        filePathCallback = null
                                        filePathCb?.onReceiveValue(null)
                                    }
                                    return true
                                }
                            }
                            // 点击下载链接时由 App 自己下载到接收目录，而非交给浏览器（否则点了没反应）
                            setDownloadListener { url, _, contentDisposition, _, _ ->
                                // 把响应头带过来供解析文件名：这里用 URL 中的 i 索引兜底，
                                // 文件名优先走 downloadFile 内从响应头解析
                                vm.downloadFile(url, contentDisposition)
                            }
                            settings.javaScriptEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                            settings.domStorageEnabled = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                        }
                    },
                    // 仅在地址变化时加载，避免下载进度/附近设备刷新等重组导致页面重载、打断传输
                    update = { wv ->
                        if (wv.url != state.connectedUrl) wv.loadUrl(state.connectedUrl)
                    },
                    modifier = Modifier.fillMaxSize().weight(1f),
                )
            }
        }
        scanning -> {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp)) {
                    TextButton(onClick = { scanning = false }) { Text("取消") }
                }
                QrScanner(Modifier.fillMaxSize().weight(1f)) { text ->
                    scanning = false
                    vm.onScanned(text)
                }
            }
        }
        else -> {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                Text("接收文件", style = MaterialTheme.typography.titleMedium)
                Text(
                    "与发送端处于同一 WiFi 或已连接其热点时，下方会自动列出附近设备，点击即可连接；也可扫码或手动输入地址。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))

                // 附近设备（局域网自动发现）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Wifi, null, modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text("附近设备", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    if (state.discovering) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (state.nearby.isEmpty()) {
                    Text("正在搜索同一网络中的发送端…", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    state.nearby.forEach { peer ->
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            onClick = { vm.connectToPeer(peer) },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Wifi, null,
                                    tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(peer.name, style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(peer.baseUrl, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("连接", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Button(onClick = { scanning = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.QrCodeScanner, null)
                    Spacer(Modifier.width(8.dp))
                    Text("扫描二维码")
                }

                Spacer(Modifier.height(24.dp))
                Text("或手动输入地址", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = state.manualInput,
                    onValueChange = { vm.setManualInput(it) },
                    label = { Text("手动输入地址，如 192.168.137.1:8977") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = { vm.openManual() }, modifier = Modifier.fillMaxWidth()) {
                    Text("打开页面")
                }

                if (state.connecting) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("正在连接热点…")
                    }
                }
                if (state.error != null) {
                    Spacer(Modifier.height(16.dp))
                    Text(state.error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
