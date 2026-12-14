package com.eslite.android.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** 一次传输记录 */
data class TransferRecord(
    val name: String,
    val size: Long,
    val incoming: Boolean,
    val timeMillis: Long = System.currentTimeMillis(),
)

/** 把共享的文件/目录展开为扁平文件列表（限制数量，防目录过大卡死） */
internal fun expandShareFiles(files: List<File>, max: Int = 2000): List<File> {
    val out = mutableListOf<File>()
    fun walk(f: File) {
        if (out.size >= max) return
        if (f.isDirectory) {
            f.listFiles()?.sortedBy { it.name }?.forEach { walk(it) }
        } else if (f.isFile) {
            out.add(f)
        }
    }
    files.forEach { walk(it) }
    return out
}

/** 解析 URL query，做 UTF-8 解码，坏编码不抛异常 */
internal fun parseQuery(raw: String?): Map<String, String> {
    if (raw.isNullOrEmpty()) return emptyMap()
    val map = mutableMapOf<String, String>()
    raw.split("&").forEach { pair ->
        val idx = pair.indexOf('=')
        if (idx > 0) {
            map[safeDecode(pair.substring(0, idx))] = safeDecode(pair.substring(idx + 1))
        }
    }
    return map
}

private fun safeDecode(s: String): String = try {
    URLDecoder.decode(s, "UTF-8")
} catch (e: Exception) {
    s
}

/** 从 Content-Disposition 响应头解析下载文件名，优先 RFC 5987 的 filename*=UTF-8''... */
internal fun fileNameFromContentDisposition(header: String?): String? {
    if (header.isNullOrBlank()) return null
    val star = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE)
        .find(header)?.groupValues?.getOrNull(1)
    if (!star.isNullOrBlank()) {
        return safeDecode(star.trim().trim('"')).takeIf { it.isNotBlank() }
    }
    // 带引号：filename="xxx"；不带引号：filename=xxx（到分号或行尾）
    val plain = Regex("filename=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
        .find(header)?.groupValues?.getOrNull(1)
        ?: Regex("filename=([^;]+)", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.getOrNull(1)?.trim()
    return plain?.takeIf { it.isNotBlank() }?.let { safeDecode(it) }
}

/**
 * 已下载文件标识，与网页端 keyOf(f)（f.n+'|'+f.s）保持一致。
 * 接收端下载成功后按此标识记录，再次打开发送端列表时标记「已下载 / NEW」。
 */
internal fun downloadKey(name: String, size: Long): String = "$name|$size"

/** 上传文件名安全化：只取末段、去掉 ..、限制长度，防路径穿越 */
internal fun sanitizeName(name: String): String {
    val base = name.substringAfterLast('/').substringAfterLast('\\')
        .replace("..", "").trim()
    return base.ifEmpty { "upload.bin" }.take(180)
}

/**
 * 纯 JDK 手写 HTTP 文件传输服务（零第三方依赖）。
 * - GET  /                     共享文件列表 HTML（含上传控件）
 * - GET  /download?i=N         下载第 N 个共享文件
 * - POST /upload?name=xxx      接收上传（body 为文件原始字节）
 */
class TransferServer(
    sharedFiles: List<File>,
    private val uploadDir: File,
    private val onRecord: (TransferRecord) -> Unit,
) {
    // 共享列表可变且线程安全：运行中可追加文件，网页端轮询 /files 实时同步
    private val flatFiles: MutableList<File> = expandShareFiles(sharedFiles).toMutableList()
    private val filesLock = Any()
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var pool: ExecutorService? = null

    /** 共享列表快照，供渲染与下载按索引取用 */
    private fun snapshot(): List<File> = synchronized(filesLock) { flatFiles.toList() }

    /**
     * 运行中追加共享文件：目录会递归展开，按绝对路径去重。
     * 返回实际新增的文件数量。
     */
    fun addFiles(newFiles: List<File>): Int {
        val expanded = expandShareFiles(newFiles)
        var added = 0
        synchronized(filesLock) {
            val known = flatFiles.map { it.absolutePath }.toHashSet()
            for (f in expanded) {
                if (known.add(f.absolutePath)) {
                    flatFiles.add(f)
                    added++
                }
            }
        }
        return added
    }

    /**
     * 运行中移除共享文件：传入原始选择项（目录会展开），按绝对路径从共享列表移除。
     * 返回实际移除的文件数量。
     */
    fun removeFiles(files: List<File>): Int {
        val targets = expandShareFiles(files).map { it.absolutePath }.toHashSet()
        if (targets.isEmpty()) return 0
        var removed = 0
        synchronized(filesLock) {
            val before = flatFiles.size
            flatFiles.removeAll { it.absolutePath in targets }
            removed = before - flatFiles.size
        }
        return removed
    }

    /** 运行中清空整个共享列表，返回被移除的文件数量 */
    fun clearFiles(): Int = synchronized(filesLock) {
        val n = flatFiles.size
        flatFiles.clear()
        n
    }

    @Volatile
    var port: Int = 0
        private set

    /** 启动服务，优先使用 preferredPort，被占用则系统分配；返回实际端口 */
    fun start(preferredPort: Int = 8977): Int {
        if (running.get()) return port
        val ss = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", preferredPort))
            }
        } catch (e: IOException) {
            ServerSocket().apply { bind(InetSocketAddress("0.0.0.0", 0)) }
        }
        serverSocket = ss
        port = ss.localPort
        running.set(true)
        pool = Executors.newCachedThreadPool()
        Thread({
            while (running.get()) {
                try {
                    val client = ss.accept()
                    pool?.execute { handleClient(client) }
                } catch (e: IOException) {
                    if (running.get()) continue else break
                }
            }
        }, "eslite-transfer-accept").apply { isDaemon = true }.start()
        return port
    }

    fun stop() {
        running.set(false)
        try { serverSocket?.close() } catch (_: IOException) {}
        pool?.shutdownNow()
        serverSocket = null
        pool = null
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 30_000
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val target = parts[1]

            var contentLength = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            val qIdx = target.indexOf('?')
            val path = if (qIdx < 0) target else target.substring(0, qIdx)
            val query = if (qIdx < 0) "" else target.substring(qIdx + 1)

            when {
                method == "GET" && path == "/" -> respondIndex(output)
                method == "GET" && path == "/files" -> respondFiles(output)
                method == "GET" && path == "/download" -> respondDownload(output, query)
                method == "POST" && path == "/upload" -> handleUpload(input, output, query, contentLength)
                else -> respond404(output)
            }
            output.flush()
        } catch (e: Exception) {
            // 单个连接异常不影响服务整体
        } finally {
            try { socket.close() } catch (_: IOException) {}
        }
    }

    private fun respondIndex(out: OutputStream) {
        val sb = StringBuilder()
        sb.append("<!doctype html><html><head><meta charset=\"utf-8\">")
        sb.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        sb.append("<title>ES Lite 快传</title>")
        sb.append("<style>body{font-family:sans-serif;margin:16px;color:#222}")
        sb.append("h2{color:#1976d2}a{display:block;padding:11px 8px;border-bottom:1px solid #eee;")
        sb.append("color:#1976d2;text-decoration:none}small{color:#888}")
        sb.append(".up{padding:14px;border:2px dashed #1976d2;border-radius:8px;margin-bottom:18px}")
        sb.append("button{padding:9px 18px;background:#1976d2;color:#fff;border:0;border-radius:4px}")
        sb.append("</style></head><body>")
        sb.append("<h2>ES Lite 快传</h2>")
        sb.append("<div class=\"up\"><b>上传文件到本机</b><br><br>")
        sb.append("<input type=\"file\" id=\"f\" multiple><br><br>")
        sb.append("<button onclick=\"up()\">上传</button> <span id=\"s\"></span></div>")
        sb.append("<h3>可下载文件 (<span id=\"cnt\">0</span>)</h3>")
        sb.append("<div id=\"list\"></div>")
        sb.append(
            """
            <script>
            var lastSig='';
            var downloaded={};
            var lastList=[];
            // 由接收端注入已下载标识集合（name|size）
            window.setDownloaded=function(arr){
              downloaded={};
              for(var i=0;i<arr.length;i++) downloaded[arr[i]]=1;
              lastSig=''; render(lastList);
            };
            function keyOf(f){return f.n+'|'+f.s;}
            function render(list){
              lastList=list;
              var dl=Object.keys(downloaded).sort().join(',');
              var sig=list.map(function(f){return f.i+':'+f.n+':'+f.s;}).join('|')+'#'+dl;
              if(sig===lastSig) return;
              lastSig=sig;
              document.getElementById('cnt').textContent=list.length;
              var box=document.getElementById('list');
              box.innerHTML='';
              if(!list.length){box.innerHTML='<small>暂无文件</small>';return;}
              list.forEach(function(f){
                var a=document.createElement('a');
                a.href='/download?i='+f.i;
                var done=!!downloaded[keyOf(f)];
                // 已下载：文件名加删除线并变浅色，方便一眼区分；标签保留正常颜色
                var nameHtml=done
                  ? '<span style="opacity:0.45;text-decoration:line-through">&#128196; '+esc(f.n)+' <small>'+f.d+'</small></span>'
                  : '<span>&#128196; '+esc(f.n)+' <small>'+f.d+'</small></span>';
                var tag=done?' <b style="color:#2e7d32">✓已下载</b>':' <b style="color:#e65100">NEW</b>';
                a.innerHTML=nameHtml+tag;
                box.appendChild(a);
              });
            }
            function esc(s){var d=document.createElement('div');d.textContent=s;return d.innerHTML;}
            function poll(){
              fetch('/files').then(function(r){return r.json()}).then(render).catch(function(){});
            }
            function up(){
              var fs=document.getElementById('f').files, st=document.getElementById('s');
              if(!fs.length){st.textContent='请先选择文件';return;}
              var done=0;
              for(var i=0;i<fs.length;i++){
                (function(file){
                  fetch('/upload?name='+encodeURIComponent(file.name),{method:'POST',body:file})
                  .then(function(r){return r.text()})
                  .then(function(){done++;st.textContent='已上传 '+done+' / '+fs.length;});
                })(fs[i]);
              }
            }
            poll(); setInterval(poll, 2000);
            </script>
            """.trimIndent()
        )
        sb.append("</body></html>")
        val bytes = sb.toString().toByteArray(StandardCharsets.UTF_8)
        writeHeaders(out, 200, "text/html; charset=utf-8", bytes.size)
        out.write(bytes)
    }

    /** 共享文件清单 JSON：i=索引, n=文件名, s=字节数, d=格式化大小。供网页轮询实时刷新 */
    private fun respondFiles(out: OutputStream) {
        val list = snapshot()
        val sb = StringBuilder("[")
        list.forEachIndexed { i, f ->
            if (i > 0) sb.append(',')
            sb.append("{\"i\":$i,\"n\":\"${jsonEscape(f.name)}\",")
            sb.append("\"s\":${f.length()},\"d\":\"${formatBytes(f.length())}\"}")
        }
        sb.append(']')
        val bytes = sb.toString().toByteArray(StandardCharsets.UTF_8)
        writeHeaders(out, 200, "application/json; charset=utf-8", bytes.size)
        out.write(bytes)
    }

    private fun jsonEscape(s: String): String = s
        .replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n").replace("\r", "\\r")

    private fun respondDownload(out: OutputStream, query: String) {
        val files = snapshot()
        val idx = parseQuery(query)["i"]?.toIntOrNull() ?: -1
        if (idx < 0 || idx >= files.size) {
            respond404(out)
            return
        }
        val file = files[idx]
        if (!file.exists()) {
            respond404(out)
            return
        }
        writeHeaders(
            out, 200, "application/octet-stream", file.length().toInt(),
            mapOf("Content-Disposition" to contentDisposition(file.name)),
        )
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
        }
        onRecord(TransferRecord(file.name, file.length(), incoming = false))
    }

    private fun handleUpload(input: InputStream, out: OutputStream, query: String, len: Int) {
        val name = sanitizeName(parseQuery(query)["name"] ?: "upload.bin")
        if (!uploadDir.exists()) uploadDir.mkdirs()
        var dest = File(uploadDir, name)
        var counter = 1
        while (dest.exists()) {
            val dot = name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            dest = File(uploadDir, "$base ($counter)$ext")
            counter++
        }
        val body = readExact(input, len)
        FileOutputStream(dest).use { it.write(body) }
        onRecord(TransferRecord(dest.name, body.size.toLong(), incoming = true))
        val bytes = "OK".toByteArray(StandardCharsets.UTF_8)
        writeHeaders(out, 200, "text/plain; charset=utf-8", bytes.size)
        out.write(bytes)
    }

    private fun respond404(out: OutputStream) {
        val b = "Not Found".toByteArray(StandardCharsets.UTF_8)
        writeHeaders(out, 404, "text/plain; charset=utf-8", b.size)
        out.write(b)
    }

    private fun writeHeaders(
        out: OutputStream,
        code: Int,
        contentType: String,
        length: Int,
        extra: Map<String, String> = emptyMap(),
    ) {
        val reason = if (code == 200) "OK" else "Not Found"
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $code $reason\r\n")
        sb.append("Content-Type: $contentType\r\n")
        sb.append("Content-Length: $length\r\n")
        sb.append("Connection: close\r\n")
        extra.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun readExact(input: InputStream, len: Int): ByteArray {
        if (len <= 0) return ByteArray(0)
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n < 0) break
            off += n
        }
        return if (off == len) buf else buf.copyOf(off)
    }

    private fun contentDisposition(name: String): String {
        val ascii = name.map { if (it.code in 0x20..0x7E && it != '"') it else '_' }.joinToString("")
        val enc = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        return "attachment; filename=\"$ascii\"; filename*=UTF-8''$enc"
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")

    private fun formatBytes(n: Long): String = when {
        n < 1024 -> "$n B"
        n < 1024 * 1024 -> String.format("%.1f KB", n / 1024.0)
        else -> String.format("%.1f MB", n / (1024.0 * 1024))
    }
}
