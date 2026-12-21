package app.meuiptv.core.source

import app.meuiptv.core.m3u.M3uParser
import app.meuiptv.core.model.MediaItem
import app.meuiptv.core.net.HttpClient
import app.meuiptv.core.xtream.XtreamClient
import app.meuiptv.core.xtream.XtreamCredentials
import java.net.URI
import java.net.URLDecoder

/** Configuração da fonte escolhida pelo usuário. Fica só no aparelho. */
sealed interface SourceConfig {
    /** `epgUrls` vazias = usar as que a própria lista indicar (se forem poucas). */
    data class M3u(val url: String, val epgUrls: List<String> = emptyList()) : SourceConfig

    /**
     * `m3uLink`: o link `get.php` original, quando o login foi tirado dele. Muitos servidores entregam a lista
     * por esse link mas bloqueiam ou mudam a API (`player_api.php`): aí o app carrega o link como M3U.
     */
    data class Xtream(val server: String, val user: String, val pass: String, val m3uLink: String? = null) : SourceConfig {
        val credentials get() = XtreamCredentials(server, user, pass)
        override fun toString() = "Xtream(server=$server, user=$user, pass=***, m3uLink=${if (m3uLink != null) "***" else "-"})"
    }
}

/** Resultado de uma carga completa da fonte. */
data class SourceSnapshot(
    val items: List<MediaItem>,
    /** URLs de EPG a usar (já decididas: as do usuário ou as da lista). */
    val epgUrls: List<String>,
    /** Quantas URLs de EPG a lista indicou e foram ignoradas por serem muitas. */
    val skippedEpgUrls: Int = 0,
    /** Aviso para a pessoa (ex.: a API Xtream falhou e a lista veio pelo link M3U). */
    val note: String? = null,
)

/** M3U e Xtream entregam o mesmo formato; a UI não sabe de qual fonte veio. */
interface CatalogSource {
    suspend fun load(): SourceSnapshot
}

class M3uSource(private val http: HttpClient, private val config: SourceConfig.M3u) : CatalogSource {
    override suspend fun load(): SourceSnapshot {
        var listEpg = emptyList<String>()
        var firstLine: String? = null
        var sawExt = false
        val items = http.getStream(config.url) { stream ->
            val lines = stream.bufferedReader().lineSequence().onEach { raw ->
                val l = raw.trimStart('\uFEFF').trim()
                if (firstLine == null && l.isNotEmpty()) {
                    firstLine = l
                    // Página de erro/login ou JSON no lugar da lista: para logo, sem ler o resto.
                    if (l.startsWith("<") || l.startsWith("{") || l.startsWith("[")) throw formatError(l)
                }
                if (!sawExt && l.startsWith("#EXT", ignoreCase = true)) sawExt = true
            }
            M3uParser.parse(lines) { listEpg = it.epgUrls }.toList()
        }
        if (items.isEmpty()) {
            if (firstLine == null) throw EmptyPlaylistException("O servidor respondeu, mas o arquivo da lista está vazio.")
            if (!sawExt) throw formatError(firstLine!!)
            throw EmptyPlaylistException()
        }
        return when {
            config.epgUrls.isNotEmpty() -> SourceSnapshot(items, config.epgUrls)
            // Listas como a Free-TV indicam ~100 arquivos de EPG: baixar tudo não é viável numa TV.
            listEpg.size <= MAX_AUTO_EPG -> SourceSnapshot(items, listEpg)
            else -> SourceSnapshot(items, emptyList(), skippedEpgUrls = listEpg.size)
        }
    }

    companion object {
        const val MAX_AUTO_EPG = 3

        private fun formatError(first: String) = PlaylistFormatException(
            when {
                first.startsWith("<") -> "O link abriu uma página da web, não uma lista M3U. Confira o link ou o login."
                first.startsWith("{") || first.startsWith("[") -> "O link respondeu dados de API, não uma lista M3U. Se for Xtream, use o Login Xtream."
                else -> "O conteúdo do link não é uma lista M3U (falta #EXTM3U / #EXTINF)."
            },
        )
    }
}

/**
 * Fonte Xtream Codes: confere o login, baixa as três seções e usa o guia do próprio servidor (xmltv.php).
 * Séries entram como um item por série; os episódios chegam depois, quando o detalhe abre.
 */
class XtreamSource(private val http: HttpClient, private val config: SourceConfig.Xtream) : CatalogSource {
    val client = XtreamClient(http, config.credentials)

    override suspend fun load(): SourceSnapshot {
        val api = try {
            client.login() // XtreamAuthException com mensagem clara se usuário/senha estiverem errados
            val catalog = client.catalog()
            if (catalog.items.isEmpty()) throw EmptyPlaylistException("O servidor Xtream não tem nenhum canal, filme ou série nessa conta.")
            return SourceSnapshot(catalog.items, listOf(client.urls.xmltv()), note = client.warnings.joinToString(" ").ifEmpty { null })
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        // Plano B: o mesmo link get.php como lista M3U (sem pôster/sinopse, mas com tudo que a lista tiver).
        val link = config.m3uLink ?: throw api
        val snap = try {
            M3uSource(http, SourceConfig.M3u(link)).load()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (m3u: Exception) {
            // Login recusado explica mais que o erro do M3U; nos outros casos vale o erro do link que a pessoa colou.
            throw if (api is app.meuiptv.core.xtream.XtreamAuthException) api else m3u
        }
        val epg = snap.epgUrls.ifEmpty { listOf(client.urls.xmltv()) }
        return snap.copy(epgUrls = epg, note = "A API Xtream não respondeu; a lista veio pelo link M3U (sem pôsteres e sinopses).")
    }
}

/** Reconhece um link M3U gerado por painel Xtream (get.php?username=…&password=…) e tira dele o login. */
object XtreamLink {
    fun parse(url: String): SourceConfig.Xtream? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host == null) return null
        if (!uri.path.orEmpty().endsWith("/get.php") && !uri.path.orEmpty().endsWith("/player_api.php")) return null
        val q = uri.rawQuery.orEmpty().split('&').mapNotNull {
            val kv = it.split('=', limit = 2)
            if (kv.size == 2) URLDecoder.decode(kv[0], "UTF-8") to URLDecoder.decode(kv[1], "UTF-8") else null
        }.toMap()
        val user = q["username"]?.takeIf { it.isNotBlank() } ?: return null
        val pass = q["password"]?.takeIf { it.isNotBlank() } ?: return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        val base = uri.path.substringBeforeLast('/') // painéis instalados em subpasta
        val m3uLink = if (uri.path.orEmpty().endsWith("/get.php")) url.trim() else null
        return SourceConfig.Xtream("${uri.scheme.lowercase()}://${uri.host}$port$base", user, pass, m3uLink)
    }
}