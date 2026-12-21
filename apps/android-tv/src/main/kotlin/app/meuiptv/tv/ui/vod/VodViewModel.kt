package app.meuiptv.tv.ui.vod

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.tv.MeuIptvApp
import app.meuiptv.tv.data.Progress
import app.meuiptv.tv.data.seriesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Uma prateleira horizontal. */
data class Shelf(val key: String, val title: String, val items: List<MediaItem>)

/** Detalhe aberto: um filme, ou uma série com seus episódios (o 1º episódio representa a série). */
/** [loading] = episódios ainda chegando do servidor (Xtream). */
data class Detail(val item: MediaItem, val episodes: List<MediaItem> = emptyList(), val loading: Boolean = false) {
    val isSeries get() = item.kind == Kind.SERIES
    val title get() = if (isSeries) item.seriesKey else item.name
}

/** Filme ou episódio tocando em tela cheia. */
data class VodPlaying(val item: MediaItem, val resumeAtMs: Long, val title: String, val subtitle: String, val next: MediaItem?)

@OptIn(ExperimentalCoroutinesApi::class)
class VodViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as MeuIptvApp).container.repository

    val progress: StateFlow<Map<String, Progress>> =
        repo.progress().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val favorites: StateFlow<Set<String>> =
        repo.favoriteIds().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** null = ainda carregando (não mostrar "lista vazia" antes da hora). */
    val movieShelves: StateFlow<List<Shelf>?> = shelves(Kind.MOVIE).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val seriesShelves: StateFlow<List<Shelf>?> = shelves(Kind.SERIES).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Início: o que estava vendo, os canais (favoritos, ou os primeiros da lista), Minha lista e uma amostra
     * de filmes e séries. null = carregando.
     */
    val homeShelves: StateFlow<List<Shelf>?> = combine(
        listOf(
            repo.inProgressVod().map { l -> l.distinctBy { if (it.kind == Kind.SERIES) "s:" + it.seriesKey else it.id } },
            repo.favorites(Kind.LIVE),
            repo.firstOf(Kind.LIVE, 20),
            repo.favoritesVod().map { l -> l.distinctBy { if (it.kind == Kind.SERIES) "s:" + it.seriesKey else it.id } },
            repo.firstOf(Kind.MOVIE, 20),
            repo.firstOf(Kind.SERIES, 20),
        )
    ) { a ->
        val cont = a[0]; val favLive = a[1]; val live = a[2]; val favVod = a[3]; val movies = a[4]; val series = a[5]
        buildList {
            if (cont.isNotEmpty()) add(Shelf("cont", "Continuar assistindo", cont))
            if (favLive.isNotEmpty()) add(Shelf(HOME_LIVE_FAV, "Canais favoritos", favLive))
            else if (live.isNotEmpty()) add(Shelf(HOME_LIVE, "Canais", live))
            if (favVod.isNotEmpty()) add(Shelf("fav", "Minha lista", favVod))
            if (movies.isNotEmpty()) add(Shelf("movies", "Filmes", movies))
            if (series.isNotEmpty()) add(Shelf("series", "Séries", series))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Continuar e Minha lista primeiro; depois uma prateleira por categoria, na ordem da lista. */
    private fun shelves(kind: Kind): Flow<List<Shelf>> {
        val byCategory = repo.categories(kind).mapLatest { cats ->
            cats.map { c -> Shelf("c:${c.id}", categoryName(c.name), repo.shelfItems(kind, c.id)) }.filter { it.items.isNotEmpty() }
        }
        // Séries: um card por série, mesmo que vários episódios estejam em andamento ou favoritados.
        fun List<MediaItem>.oneEach() = if (kind == Kind.SERIES) distinctBy { it.seriesKey } else this
        val cont = repo.inProgress(kind).map { it.oneEach() }
        val favs = repo.favorites(kind).map { it.oneEach() }
        return combine(byCategory, cont, favs) { cats, c, f ->
            buildList {
                if (c.isNotEmpty()) add(Shelf("cont", "Continuar assistindo", c))
                if (f.isNotEmpty()) add(Shelf("fav", "Minha lista", f))
                addAll(cats)
            }
        }
    }

    // ---------- Detalhe ----------

    private val _detail = MutableStateFlow<Detail?>(null)
    val detail: StateFlow<Detail?> = _detail

    fun openDetail(item: MediaItem) {
        // Abre na hora com o que já se sabe; episódios (Xtream) e sinopse do filme chegam em seguida.
        _detail.value = Detail(item, loading = item.kind == Kind.SERIES)
        viewModelScope.launch {
            val d = if (item.kind == Kind.SERIES) {
                val (head, eps) = repo.seriesDetail(item)
                Detail(head, eps)
            } else Detail(repo.movieDetail(item))
            if (_detail.value?.item?.id == item.id || _detail.value?.item?.seriesKey == item.seriesKey) _detail.value = d
        }
    }

    fun closeDetail() { _detail.value = null }

    /** Favorito da série fica no 1º episódio (o que a representa). */
    fun toggleFavorite(item: MediaItem) = viewModelScope.launch { repo.toggleFavorite(item.id) }

    // ---------- Player ----------

    private val _playing = MutableStateFlow<VodPlaying?>(null)
    val playing: StateFlow<VodPlaying?> = _playing

    fun play(item: MediaItem, fromStart: Boolean = false) {
        viewModelScope.launch {
            val saved = repo.progressOf(item.id)
            val resume = if (!fromStart && saved?.resumable == true) saved.positionMs else 0L
            val next = if (item.kind == Kind.SERIES) {
                val eps = _detail.value?.episodes?.takeIf { l -> l.any { it.id == item.id } } ?: repo.seriesDetail(item).second
                eps.getOrNull(eps.indexOfFirst { it.id == item.id } + 1)
            } else null
            val title = if (item.kind == Kind.SERIES) item.seriesKey else item.name
            _playing.value = VodPlaying(item, resume, title, subtitleOf(item), next)
        }
    }

    fun saveProgress(item: MediaItem, positionMs: Long, durationMs: Long) {
        if (positionMs <= 0) return
        viewModelScope.launch { repo.saveProgress(item.id, positionMs, durationMs) }
    }

    /** Fim do episódio: segue para o próximo; fim do filme: fecha. */
    fun onEnded() {
        val p = _playing.value ?: return
        if (p.next != null) play(p.next, fromStart = true) else closePlayer()
    }

    fun closePlayer() { _playing.value = null }

    companion object {
        const val HOME_LIVE_FAV = "live-fav"
        const val HOME_LIVE = "live"


        private val EPISODE = Regex("""^.*?S(\d{1,2})\s*E(\d{1,3})\b[\s\-–:.]*""", RegexOption.IGNORE_CASE)

        /** "Caminandes S01E02 - Gran Dillama" → "Gran Dillama". */
        fun episodeTitle(item: MediaItem): String =
            item.name.replace(EPISODE, "").trim().ifEmpty { "Episódio ${item.episode ?: ""}".trim() }

        fun episodeCode(item: MediaItem): String =
            if (item.season != null && item.episode != null) "T${item.season}:E${item.episode}" else ""

        fun subtitleOf(item: MediaItem): String = when (item.kind) {
            Kind.SERIES -> listOf(episodeCode(item), episodeTitle(item)).filter { it.isNotEmpty() }.joinToString(" · ")
            else -> listOfNotNull(item.year?.toString(), categoryName(item.categoryId), item.rating?.let { "★ $it" }).joinToString(" · ")
        }

        fun categoryName(raw: String) = app.meuiptv.tv.data.CatalogRepository.displayCategory(raw)
    }
}
