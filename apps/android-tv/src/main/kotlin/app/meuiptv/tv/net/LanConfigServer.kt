package app.meuiptv.tv.net

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import app.meuiptv.core.source.SourceConfig
import app.meuiptv.core.source.XtreamLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo
import kotlin.concurrent.thread

/**
 * Envio da lista pela rede de casa, sem backend: enquanto a tela "Enviar pelo celular" está aberta,
 * a TV serve uma página em http://meuiptv.local:8080 (e pelo IP). O celular ou o PC cola o link,
 * escolhe um arquivo ou cola o conteúdo da lista; a TV guarda e carrega.
 *
 * Só fica ligado com a tela aberta. Nunca loga URLs (podem ter usuário e senha).
 */
class LanConfigServer(private val context: Context, private val currentEpg: List<String>) {

    sealed interface Status {
        data object Starting : Status
        /** [host] = nome .local (null até o anúncio na rede terminar, ou se o roteador não permitir). */
        data class Ready(val ip: String, val port: Int, val host: String?) : Status
        data class Receiving(val bytes: Long) : Status
        data class Received(val config: SourceConfig, val description: String) : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Starting)
    val status: StateFlow<Status> = _status

    @Volatile private var server: ServerSocket? = null
    @Volatile private var jmdns: JmDNS? = null
    private var lock: WifiManager.MulticastLock? = null
    private val pool = Executors.newFixedThreadPool(4)

    fun start() {
        thread(name = "lan-config", isDaemon = true) {
            val ip = localIpv4()
            if (ip == null) {
                _status.value = Status.Failed("A TV não está conectada a uma rede local (Wi-Fi ou cabo).")
                return@thread
            }
            val socket = PORTS.firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() }
                ?: ServerSocket(0)
            server = socket
            _status.value = Status.Ready(ip.hostAddress!!, socket.localPort, null)
            announce(ip, socket.localPort)
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute { runCatching { handle(client) }.onFailure { Log.w(TAG, "conexão: ${it.javaClass.simpleName}") } }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        pool.shutdownNow()
        val dns = jmdns
        jmdns = null
        // Desanunciar manda pacotes na rede: fora da main thread.
        thread(isDaemon = true) {
            runCatching { dns?.unregisterAllServices(); dns?.close() }
            runCatching { lock?.release() }
        }
    }

    /** Publica meuiptv.local na rede (mDNS). iPhone, Mac e Windows 10+ entendem esse nome. */
    private fun announce(ip: InetAddress, port: Int) {
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            lock = wifi.createMulticastLock("meuiptv-mdns").apply { setReferenceCounted(false); acquire() }
            val dns = JmDNS.create(ip, HOST)
            jmdns = dns
            dns.registerService(ServiceInfo.create("_http._tcp.local.", "Meu IPTV", port, "Enviar lista para a TV"))
            val name = dns.hostName.removeSuffix(".").removeSuffix(".local") + ".local"
            val cur = _status.value
            if (cur is Status.Ready) _status.value = cur.copy(host = name)
        } catch (e: Exception) {
            Log.w(TAG, "mDNS indisponível: ${e.javaClass.simpleName}") // fica só o IP
        }
    }

    // ---------------- HTTP mínimo ----------------

    private fun handle(socket: Socket) = socket.use { s ->
        s.soTimeout = 30_000
        val input = BufferedInputStream(s.getInputStream())
        val out = s.getOutputStream()
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0]
        val (path, query) = parts[1].split('?', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val length = headers["content-length"]?.toLongOrNull()

        when {
            method == "GET" && (path == "/" || path == "/index.html") -> send(out, 200, "text/html; charset=utf-8", page())
            method == "GET" && path == "/favicon.ico" -> send(out, 204, "text/plain", "")
            method == "POST" && path == "/api/link" -> {
                if (length == null || length > 64 * 1024) return json(out, 400, false, "Pedido inválido.")
                val form = parseForm(String(readExactly(input, length.toInt()), Charsets.UTF_8))
                val url = when (val c = app.meuiptv.core.source.SourceUrl.check(form["url"].orEmpty())) {
                    is app.meuiptv.core.source.SourceUrl.Check.Invalid -> return json(out, 400, false, c.reason)
                    is app.meuiptv.core.source.SourceUrl.Check.Ok -> c.url
                }
                // Link de painel Xtream (get.php?username=…): entra com o login, que traz pôster, sinopse e temporadas.
                val xt = XtreamLink.parse(url)
                if (xt != null) {
                    received(xt, "Login Xtream recebido")
                    json(out, 200, true, "Pronto! A TV vai entrar com o login Xtream desse link (com pôsteres e sinopses). Se o servidor não aceitar, ela carrega o próprio link como lista M3U.")
                } else {
                    received(SourceConfig.M3u(url, epgList(form["epg"])), "Link recebido")
                    json(out, 200, true, "Pronto! A TV está carregando a lista.")
                }
            }
            method == "POST" && path == "/api/xtream" -> {
                if (length == null || length > 16 * 1024) return json(out, 400, false, "Pedido inválido.")
                val form = parseForm(String(readExactly(input, length.toInt()), Charsets.UTF_8))
                val server = form["server"].orEmpty().trim()
                val user = form["user"].orEmpty().trim()
                val pass = form["pass"].orEmpty()
                if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) return json(out, 400, false, "Preencha servidor, usuário e senha.")
                received(SourceConfig.Xtream(server, user, pass), "Login Xtream recebido")
                json(out, 200, true, "Pronto! A TV está entrando no servidor.")
            }
            method == "POST" && path == "/api/arquivo" -> {
                if (length == null) return json(out, 411, false, "Tamanho do arquivo não informado.")
                if (length > MAX_FILE) return json(out, 413, false, "Arquivo grande demais (máximo 300 MB).")
                val form = parseForm(query)
                val file = saveUpload(input, length) ?: return json(out, 400, false, "Isso não parece uma lista M3U (falta #EXTM3U / #EXTINF).")
                val mb = "%.1f".format(length / 1_048_576.0)
                received(SourceConfig.M3u("file://" + file.absolutePath, epgList(form["epg"])), "Arquivo recebido ($mb MB)")
                json(out, 200, true, "Pronto! A TV está carregando a lista.")
            }
            else -> send(out, 404, "text/plain; charset=utf-8", "Não encontrado")
        }
    }

    private fun received(config: SourceConfig, description: String) {
        _status.value = Status.Received(config, description)
    }

    /** Grava o corpo direto no disco (listas grandes nunca viram uma String) e confere se é M3U. */
    private fun saveUpload(input: InputStream, length: Long): File? {
        val dir = File(context.filesDir, "listas").apply { mkdirs() }
        val tmp = File(dir, "recebendo.tmp")
        val head = ByteArrayOutputStream()
        tmp.outputStream().use { f ->
            val buf = ByteArray(64 * 1024)
            var left = length
            var lastReport = 0L
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                f.write(buf, 0, n)
                if (head.size() < HEAD_BYTES) head.write(buf, 0, minOf(n, HEAD_BYTES - head.size()))
                left -= n
                val done = length - left
                if (done - lastReport > 256 * 1024) { _status.value = Status.Receiving(done); lastReport = done }
            }
            if (left > 0) { tmp.delete(); return null }
        }
        val text = head.toString(Charsets.UTF_8.name())
        if (!text.contains("#EXTM3U") && !text.contains("#EXTINF")) { tmp.delete(); return null }
        val dest = File(dir, "enviada.m3u")
        dest.delete()
        tmp.renameTo(dest)
        return dest
    }

    private fun epgList(raw: String?) = raw.orEmpty().split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun parseForm(s: String): Map<String, String> = s.split('&').filter { it.isNotEmpty() }.associate {
        val kv = it.split('=', limit = 2)
        URLDecoder.decode(kv[0], "UTF-8") to URLDecoder.decode(kv.getOrElse(1) { "" }, "UTF-8")
    }

    private fun readLine(input: InputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = input.read()
            if (c < 0) return if (b.size() == 0) null else b.toString("ISO-8859-1")
            if (c == '\n'.code) return b.toString("ISO-8859-1").trimEnd('\r')
            if (b.size() > 8192) return null
            b.write(c)
        }
    }

    private fun readExactly(input: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) { val r = input.read(buf, off, n - off); if (r < 0) break; off += r }
        return buf
    }

    private fun json(out: OutputStream, code: Int, ok: Boolean, msg: String) =
        send(out, code, "application/json; charset=utf-8", """{"ok":$ok,"msg":"${msg.replace("\"", "\\\"")}"}""")

    private fun send(out: OutputStream, code: Int, type: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (code) { 200 -> "OK"; 204 -> "No Content"; 404 -> "Not Found"; else -> "Error" }
        out.write(
            ("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\n" +
                "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
        )
        out.write(bytes)
        out.flush()
    }

    private fun page(): String = LanPage.html(currentEpg.joinToString(", "))

    companion object {
        private const val TAG = "LanConfig"
        const val HOST = "meuiptv"
        private val PORTS = listOf(8080, 8090, 8888)
        private const val MAX_FILE = 300L * 1024 * 1024
        private const val HEAD_BYTES = 64 * 1024

        /** IPv4 da rede local; prefere Wi-Fi/cabo a VPN e afins. */
        fun localIpv4(): InetAddress? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .sortedBy { n -> if (n.name.startsWith("wlan") || n.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
        }.getOrNull()
    }
}
