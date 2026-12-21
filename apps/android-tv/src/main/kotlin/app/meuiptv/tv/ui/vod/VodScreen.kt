package app.meuiptv.tv.ui.vod

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.tv.data.Progress
import app.meuiptv.tv.ui.components.LocalAmbient
import app.meuiptv.tv.ui.components.PivotBringIntoViewSpec
import app.meuiptv.tv.ui.components.StartBringIntoViewSpec
import app.meuiptv.tv.ui.components.seedColor
import app.meuiptv.tv.ui.components.trackAttach
import app.meuiptv.tv.ui.theme.Motion
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import kotlinx.coroutines.delay

/** Linha do topo da prateleira focada, em fração da altura da tela (o resto rola por baixo dela). */
private const val ROW_PIVOT = 0.53f

/**
 * Filmes ou Séries: destaque no topo que acompanha o foco + prateleiras horizontais
 * (Continuar assistindo, Minha lista, uma por categoria). OK abre o detalhe; OK longo = Minha lista.
 */
@Composable
fun VodScreen(kind: Kind, vm: VodViewModel, entry: FocusRequester) {
    val shelves by (if (kind == Kind.SERIES) vm.seriesShelves else vm.movieShelves).collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    ShelvesScreen(
        shelves = shelves,
        progress = progress,
        entry = entry,
        stateKey = kind.name,
        // Em "Continuar assistindo" o OK já retoma; no resto, abre o detalhe.
        onClick = { shelf, item -> if (shelf.key == "cont") vm.play(item) else vm.openDetail(item) },
        onLongClick = { _, item -> vm.toggleFavorite(item) },
        heroMeta = ::vodMeta,
        empty = { EmptyVod(kind) },
    )
}

/**
 * Tela de prateleiras (Início, Filmes, Séries): destaque no topo + prateleiras horizontais com foco fixo.
 * Cada prateleira lembra o card focado; o último card focado recebe o foco ao voltar (aba, detalhe, player).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun ShelvesScreen(
    shelves: List<Shelf>?,
    progress: Map<String, Progress>,
    entry: FocusRequester,
    stateKey: String,
    onClick: (Shelf, MediaItem) -> Unit,
    onLongClick: (Shelf, MediaItem) -> Unit,
    heroMeta: (MediaItem) -> String,
    empty: @Composable () -> Unit,
) {
    val ambient = LocalAmbient.current
    var focused by remember { mutableStateOf<MediaItem?>(null) }
    var hero by remember { mutableStateOf<MediaItem?>(null) }
    var focusedRow by remember { mutableIntStateOf(0) }
    // Último card focado ("prateleira|item"): ↓ na barra de abas e o fim do detalhe voltam para ele.
    var lastKey by rememberSaveable(stateKey) { mutableStateOf<String?>(null) }
    val returnFocus = remember { FocusRequester() }
    var returnAttached by remember { mutableStateOf(false) }

    // O destaque só troca depois de ~200 ms parado (rolar rápido não fica piscando).
    LaunchedEffect(focused, shelves) {
        val target = focused ?: shelves?.firstOrNull()?.items?.firstOrNull()
        if (hero != null) delay(200)
        hero = target
    }
    LaunchedEffect(hero?.cardTitle()) { hero?.let { ambient.set(seedColor(it.cardTitle())) } }

    val list = shelves
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(entry)
            .focusProperties { enter = { if (returnAttached) returnFocus else FocusRequester.Default } }
            .focusGroup()
    ) {
        if (list != null && list.isEmpty()) {
            empty()
            return@Box
        }
        Hero(hero, hero?.let(heroMeta).orEmpty(), Modifier.fillMaxWidth().height(330.dp))

        val startPx = with(LocalDensity.current) { Tokens.SafeH.toPx() }
        CompositionLocalProvider(LocalBringIntoViewSpec provides remember { PivotBringIntoViewSpec(ROW_PIVOT) }) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 286.dp, bottom = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(list.orEmpty(), key = { _, s -> s.key }) { idx, shelf ->
                    // Prateleiras acima da atual somem (o destaque ocupa o lugar delas); as de baixo ficam um pouco apagadas.
                    val alpha by animateFloatAsState(
                        when { idx < focusedRow -> 0f; idx == focusedRow -> 1f; else -> 0.8f },
                        tween(Motion.Base, easing = Motion.Ease), label = "shelfAlpha",
                    )
                    // ModulateAlpha: apaga cada desenho direto, sem pintar a prateleira inteira numa camada à parte a cada quadro.
                    Column(Modifier.graphicsLayer { this.alpha = alpha; compositingStrategy = CompositingStrategy.ModulateAlpha }) {
                        Text(
                            shelf.title,
                            style = Type.RowTitle.copy(color = if (idx == focusedRow) Tokens.TextPrimary else Tokens.TextSecondary),
                            modifier = Modifier.padding(start = Tokens.SafeH),
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides remember(startPx) { StartBringIntoViewSpec(startPx) }) {
                            LazyRow(
                                // Cada prateleira lembra o card focado.
                                modifier = Modifier.focusRestorer(),
                                // Espaço vertical para o card crescer sem ser cortado.
                                contentPadding = PaddingValues(horizontal = Tokens.SafeH, vertical = 11.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                items(shelf.items, key = { it.id }) { item ->
                                    val key = shelf.key + "|" + item.id
                                    val mod = if (key == lastKey) Modifier.focusRequester(returnFocus).trackAttach { returnAttached = it } else Modifier
                                    val onFocused = { focused = item; focusedRow = idx; lastKey = key }
                                    if (item.kind == Kind.LIVE) {
                                        ChannelCard(item, onClick = { onClick(shelf, item) }, onLongClick = { onLongClick(shelf, item) }, onFocused = onFocused, modifier = mod)
                                    } else {
                                        PosterCard(
                                            item = item,
                                            progress = cardProgress(item, shelf, progress),
                                            onClick = { onClick(shelf, item) },
                                            onLongClick = { onLongClick(shelf, item) },
                                            onFocused = onFocused,
                                            modifier = mod,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun cardProgress(item: MediaItem, shelf: Shelf, progress: Map<String, Progress>): Float {
    // Série: só faz sentido mostrar barra em "Continuar" (é o episódio em andamento).
    if (item.kind == Kind.SERIES && shelf.key != "cont") return 0f
    val p = progress[item.id] ?: return 0f
    return if (p.resumable) p.fraction else 0f
}

/** Linha de apoio do destaque para filme/série. */
fun vodMeta(item: MediaItem): String = when (item.kind) {
    Kind.SERIES -> listOf("Série", VodViewModel.categoryName(item.categoryId)).joinToString(" · ")
    else -> VodViewModel.subtitleOf(item)
}

@Composable
private fun EmptyVod(kind: Kind) {
    val what = if (kind == Kind.SERIES) "séries" else "filmes"
    Column(Modifier.padding(start = Tokens.SafeH, top = 150.dp).width(480.dp)) {
        Text(if (kind == Kind.SERIES) "Séries" else "Filmes", style = Type.Display.copy(fontSize = 44.sp))
        Spacer(Modifier.height(10.dp))
        Text(
            "A lista configurada não tem $what. Em listas M3U, $what são os itens com /movie/ ou /series/ no endereço, " +
                "ou arquivos .mp4 e .mkv. Troque a lista em Ajustes › Fonte da lista.",
            style = Type.Body.copy(color = Tokens.TextSecondary, lineHeight = 22.sp),
        )
    }
}
