package app.meuiptv.tv.ui.live

import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.meuiptv.core.model.MediaItem
import app.meuiptv.core.model.Programme
import app.meuiptv.tv.R
import app.meuiptv.tv.data.CatalogRepository
import app.meuiptv.tv.data.ListFilter
import app.meuiptv.tv.data.SyncStatus
import app.meuiptv.tv.player.ExoPlayerEngine
import app.meuiptv.tv.player.PlaybackState
import app.meuiptv.tv.player.toPlayRequest
import app.meuiptv.tv.ui.components.LocalAmbient
import app.meuiptv.tv.ui.components.PivotBringIntoViewSpec
import app.meuiptv.tv.ui.components.ProgressLine
import app.meuiptv.tv.ui.components.fadingEdges
import app.meuiptv.tv.ui.components.trackAttach
import app.meuiptv.tv.ui.components.seedColor
import app.meuiptv.tv.ui.theme.Motion
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val HM = SimpleDateFormat("HH:mm", Locale("pt", "BR"))
fun hm(ms: Long): String = HM.format(Date(ms))

/** Tempo parado num canal antes de ele começar a tocar na prévia (evita carregar a cada seta). */
private const val PREVIEW_DWELL_MS = 700L

/**
 * Ao vivo, no estilo guia: categorias | canais com "agora" | prévia tocando + programação.
 * OK abre a tela cheia sem recarregar o canal (o mesmo player passa da prévia para a tela cheia).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun LiveScreen(
    vm: LiveViewModel,
    engine: ExoPlayerEngine,
    playerOpen: Boolean,
    requestInitialFocus: Boolean,
    onInitialFocusDone: () -> Unit,
    /** A barra de abas chama este requester no ↓: cai no canal atual, ou na categoria se ainda não há canal. */
    entry: FocusRequester,
) {
    val ambient = LocalAmbient.current
    val status by vm.status.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val upcoming by vm.focusedUpcoming.collectAsStateWithLifecycle()
    val request by engine.request.collectAsStateWithLifecycle()
    val items = vm.items.collectAsLazyPagingItems()
    val lastOpenedId by vm.lastOpenedId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current

    // Um único "canal atual" da lista: o último focado ou o que a tela cheia deixou tocando (CH+/CH−).
    // Entrar na lista (vindo das categorias) e sair da tela cheia sempre caem nele.
    val returnFocus = remember { FocusRequester() }
    var returnAttached by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(playerOpen) {
        if (playerOpen) { wasOpen = true; return@LaunchedEffect }
        if (!wasOpen) {
            // Só na abertura do app: o foco vai para a categoria atual. Ao trocar de aba, o foco fica na aba.
            if (requestInitialFocus) { withFrameNanos { }; runCatching { firstFocus.requestFocus() }; onInitialFocusDone() }
            return@LaunchedEffect
        }
        wasOpen = false
        // Saindo da tela cheia: o foco volta para o canal que estava tocando (CH+/CH− pode tê-lo levado para fora da tela).
        val id = focused?.id ?: lastOpenedId ?: return@LaunchedEffect
        val idx = (0 until items.itemCount).firstOrNull { items.peek(it)?.id == id }
        if (idx != null && listState.layoutInfo.visibleItemsInfo.none { it.index == idx }) listState.scrollToItem(idx)
        withFrameNanos { }
        runCatching { returnFocus.requestFocus() }.onFailure { runCatching { firstFocus.requestFocus() } }
    }

    // Prévia: parado num canal por um instante, ele começa a tocar no cartão. A cor do fundo acompanha o foco na hora.
    LaunchedEffect(focused?.id, playerOpen) {
        val ch = focused ?: return@LaunchedEffect
        ambient.set(seedColor(ch.name))
        if (playerOpen || engine.request.value?.url == ch.streamUrl) return@LaunchedEffect
        delay(PREVIEW_DWELL_MS)
        engine.load(ch.toPlayRequest())
    }
    // Saiu da aba Ao vivo: para o som.
    DisposableEffect(Unit) { onDispose { engine.stop() } }

    Box(
        Modifier.fillMaxSize()
            .focusRequester(entry)
            .focusProperties { enter = { if (returnAttached) returnFocus else firstFocus } }
            .focusGroup()
    ) {
        // ---------- Categorias ----------
        LazyColumn(
            modifier = Modifier
                .padding(start = Tokens.SafeH - 6.dp)
                .width(176.dp)
                .fillMaxHeight()
                .fadingEdges(top = 70.dp)
                .focusRestorer(),
            contentPadding = PaddingValues(top = Tokens.ContentTop, bottom = 60.dp, start = 6.dp, end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            fun sel(f: ListFilter) = filter == f
            item(key = "all") {
                CategoryRow("Todos", null, sel(ListFilter.All), if (sel(ListFilter.All)) Modifier.focusRequester(firstFocus) else Modifier,
                    onFocus = { vm.setFilter(ListFilter.All) }, onClick = { focusManager.moveFocus(FocusDirection.Right) })
            }
            item(key = "fav") {
                CategoryRow("Favoritos", favorites.size.takeIf { it > 0 }, sel(ListFilter.Favorites),
                    if (sel(ListFilter.Favorites)) Modifier.focusRequester(firstFocus) else Modifier,
                    onFocus = { vm.setFilter(ListFilter.Favorites) }, onClick = { focusManager.moveFocus(FocusDirection.Right) })
            }
            items(categories, key = { "c:" + it.id }) { c ->
                val f = ListFilter.Category(c.id)
                CategoryRow(c.name, c.count, sel(f), if (sel(f)) Modifier.focusRequester(firstFocus) else Modifier,
                    onFocus = { vm.setFilter(f) }, onClick = { focusManager.moveFocus(FocusDirection.Right) })
            }
        }

        // ---------- Canais (o focado fica a ~30% da altura e a lista rola por baixo) ----------
        Box(Modifier.padding(start = 232.dp).width(330.dp).fillMaxHeight()) {
            if (items.itemCount == 0) {
                Text(
                    when {
                        status is SyncStatus.Running -> "Carregando a lista…"
                        filter == ListFilter.Favorites -> "Nenhum favorito ainda. Segure OK num canal para guardar aqui."
                        else -> "Nenhum canal nesta categoria."
                    },
                    style = Type.Body.copy(color = Tokens.TextSecondary),
                    modifier = Modifier.padding(top = Tokens.ContentTop + 10.dp, start = 16.dp),
                )
            }
            CompositionLocalProvider(LocalBringIntoViewSpec provides remember { PivotBringIntoViewSpec(0.3f) }) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().fadingEdges(top = 70.dp)
                        .focusProperties { enter = { if (returnAttached) returnFocus else FocusRequester.Default } },
                    contentPadding = PaddingValues(top = Tokens.ContentTop - 4.dp, bottom = 200.dp, start = 8.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    items(count = items.itemCount, key = items.itemKey { it.id }) { i ->
                        val item = items[i] ?: return@items
                        ChannelRow(
                            item = item,
                            current = item.epgChannelId?.let { nowPlaying[it] },
                            now = now,
                            favorite = item.id in favorites,
                            playing = request?.url == item.streamUrl,
                            modifier = if (item.id == (focused?.id ?: lastOpenedId)) Modifier.focusRequester(returnFocus).trackAttach { returnAttached = it } else Modifier,
                            onFocus = { vm.focus(item) },
                            onClick = { vm.open(item) },
                            onLongClick = { vm.toggleFavorite(item.id) },
                        )
                    }
                }
            }
        }

        // ---------- Prévia + programação ----------
        Column(Modifier.padding(start = 584.dp, top = Tokens.ContentTop, end = Tokens.SafeH).fillMaxWidth()) {
            PreviewCard(engine, focused, tuned = focused != null && request?.url == focused?.streamUrl, playerOpen = playerOpen)
            Spacer(Modifier.height(16.dp))
            focused?.let { ch ->
                val cur = ch.epgChannelId?.let { nowPlaying[it] } ?: upcoming.firstOrNull { it.startMs <= now && it.endMs > now }
                EpgPanel(ch, cur, upcoming, now)
            }
        }
    }
}

@Composable
private fun CategoryRow(
    name: String, count: Int?, selected: Boolean, modifier: Modifier,
    onFocus: () -> Unit, onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = if (selected) Tokens.TextPrimary else Tokens.TextSecondary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        // Como no protótipo: andar pelas categorias já troca a lista de canais.
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(5.dp).background(if (selected) Tokens.Live else Color.Transparent, CircleShape))
            Spacer(Modifier.width(7.dp))
            Text(name, style = Type.Category, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            count?.let { Text(it.toString(), style = Type.Small.copy(color = LocalContentColor.current.copy(alpha = 0.5f))) }
        }
    }
}

@Composable
private fun ChannelRow(
    item: MediaItem,
    current: Programme?,
    now: Long,
    favorite: Boolean,
    playing: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    // Foco tvOS: linha branca com texto preto e leve aumento. Nunca contorno azul.
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Tokens.TextPrimary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = Tokens.FocusScaleRow),
        modifier = modifier.fillMaxWidth().height(54.dp).onFocusChanged { if (it.isFocused) onFocus() },
    ) {
        val secondary = LocalContentColor.current.copy(alpha = 0.6f)
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.channelNumber?.toString() ?: "",
                style = Type.Small.copy(color = secondary, fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
                modifier = Modifier.width(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            ChannelLogo(item)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, style = Type.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (favorite) Text("  ★", style = Type.Small.copy(color = Tokens.Star))
                    if (playing) { Spacer(Modifier.width(6.dp)); Box(Modifier.size(5.dp).background(Tokens.Live, CircleShape)) }
                }
                if (current != null) {
                    Text(current.title, style = Type.Small.copy(color = secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    ProgressLine(fraction(current, now), Tokens.Live, Modifier.width(140.dp), height = 2.dp)
                } else {
                    val sub = (listOf(CatalogRepository.displayCategory(item.categoryId)) + listOfNotNull(item.quality) + item.tags).joinToString(" · ")
                    Text(sub, style = Type.Small.copy(color = secondary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun fraction(p: Programme, now: Long) = (now - p.startMs).toFloat() / (p.endMs - p.startMs).coerceAtLeast(1)

/** Logo do canal com substituto (inicial do nome) quando não há logo ou ele falha. */
@Composable
private fun ChannelLogo(item: MediaItem) {
    Box(
        Modifier.size(width = 52.dp, height = 33.dp).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        var loaded by remember(item.logo) { mutableStateOf(false) }
        // A inicial só some quando o logo carrega de fato; se falhar, ela continua.
        if (!loaded) Text(item.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?", style = Type.RowTitle.copy(color = Tokens.TextSecondary))
        if (item.logo != null) {
            AsyncImage(model = item.logo, contentDescription = null, onSuccess = { loaded = true }, modifier = Modifier.fillMaxSize().padding(4.dp))
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PreviewCard(engine: ExoPlayerEngine, ch: MediaItem?, tuned: Boolean, playerOpen: Boolean) {
    val state by engine.state.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).shadow(18.dp, shape).clip(shape).background(Color.Black)) {
        // Em tela cheia, o player sai daqui e vai para o PlayerScreen (um player só, sem recarregar).
        if (!playerOpen) {
            AndroidView(
                factory = { ctx -> (LayoutInflater.from(ctx).inflate(R.layout.preview_player, null) as PlayerView).apply { player = engine.exo } },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }
        val label = when {
            ch == null -> "Escolha um canal"
            !tuned || state is PlaybackState.Loading || state is PlaybackState.Idle ->
                "Sintonizando " + listOfNotNull(ch.channelNumber?.toString(), ch.name).joinToString(" · ") + "…"
            state is PlaybackState.Error -> (state as PlaybackState.Error).message
            else -> null
        }
        var lastLabel by remember { mutableStateOf("") }
        if (label != null) lastLabel = label
        AnimatedVisibility(label != null, enter = fadeIn(tween(Motion.Fast)), exit = fadeOut(tween(350)), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
                Text(lastLabel, style = Type.Small.copy(color = Tokens.TextSecondary, textAlign = TextAlign.Center), modifier = Modifier.padding(16.dp))
            }
        }
        if (tuned && state is PlaybackState.Playing) LiveChip(Modifier.align(Alignment.TopStart).padding(10.dp))
    }
}

@Composable
fun LiveChip(modifier: Modifier = Modifier) {
    Text(
        "● AO VIVO",
        style = Type.Overline.copy(color = Tokens.Live),
        modifier = modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

@Composable
private fun EpgPanel(ch: MediaItem, current: Programme?, upcoming: List<Programme>, now: Long) {
    val name = listOfNotNull(ch.channelNumber?.toString(), ch.name).joinToString(" ")
    Column {
        Text(if (current != null) "AGORA · $name" else name, style = Type.Overline.copy(color = Tokens.Live), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        if (current != null) {
            Text(current.title, style = Type.Big.copy(color = Tokens.TextPrimary), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text("${hm(current.startMs)} – ${hm(current.endMs)}", style = Type.Small.copy(color = Tokens.TextSecondary))
            ProgressLine(fraction(current, now), Tokens.Live, Modifier.padding(top = 8.dp, bottom = 10.dp), height = 3.dp)
            upcoming.filter { it.startMs >= current.endMs }.take(3).forEach { p ->
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.08f)))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Tokens.TextPrimary, fontWeight = FontWeight.Bold)) { append(hm(p.startMs)) }
                        append("    ")
                        append(p.title)
                    },
                    style = Type.Small.copy(color = Tokens.TextSecondary, fontSize = Type.Small.fontSize * 1.05f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 5.dp),
                )
            }
        } else {
            val sub = (listOf(CatalogRepository.displayCategory(ch.categoryId)) + listOfNotNull(ch.quality) + ch.tags).joinToString(" · ")
            Text(sub, style = Type.Big.copy(color = Tokens.TextPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text("Este canal não tem guia de programação.", style = Type.Small.copy(color = Tokens.TextSecondary))
        }
    }
}
