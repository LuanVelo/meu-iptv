package app.meuiptv.tv.data

import android.util.Log
import app.meuiptv.core.net.HttpClient
import app.meuiptv.core.net.HttpException
import app.meuiptv.core.source.SourceUrl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.ContinuationInterceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Implementação Android do HttpClient do core. Sem CORS: é nativo. */
class OkHttpTransport(private val client: OkHttpClient) : HttpClient {

    override suspend fun getText(url: String): String = withContext(dispatcher()) {
        localFile(url)?.readText() ?: call(url).use { it.body!!.string() }
    }

    override suspend fun <T> getStream(url: String, block: (InputStream) -> T): T = withContext(dispatcher()) {
        localFile(url)?.inputStream()?.use(block) ?: call(url).use { r -> r.body!!.byteStream().use(block) }
    }

    /** A sincronização roda em BackgroundWork: o parse da lista (dentro de getStream) fica lá também, em prioridade baixa. */
    private suspend fun dispatcher(): CoroutineDispatcher =
        if (currentCoroutineContext()[ContinuationInterceptor] === BackgroundWork) BackgroundWork else Dispatchers.IO

    /** Lista enviada pela rede fica salva na TV como file://… (ver LanConfigServer). */
    private fun localFile(url: String): File? {
        if (!url.startsWith("file://")) return null
        val f = File(url.removePrefix("file://"))
        if (!f.exists()) throw HttpException(404, "A lista enviada não está mais na TV. Envie de novo.")
        return f
    }

    /**
     * Registra cada resposta (status, Content-Type, tamanho) para diagnosticar listas que falham.
     * O link passa por SourceUrl.redact: nunca vai usuário, senha ou token para o log.
     */
    private fun call(url: String): Response {
        val safe = SourceUrl.redact(url)
        val started = System.currentTimeMillis()
        val r = try {
            client.newCall(Request.Builder().url(url).build()).execute()
        } catch (e: IOException) {
            Log.w(TAG, "GET $safe -> falha de conexão: ${e.javaClass.simpleName}")
            throw e
        }
        val type = r.header("Content-Type") ?: "-"
        val length = r.header("Content-Length") ?: "?"
        val redirected = if (r.priorResponse != null) " (redirecionado para ${SourceUrl.redact(r.request.url.toString())})" else ""
        Log.i(TAG, "GET $safe -> HTTP ${r.code} · $type · $length bytes · ${System.currentTimeMillis() - started} ms$redirected")
        if (!r.isSuccessful) {
            r.close()
            // Não incluir a URL: pode conter usuário e senha do Xtream.
            throw HttpException(r.code, "Servidor respondeu ${r.code}")
        }
        return r
    }

    private companion object {
        const val TAG = "MeuIptvHttp"
    }
}
