package app.meuiptv.tv.data

import android.util.Log
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.core.model.Programme
import app.meuiptv.core.net.HttpClient
import app.meuiptv.core.net.HttpException
import app.meuiptv.core.search.TextNormalizer
import app.meuiptv.core.source.M3uSource
import app.meuiptv.core.source.XtreamSource
import app.meuiptv.core.xtream.XtreamAuthException
import app.meuiptv.core.xtream.XtreamClient
import kotlinx.coroutines.withContext
import app.meuiptv.core.source.SourceConfig
import app.meuiptv.core.xmltv.EpgMatcher
import app.meuiptv.core.xmltv.XmltvParser
import app.meuiptv.tv.data.db.AppDatabase
import app.meuiptv.tv.data.db.CategoryEntity
import app.meuiptv.tv.data.db.FavoriteEntity
import app.meuiptv.tv.data.db.ItemCategoryEntity
import app.meuiptv.tv.data.db.MetaEntity
import app.meuiptv.tv.data.db.ProgrammeEntity
import app.meuiptv.tv.data.db.ProgressEntity
import app.meuiptv.tv.data.db.toEntity
import app.meuiptv.tv.data.db.toModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Filtro da lista da tela. */
sealed interface ListFilter {
    data object All : ListFilter
    data object Favorites : ListFilter
    data class Category(val id: String) : ListFilter
}

/** Onde parou um filme/episódio. */
data class Progress(val positionMs: Long, val durationMs: Long, val updatedAt: Long = 0) {
    /** Chegou perto do fim: conta como assistido. */
    val finished: Boolean get() = durationMs > 0 && positionMs >= durationMs * 0.95
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    /** Vale oferecer "continuar": passou de 30 s e não chegou a 95 %. */
    val resumable: Boolean get() = positionMs > 30_000 && (durationMs <= 0 || positionMs < durationMs * 0.95)
}

/** Nome da série de um episódio (no M3U vem de "Série S01E02"). */
val MediaItem.seriesKey: String get() = seriesTitle ?: name

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data class Running(val step: String) : SyncStatus
    data class Done(val items: Int, val epgChannels: Int, val note: String? = null) : SyncStatus
    data class Failed(val message: String, val hasCache: Boolean) : SyncStatus
}

/**
 * Fonte única de dados da UI. Abre do banco (instantâneo) e sincroniza em 2º plano:
 * 1. catálogo (lista) → grava e a UI já mostra;
 * 2. EPG → casa canais (EpgMatcher) e grava a programação.
 */
class CatalogRepository(
    private val db: AppDatabase,
    private val http: HttpClient,
    private val settings: SourceSettings,
    private val scope: CoroutineScope,
) {
    private val catalog = db.catalog()
    private val epg = db.epg()
    private val user = db.user()

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status
    private var syncJob: Job? = null

    fun source(): SourceConfig? = settings.load()

    fun saveSource(config: SourceConfig) {
        settings.save(config)
        sourceChanged = true // a próxima carga não aproveita episódios da fonte anterior
        sync(force = true)
    }

    @Volatile private var sourceChanged = false

    private fun xtream(): XtreamClient? = (settings.load() as? SourceConfig.Xtream)?.let { XtreamClient(http, it.credentials) }

    /** Ao abrir o app: só sincroniza se o cache estiver velho (ou vazio). */
    fun syncIfStale() {
        scope.launch(Dispatchers.IO) {
            val last = user.meta(META_LAST_SYNC)?.toLongOrNull() ?: 0
            val empty = catalog.count() == 0
            if (empty || System.currentTimeMillis() - last > STALE_MS) {
                // Com cache, a tela abre na hora e a atualização espera um pouco: a abertura e a primeira navegação ficam livres.
                if (!empty) kotlinx.coroutines.delay(STARTUP_SYNC_DELAY_MS)
                sync(force = true)
            } else _status.value = SyncStatus.Idle
        }
    }

    fun sync(force: Boolean = false) {
        if (syncJob?.isActive == true && !force) return
        syncJob?.cancel()
        val config = settings.load() ?: return
        // Prioridade baixa: baixar, interpretar e salvar a lista nunca disputa com a navegação.
        syncJob = scope.launch(BackgroundWork) {
            val hasCache = catalog.count() > 0
            try {
                val source = when (config) {
                    is SourceConfig.M3u -> M3uSource(http, config)
                    is SourceConfig.Xtream -> XtreamSource(http, config)
                }
                _status.value = SyncStatus.Running(if (config is SourceConfig.Xtream) "Entrando no servidor…" else "Baixando lista…")
                val snap = source.load()
                if (snap.items.isEmpty()) throw app.meuiptv.core.source.EmptyPlaylistException()

                _status.value = SyncStatus.Running("Salvando ${snap.items.size} itens…")
                saveCatalog(snap.items, keepEpisodes = config is SourceConfig.Xtream && !sourceChanged)
                sourceChanged = false
                user.putMeta(MetaEntity(META_LAST_SYNC, System.currentTimeMillis().toString()))

                var matched = 0
                var note: String? = snap.note
                if (snap.epgUrls.isNotEmpty()) {
                    _status.value = SyncStatus.Running("Baixando programação…")
                    matched = runCatching { syncEpg(snap.epgUrls, snap.items) }
                        .getOrElse { e -> note = "Programação indisponível (${friendly(e)})"; 0 }
                } else if (snap.skippedEpgUrls > 0) {
                    note = "A lista indica ${snap.skippedEpgUrls} guias de programação; informe um em Ajustes."
                }
                _status.value = SyncStatus.Done(snap.items.size, matched, note)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Sem URL nem mensagem bruta: podem ter credenciais. Status e Content-Type ficam no log "MeuIptvHttp".
                Log.w(TAG, "sync falhou [${errorKind(e)}]: ${e.javaClass.simpleName}")
                _status.value = SyncStatus.Failed(friendly(e), hasCache)
            }
        }
    }

    private suspend fun saveCatalog(items: List<MediaItem>, keepEpisodes: Boolean) {
        val entities = items.mapIndexed { i, it -> it.toEntity(sort = i) }
        val links = ArrayList<ItemCategoryEntity>(items.size)
        items.forEachIndexed { i, it -> it.categories.distinct().forEach { c -> links += ItemCategoryEntity(it.kind.name, c, it.id, i) } }
        // Categorias na ordem em que aparecem na lista; "Undefined" (iptv-org) vira "Outros".
        val cats = LinkedHashMap<Pair<Kind, String>, Int>()
        items.forEach { it.categories.distinct().forEach { c -> cats.merge(it.kind to c, 1, Int::plus) } }
        val catEntities = cats.entries.mapIndexed { i, (k, n) ->
            CategoryEntity(k.first.name, k.second, displayCategory(k.second), n, i)
        }
        catalog.replaceCatalog(entities, links, catEntities, keepEpisodes)
    }

    /** Baixa os EPGs, casa com os canais ao vivo e grava a janela agora−1h … +12h. Devolve canais casados. */
    private suspend fun syncEpg(urls: List<String>, items: List<MediaItem>): Int {
        val now = System.currentTimeMillis()
        val from = now - 3_600_000
        val to = now + 12 * 3_600_000
        val programmes = HashMap<String, List<Programme>>()
        val names = HashMap<String, List<String>>()
        for (url in urls) {
            val data = http.getStream(url) { XmltvParser.parse(it, from, to) }
            data.programmes.forEach { (k, v) -> programmes.putIfAbsent(k, v) }
            data.channelNames.forEach { (k, v) -> names.putIfAbsent(k, v) }
        }
        val matcher = EpgMatcher(names)
        val keys = HashMap<String, String?>()
        val used = HashSet<String>()
        items.filter { it.kind == Kind.LIVE }.forEach { item ->
            val key = matcher.match(item)?.takeIf { programmes.containsKey(it) }
            keys[item.id] = key
            if (key != null) used += key
        }
        catalog.setEpgKeys(keys)
        epg.replace(used.flatMap { k ->
            programmes[k].orEmpty().map { ProgrammeEntity(channelKey = k, startMs = it.startMs, endMs = it.endMs, title = it.title, description = it.description) }
        })
        return keys.values.count { it != null }
    }

    // ---------- Leitura para a UI ----------

    fun categories(kind: Kind): Flow<List<CategoryEntity>> = catalog.categories(kind.name)

    fun page(kind: Kind, filter: ListFilter): Flow<PagingData<MediaItem>> =
        Pager(PagingConfig(pageSize = 60, prefetchDistance = 30, enablePlaceholders = false)) {
            when (filter) {
                ListFilter.All -> catalog.pageAll(kind.name)
                ListFilter.Favorites -> catalog.pageFavorites(kind.name)
                is ListFilter.Category -> catalog.pageByCategory(kind.name, filter.id)
            }
        }.flow.map { data -> data.map { it.toModel() } }

    /**
     * Resultados da aba Buscar, por tipo. Sem acento e sem caixa ("sao" acha "São Paulo").
     * Séries do M3U vêm como episódios: sai uma por série.
     */
    suspend fun searchAll(query: String, perKind: Int = 40): Map<Kind, List<MediaItem>> = withContext(Dispatchers.IO) {
        val q = TextNormalizer.normalize(query).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        if (q.isEmpty()) return@withContext emptyMap()
        Kind.entries.associateWith { kind ->
            val raw = catalog.searchKind(kind.name, q, if (kind == Kind.SERIES) perKind * 6 else perKind).map { it.toModel() }
            if (kind == Kind.SERIES) raw.distinctBy { it.seriesKey }.take(perKind) else raw
        }
    }

    fun search(query: String): Flow<PagingData<MediaItem>> =
        Pager(PagingConfig(pageSize = 60)) { catalog.pageSearch(TextNormalizer.normalize(query)) }
            .flow.map { data -> data.map { it.toModel() } }

    suspend fun ids(kind: Kind, filter: ListFilter): List<String> = when (filter) {
        ListFilter.All -> catalog.idsAll(kind.name)
        ListFilter.Favorites -> catalog.idsFavorites(kind.name)
        is ListFilter.Category -> catalog.idsByCategory(kind.name, filter.id)
    }

    suspend fun item(id: String): MediaItem? = catalog.item(id)?.toModel()

    /** chave do EPG → programa no ar agora. */
    fun nowPlaying(now: Long): Flow<Map<String, Programme>> = epg.nowPlaying(now).map { list ->
        list.associate { it.channelKey to Programme(it.channelKey, it.startMs, it.endMs, it.title, it.description) }
    }

    suspend fun upcoming(epgKey: String, limit: Int = 4): List<Programme> =
        epg.upcoming(epgKey, System.currentTimeMillis(), limit).map { Programme(it.channelKey, it.startMs, it.endMs, it.title, it.description) }

    // ---------- Filmes e séries ----------

    /** Prateleiras por categoria. Séries: um item por série (o 1º episódio a representa). */
    suspend fun shelfItems(kind: Kind, category: String, limit: Int = 40): List<MediaItem> = when (kind) {
        Kind.SERIES -> catalog.seriesIn(category, limit)
        else -> catalog.moviesIn(category, limit)
    }.map { it.toModel() }

    suspend fun episodes(series: String): List<MediaItem> = catalog.episodes(series).map { it.toModel() }

    /**
     * Série aberta: o item que a representa e os episódios. M3U: tudo já está no banco.
     * Xtream: pede os episódios ao servidor (e guarda, para "Continuar" e para abrir sem rede).
     */
    suspend fun seriesDetail(item: MediaItem): Pair<MediaItem, List<MediaItem>> = withContext(Dispatchers.IO) {
        val key = item.seriesKey
        val container = catalog.seriesContainer(key)?.toModel()
        if (container == null) {
            val eps = catalog.episodes(key).map { it.toModel() }
            return@withContext (eps.firstOrNull() ?: item) to eps
        }
        val fresh = runCatching { xtream()?.episodes(container) }.getOrNull()
        if (!fresh.isNullOrEmpty()) {
            catalog.insertItems(fresh.mapIndexed { i, e -> e.toEntity(sort = EPISODE_SORT + i) })
        }
        container to (fresh?.takeIf { it.isNotEmpty() } ?: catalog.episodes(key).map { it.toModel() })
    }

    /** Filme do Xtream sem sinopse: busca os detalhes uma vez e guarda. */
    suspend fun movieDetail(item: MediaItem): MediaItem = withContext(Dispatchers.IO) {
        if (!item.id.startsWith("x:v:") || !item.plot.isNullOrBlank()) return@withContext item
        val full = runCatching { xtream()?.movieDetails(item) }.getOrNull() ?: return@withContext item
        catalog.item(item.id)?.let { old -> catalog.insertItems(listOf(full.toEntity(sort = old.sort, epgKey = old.epgKey))) }
        full
    }

    fun inProgress(kind: Kind): Flow<List<MediaItem>> = catalog.inProgress(kind.name).map { l -> l.map { it.toModel() } }

    fun favorites(kind: Kind): Flow<List<MediaItem>> = catalog.favorites(kind.name).map { l -> l.map { it.toModel() } }

    // ---------- Início ----------

    private fun Flow<List<app.meuiptv.tv.data.db.ItemEntity>>.models() = map { l -> l.map { it.toModel() } }

    fun inProgressVod(): Flow<List<MediaItem>> = catalog.inProgressVod().models()
    fun favoritesVod(): Flow<List<MediaItem>> = catalog.favoritesVod().models()
    fun firstOf(kind: Kind, limit: Int): Flow<List<MediaItem>> =
        (if (kind == Kind.SERIES) catalog.firstSeries(limit) else catalog.firstOf(kind.name, limit)).models()

    /** itemId → progresso salvo (para barras e "continuar de"). */
    fun progress(): Flow<Map<String, Progress>> = user.allProgress().map { l -> l.associate { it.itemId to Progress(it.positionMs, it.durationMs, it.updatedAt) } }

    suspend fun progressOf(id: String): Progress? = user.progress(id)?.let { Progress(it.positionMs, it.durationMs, it.updatedAt) }

    suspend fun saveProgress(id: String, positionMs: Long, durationMs: Long) =
        user.saveProgress(ProgressEntity(id, positionMs, durationMs, System.currentTimeMillis()))

    fun favoriteIds(): Flow<Set<String>> = user.favoriteIds().map { it.toSet() }

    suspend fun toggleFavorite(id: String) {
        if (user.isFavorite(id)) user.removeFavorite(id) else user.addFavorite(FavoriteEntity(id, System.currentTimeMillis()))
    }

    companion object {
        private const val TAG = "CatalogRepository"
        private const val META_LAST_SYNC = "last_sync"
        private const val STALE_MS = 6 * 3_600_000L
        private const val STARTUP_SYNC_DELAY_MS = 45_000L
        /** Episódios do Xtream entram depois das séries: a série continua representando o grupo nas prateleiras. */
        private const val EPISODE_SORT = 10_000_000

        fun displayCategory(raw: String) = when (raw.lowercase()) {
            "undefined", "sem grupo", "" -> "Outros"
            else -> raw
        }

        /** As quatro categorias que a pessoa precisa distinguir para saber o que fazer. */
        enum class ErrorKind(val label: String) { AUTH("Login"), CONNECTION("Conexão"), FORMAT("Formato"), EMPTY("Lista vazia"), OTHER("Erro") }

        fun errorKind(e: Throwable): ErrorKind = when (e) {
            is XtreamAuthException -> ErrorKind.AUTH
            is HttpException -> when (e.code) {
                401, 403, 407, 511 -> ErrorKind.AUTH
                else -> ErrorKind.CONNECTION
            }
            is app.meuiptv.core.source.EmptyPlaylistException -> ErrorKind.EMPTY
            is app.meuiptv.core.source.PlaylistFormatException,
            is app.meuiptv.core.xtream.XtreamResponseException -> ErrorKind.FORMAT
            is IllegalArgumentException ->
                if (e.javaClass.name.contains("serialization", ignoreCase = true)) ErrorKind.FORMAT else ErrorKind.OTHER
            is java.io.IOException -> ErrorKind.CONNECTION // DNS, recusa, timeout, SSL, conexão caída
            else -> ErrorKind.OTHER
        }

        fun friendly(e: Throwable): String {
            val kind = errorKind(e)
            val detail = when (e) {
                is UnknownHostException -> "servidor não encontrado. Confira o endereço e a internet da TV."
                is java.net.ConnectException -> "o servidor recusou a conexão. Confira a porta ou se ele está no ar."
                is SocketTimeoutException -> "o servidor demorou demais para responder."
                is javax.net.ssl.SSLException -> "falha no certificado HTTPS. Tente o mesmo link com http://."
                is java.io.EOFException -> "a conexão caiu no meio do download."
                is HttpException -> when (e.code) {
                    401, 403 -> "acesso negado pelo servidor (HTTP ${e.code}): usuário, senha ou assinatura."
                    404 -> e.message?.takeIf { "enviada" in it } ?: "lista não encontrada (HTTP 404). Confira o link."
                    in 500..599 -> "o servidor está com problema (HTTP ${e.code}). Tente mais tarde."
                    else -> "o servidor respondeu HTTP ${e.code}."
                }
                is IllegalArgumentException ->
                    if (kind == ErrorKind.FORMAT) "o servidor não respondeu como um servidor Xtream."
                    else "endereço inválido."
                is java.io.IOException -> "falha de rede (${e.javaClass.simpleName})."
                else -> e.message ?: e.javaClass.simpleName
            }
            return "${kind.label}: ${detail.replaceFirstChar { it.lowercase() }}"
        }
    }
}
