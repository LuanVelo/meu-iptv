package app.meuiptv.core.xtream

import app.meuiptv.core.model.Catalog
import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.core.model.Programme
import app.meuiptv.core.net.HttpClient
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.decodeToSequence
import kotlinx.serialization.json.jsonObject
import java.io.BufferedInputStream
import java.net.URLEncoder
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class XtreamCredentials(val server: String, val user: String, val pass: String) {
    /**
     * Só o endereço do servidor (esquema://host:porta[/subpasta]), sem barra final. Aceita o que a pessoa colar:
     * sem http://, com `/player_api.php`, `/get.php?username=…` ou `/xmltv.php` no fim.
     */
    val base: String = normalizeServer(server)

    companion object {
        private val API_FILES = Regex("/(player_api|get|xmltv|panel_api)\\.php$", RegexOption.IGNORE_CASE)
        fun normalizeServer(raw: String): String {
            var s = raw.trim().substringBefore('#').substringBefore('?').trimEnd('/')
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            return s.replace(API_FILES, "").trimEnd('/')
        }
    }

    // Nunca logar: contém a senha.
    override fun toString() = "XtreamCredentials(server=$base, user=$user, pass=***)"
}

data class AccountInfo(val active: Boolean, val status: String?, val expiresAtMs: Long?, val maxConnections: Int?)

class XtreamAuthException(message: String) : Exception(message)

/** O servidor respondeu, mas não com a API Xtream (página HTML, resposta vazia, texto solto). */
class XtreamResponseException(message: String) : Exception(message)

/** URLs de stream do Xtream. Contêm usuário e senha: não logar. */
class XtreamUrls(private val c: XtreamCredentials) {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    fun api(action: String? = null, extra: String = ""): String =
        "${c.base}/player_api.php?username=${enc(c.user)}&password=${enc(c.pass)}" +
            (action?.let { "&action=$it" } ?: "") + extra
    fun live(id: Long, ext: String = "m3u8") = "${c.base}/live/${enc(c.user)}/${enc(c.pass)}/$id.$ext"
    fun movie(id: Long, ext: String) = "${c.base}/movie/${enc(c.user)}/${enc(c.pass)}/$id.$ext"
    fun episode(id: Long, ext: String) = "${c.base}/series/${enc(c.user)}/${enc(c.pass)}/$id.$ext"
    fun xmltv() = "${c.base}/xmltv.php?username=${enc(c.user)}&password=${enc(c.pass)}"
}

class XtreamClient(private val http: HttpClient, creds: XtreamCredentials) {
    val urls = XtreamUrls(creds)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private suspend fun get(action: String? = null, extra: String = ""): JsonElement =
        parse(http.getText(urls.api(action, extra)))

    internal fun parse(body: String): JsonElement {
        val text = body.trimStart('\uFEFF').trim()
        if (text.isEmpty()) throw XtreamResponseException(
            "O servidor respondeu vazio. Confira o endereço e se a conta está ativa.")
        if (text.startsWith("<")) throw XtreamResponseException(
            "O servidor respondeu uma página, não a API Xtream. No campo Servidor use só http://endereço:porta.")
        return runCatching { json.parseToJsonElement(text) }.getOrElse {
            throw XtreamResponseException("O servidor não respondeu como um servidor Xtream (\"${text.take(60)}\").")
        }
    }

    suspend fun login(): AccountInfo {
        val root = get() as? JsonObject ?: throw XtreamAuthException("Resposta inválida do servidor.")
        val ui = root["user_info"] as? JsonObject ?: throw XtreamAuthException("Login Xtream recusado.")
        if (ui.int("auth") == 0) throw XtreamAuthException("Login Xtream recusado.")
        return AccountInfo(
            active = ui.str("status").equals("Active", ignoreCase = true),
            status = ui.str("status"),
            expiresAtMs = ui.long("exp_date")?.times(1000),
            maxConnections = ui.int("max_connections"),
        )
    }

    /**
     * Avisos da última chamada a [catalog] (ex.: "Filmes não carregaram"). Uma seção que falha não derruba as outras,
     * mas também não some calada.
     */
    var warnings: List<String> = emptyList()
        private set

    /**
     * Lê uma lista grande da API item a item, direto da rede: painéis têm dezenas de milhares de filmes e o JSON
     * inteiro em memória (texto + árvore) estoura o limite de uma TV.
     */
    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun stream(action: String, each: (JsonObject) -> Unit) {
        http.getStream(urls.api(action)) { raw ->
            val input = BufferedInputStream(raw)
            input.mark(16)
            var b = input.read()
            while (b == 0xEF || b == 0xBB || b == 0xBF || (b >= 0 && b.toChar().isWhitespace())) { input.mark(16); b = input.read() }
            if (b < 0) return@getStream // resposta vazia = seção vazia
            if (b == '<'.code) throw XtreamResponseException(
                "O servidor respondeu uma página, não a API Xtream. No campo Servidor use só http://endereço:porta.")
            input.reset()
            try {
                json.decodeToSequence(input, JsonElement.serializer(), DecodeSequenceMode.AUTO_DETECT).forEach { e ->
                    when (e) {
                        is JsonObject -> each(e)
                        is JsonArray -> e.forEach { (it as? JsonObject)?.let(each) }
                        else -> Unit
                    }
                }
            } catch (e: SerializationException) {
                throw XtreamResponseException("O servidor mandou dados quebrados em $action.")
            }
        }
    }

    /** Baixa categorias e itens das três seções, uma de cada vez. Ao vivo é obrigatório; filmes e séries, não. */
    suspend fun catalog(): Catalog {
        val warn = ArrayList<String>()
        suspend fun optional(label: String, block: suspend () -> Unit) {
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                warn += "$label não carregaram (${e.message ?: e.javaClass.simpleName})."
            }
        }

        // Um dicionário por seção: painéis repetem o mesmo category_id em canais, filmes e séries.
        fun names(cats: JsonElement?) = cats.objects().mapNotNull { c -> c.str("category_id")?.let { it to (c.str("category_name") ?: it) } }.toMap()
        val liveNames = names(get("get_live_categories"))
        var vodNames = emptyMap<String, String>()
        var seriesNames = emptyMap<String, String>()
        // A UI agrupa por NOME de categoria (igual ao M3U): o id numérico do Xtream não aparece na tela.
        fun cat(o: JsonObject, names: Map<String, String>) = o.str("category_id")?.let { names[it] ?: it } ?: ""
        val items = ArrayList<MediaItem>()
        stream("get_live_streams") { o ->
            val id = o.long("stream_id") ?: return@stream
            val c = cat(o, liveNames)
            items += MediaItem(
                id = "x:l:$id", kind = Kind.LIVE, name = o.str("name") ?: "Sem nome",
                categoryId = c, logo = o.str("stream_icon"),
                streamUrl = urls.live(id), fallbackUrl = urls.live(id, "ts"),
                epgChannelId = o.str("epg_channel_id"), remoteId = id, hasArchive = o.int("tv_archive") == 1,
                channelNumber = o.int("num"),
            )
        }
        optional("Filmes") {
            vodNames = names(get("get_vod_categories"))
            val start = items.size
            try {
                stream("get_vod_streams") { o ->
                    val id = o.long("stream_id") ?: return@stream
                    val name = o.str("name") ?: "Sem nome"
                    items += MediaItem(
                        id = "x:v:$id", kind = Kind.MOVIE, name = cleanTitle(name),
                        categoryId = cat(o, vodNames), poster = o.str("stream_icon"),
                        streamUrl = urls.movie(id, o.str("container_extension") ?: "mp4"),
                        remoteId = id, rating = rating(o), year = o.int("year") ?: yearOf(name), plot = o.str("plot"),
                    )
                }
            } catch (e: Exception) { while (items.size > start) items.removeAt(items.size - 1); throw e }
        }
        optional("Séries") {
            seriesNames = names(get("get_series_categories"))
            val start = items.size
            try {
                stream("get_series") { o ->
                    val id = o.long("series_id") ?: return@stream
                    val name = o.str("name") ?: "Sem nome"
                    // A série é um item só (sem stream); os episódios vêm de get_series_info quando o detalhe abre.
                    items += MediaItem(
                        id = "x:s:$id", kind = Kind.SERIES, name = cleanTitle(name), seriesTitle = cleanTitle(name),
                        categoryId = cat(o, seriesNames), poster = o.str("cover"), backdrop = firstImage(o["backdrop_path"]),
                        remoteId = id, rating = rating(o), plot = o.str("plot"),
                        year = o.int("year") ?: o.str("releaseDate")?.take(4)?.toIntOrNull() ?: yearOf(name),
                    )
                }
            } catch (e: Exception) { while (items.size > start) items.removeAt(items.size - 1); throw e }
        }
        warnings = warn
        return Catalog.of(items)
    }

    /** Episódios de uma série (get_series_info). [series] é o item da série, que empresta nome, pôster e categoria. */
    suspend fun episodes(series: MediaItem): List<MediaItem> {
        val sid = series.remoteId ?: return emptyList()
        val root = get("get_series_info", "&series_id=$sid") as? JsonObject ?: return emptyList()
        // "episodes" vem como objeto { "1": [...], "2": [...] } ou, em alguns painéis, como lista de listas.
        val groups: List<JsonElement> = when (val e = root["episodes"]) {
            is JsonObject -> e.values.toList()
            is JsonArray -> e.toList()
            else -> emptyList()
        }
        val out = ArrayList<MediaItem>()
        groups.forEach { g ->
            val list = if (g is JsonArray) g.objects() else listOfNotNull(g as? JsonObject)
            list.forEach { o ->
                val id = o.long("id") ?: return@forEach
                val info = o["info"] as? JsonObject
                val season = o.int("season")
                val ep = o.int("episode_num")
                out += MediaItem(
                    id = "x:e:$id", kind = Kind.SERIES,
                    name = o.str("title")?.let(::cleanTitle) ?: "Episódio ${ep ?: ""}".trim(),
                    categoryId = series.categoryId, seriesTitle = series.seriesTitle ?: series.name,
                    season = season, episode = ep,
                    streamUrl = urls.episode(id, o.str("container_extension") ?: "mp4"), remoteId = id,
                    plot = info?.str("plot"), logo = info?.str("movie_image"),
                    poster = series.poster, backdrop = series.backdrop, year = series.year,
                )
            }
        }
        return out.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))
    }

    /** Detalhes de um filme (get_vod_info): sinopse, fundo, ano. Devolve o item enriquecido. */
    suspend fun movieDetails(movie: MediaItem): MediaItem {
        val vid = movie.remoteId ?: return movie
        val root = get("get_vod_info", "&vod_id=$vid") as? JsonObject ?: return movie
        val info = root["info"] as? JsonObject ?: return movie
        return movie.copy(
            plot = info.str("plot") ?: info.str("description") ?: movie.plot,
            backdrop = firstImage(info["backdrop_path"]) ?: movie.backdrop,
            poster = movie.poster ?: info.str("movie_image") ?: info.str("cover_big"),
            year = movie.year ?: info.int("year") ?: info.str("releasedate")?.take(4)?.toIntOrNull(),
            rating = movie.rating ?: rating(info),
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun shortEpg(streamId: Long, limit: Int = 5): List<Programme> {
        val root = get("get_short_epg", "&stream_id=$streamId&limit=$limit") as? JsonObject ?: return emptyList()
        fun b64(s: String?) = s?.let { runCatching { Base64.decode(it).decodeToString() }.getOrDefault(it) }.orEmpty()
        return root["epg_listings"].objects().map {
            Programme(
                channelId = streamId.toString(),
                startMs = (it.long("start_timestamp") ?: 0) * 1000,
                endMs = (it.long("stop_timestamp") ?: 0) * 1000,
                title = b64(it.str("title")),
                description = b64(it.str("description")),
            )
        }
    }
}

// ---- JSON tolerante: o Xtream manda números como string, nulos, arrays vazios no lugar de objetos ----
internal fun JsonElement?.objects(): List<JsonObject> =
    (this as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

internal fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeUnless { it.content == "null" }?.content?.takeIf { it.isNotBlank() }

internal fun JsonObject.long(key: String): Long? = str(key)?.toDoubleOrNull()?.toLong()
internal fun JsonObject.int(key: String): Int? = long(key)?.toInt()

/** backdrop_path vem como lista de URLs, como string ou vazio. */
internal fun firstImage(e: JsonElement?): String? = when (e) {
    is JsonArray -> e.firstNotNullOfOrNull { (it as? JsonPrimitive)?.content?.takeIf { s -> s.startsWith("http") } }
    is JsonPrimitive -> e.content.takeIf { it.startsWith("http") }
    else -> null
}

/** Nota 0–10; "0" e vazio = sem nota. */
internal fun rating(o: JsonObject): String? =
    (o.str("rating") ?: o.str("rating_5based")?.toDoubleOrNull()?.times(2)?.toString())
        ?.toDoubleOrNull()?.takeIf { it > 0 }?.let { "%.1f".format(java.util.Locale.US, it) }

private val YEAR = Regex("""[\(\[]((?:19|20)\d{2})[\)\]]""")
internal fun yearOf(name: String): Int? = YEAR.find(name)?.groupValues?.get(1)?.toIntOrNull()

/** "Metropolis (1927)" → "Metropolis". O ano vai para o campo próprio. */
internal fun cleanTitle(name: String): String = name.replace(YEAR, "").trim().ifEmpty { name }
