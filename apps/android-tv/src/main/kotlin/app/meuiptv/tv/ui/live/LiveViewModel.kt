package app.meuiptv.tv.ui.live

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.core.model.Programme
import app.meuiptv.tv.MeuIptvApp
import app.meuiptv.tv.data.ListFilter
import app.meuiptv.tv.data.SyncStatus
import app.meuiptv.tv.data.db.CategoryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Playing(val item: MediaItem, val ids: List<String>, val index: Int, val upcoming: List<Programme> = emptyList())

@OptIn(ExperimentalCoroutinesApi::class)
class LiveViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as MeuIptvApp).container.repository

    val status: StateFlow<SyncStatus> = repo.status

    private val _filter = MutableStateFlow<ListFilter>(ListFilter.All)
    val filter: StateFlow<ListFilter> = _filter

    val categories: StateFlow<List<CategoryEntity>> =
        repo.categories(Kind.LIVE).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val items: Flow<PagingData<MediaItem>> = _filter.flatMapLatest { repo.page(Kind.LIVE, it) }.cachedIn(viewModelScope)

    /** Relógio de 30 s: o "agora" e as barras de progresso andam sozinhos. */
    private val clock = flow { while (true) { emit(System.currentTimeMillis()); delay(30_000) } }
    val now: StateFlow<Long> = clock.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis())
    val nowPlaying: StateFlow<Map<String, Programme>> =
        clock.flatMapLatest { repo.nowPlaying(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val favorites: StateFlow<Set<String>> = repo.favoriteIds().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _playing = MutableStateFlow<Playing?>(null)
    val playing: StateFlow<Playing?> = _playing

    /** Último canal aberto: o foco volta para ele ao sair do player. Estado observável, para a linha certa recompor. */
    private val _lastOpenedId = MutableStateFlow<String?>(null)
    val lastOpenedId: StateFlow<String?> = _lastOpenedId

    /** Canal em foco na lista: alimenta a prévia, o guia à direita e a cor do fundo. */
    private val _focused = MutableStateFlow<MediaItem?>(null)
    val focused: StateFlow<MediaItem?> = _focused

    /** Programa atual + próximos do canal em foco (consulta só depois de parar um instante). */
    val focusedUpcoming: StateFlow<List<Programme>> = _focused
        .mapLatest { ch -> ch?.epgChannelId?.let { delay(150); repo.upcoming(it) } ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun focus(item: MediaItem) { _focused.value = item }

    fun setFilter(f: ListFilter) { _filter.value = f }

    /** Abre em tela cheia. [within] = lista em que CH± anda (padrão: a categoria aberta no Ao vivo). */
    fun open(item: MediaItem, within: ListFilter? = null) {
        _lastOpenedId.value = item.id
        viewModelScope.launch {
            val ids = repo.ids(Kind.LIVE, within ?: _filter.value)
            _playing.value = Playing(item, ids, ids.indexOf(item.id).coerceAtLeast(0))
            loadUpcoming()
        }
    }

    /** CH+/CH−: anda na lista da categoria atual, dando a volta nas pontas. */
    fun step(delta: Int) {
        val p = _playing.value ?: return
        if (p.ids.isEmpty()) return
        val idx = Math.floorMod(p.index + delta, p.ids.size)
        viewModelScope.launch {
            val item = repo.item(p.ids[idx]) ?: return@launch
            _lastOpenedId.value = item.id
            _focused.value = item // ao sair da tela cheia, a lista e a prévia já estão no canal novo
            _playing.value = p.copy(item = item, index = idx, upcoming = emptyList())
            loadUpcoming()
        }
    }

    private suspend fun loadUpcoming() {
        val p = _playing.value ?: return
        val key = p.item.epgChannelId ?: return
        val list = repo.upcoming(key)
        if (_playing.value?.item?.id == p.item.id) _playing.value = _playing.value?.copy(upcoming = list)
    }

    fun close() { _playing.value = null }

    fun toggleFavorite(id: String) = viewModelScope.launch { repo.toggleFavorite(id) }

    fun retrySync() = repo.sync(force = true)
}
