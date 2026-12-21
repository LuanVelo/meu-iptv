package app.meuiptv.tv.ui.vod

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.meuiptv.core.model.MediaItem
import app.meuiptv.tv.data.Progress
import app.meuiptv.tv.ui.components.LocalAmbient
import app.meuiptv.tv.ui.components.StartBringIntoViewSpec
import app.meuiptv.tv.ui.components.seedColor
import app.meuiptv.tv.ui.player.clock
import app.meuiptv.tv.ui.theme.Motion
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import coil3.compose.AsyncImage

private val EpW = 168.dp
private val EpH = 95.dp
private val EpShape = RoundedCornerShape(10.dp)

/**
 * Detalhe de filme ou série, por cima de tudo. Filme: Assistir/Continuar, Do início, Minha lista.
 * Série: o mesmo, mais temporadas e episódios (com "onde parei"). Voltar fecha.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun DetailScreen(detail: Detail, vm: VodViewModel, playerOpen: Boolean, onClose: () -> Unit) {
    val progress by vm.progress.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val ambient = LocalAmbient.current
    val item = detail.item
    LaunchedEffect(detail.title) { ambient.set(seedColor(detail.title)) }
    BackHandler(enabled = !playerOpen) { onClose() }

    val primary = remember { FocusRequester() }
    // Episódio focado por último: ao sair do player, o foco volta para ele.
    var lastEpisodeId by remember { mutableStateOf<String?>(null) }
    val episodeFocus = remember { FocusRequester() }
    LaunchedEffect(playerOpen) {
        if (!playerOpen) runCatching { if (lastEpisodeId != null) episodeFocus.requestFocus() else primary.requestFocus() }
    }

    // Série: episódio em andamento, ou o seguinte ao último assistido, ou o primeiro.
    val target: MediaItem = if (detail.isSeries) nextEpisode(detail.episodes, progress) ?: item else item
    val targetProgress = progress[target.id]
    val resumable = targetProgress?.resumable == true
    val code = if (detail.isSeries) VodViewModel.episodeCode(target).replace(":", " · ") else ""
    // Série do Xtream: o item da série não toca; espera os episódios.
    val noEpisode = detail.isSeries && target.streamUrl == null
    val playLabel = when {
        noEpisode && detail.loading -> "Carregando episódios…"
        noEpisode -> "Episódios indisponíveis"
        resumable -> "▶  Continuar" + (if (code.isNotEmpty()) " $code" else "") + " · ${clock(targetProgress!!.positionMs)}"
        detail.isSeries && target.id != detail.episodes.firstOrNull()?.id -> "▶  Assistir $code"
        else -> "▶  Assistir"
    }
    val isFav = item.id in favorites

    Box(Modifier.fillMaxSize().background(Tokens.Bg)) {
        // Fundo: arte grande à direita, esmaecida para a esquerda; cor ambiente por baixo.
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(seedColor(detail.title).copy(alpha = 0.35f), Color.Transparent))))
        // Fundo largo (Xtream) quando existe; senão o pôster.
        val art = item.backdrop ?: item.art()
        if (art != null) {
            app.meuiptv.tv.ui.components.FadedArt(art, Modifier.align(Alignment.TopEnd).width(620.dp).fillMaxHeight())
        }

        Column(
            Modifier.fillMaxSize().padding(top = 60.dp).focusGroup()
        ) {
            Column(Modifier.padding(start = Tokens.SafeH).width(500.dp)) {
                Text(detail.title, style = Type.Display.copy(fontSize = 46.sp, lineHeight = 50.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detailMeta(detail), style = Type.Body.copy(fontSize = 13.sp, color = Tokens.TextSecondary), modifier = Modifier.padding(top = 8.dp))
                val plot = item.plot
                if (!plot.isNullOrBlank()) Text(
                    plot, style = Type.Body.copy(fontSize = 13.sp, lineHeight = 19.sp, color = Tokens.TextSecondary),
                    maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp),
                )
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton(playLabel, onClick = { if (!noEpisode) vm.play(target) }, modifier = Modifier.focusRequester(primary), main = true)
                    if (resumable) ActionButton("Do início", onClick = { vm.play(target, fromStart = true) })
                    ActionButton(if (isFav) "✓  Na minha lista" else "+  Minha lista", onClick = { vm.toggleFavorite(item) })
                }
            }

            if (detail.isSeries && detail.episodes.isNotEmpty()) {
                Spacer(Modifier.weight(1f))
                Episodes(
                    detail, progress, playingTarget = target.id,
                    lastEpisodeId = lastEpisodeId, episodeFocus = episodeFocus,
                    onFocus = { lastEpisodeId = it.id },
                    onPlay = { vm.play(it) },
                )
                Spacer(Modifier.height(30.dp))
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { primary.requestFocus() } }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun Episodes(
    detail: Detail,
    progress: Map<String, Progress>,
    playingTarget: String,
    lastEpisodeId: String?,
    episodeFocus: FocusRequester,
    onFocus: (MediaItem) -> Unit,
    onPlay: (MediaItem) -> Unit,
) {
    val seasons = remember(detail) { detail.episodes.groupBy { it.season ?: 1 }.toSortedMap() }
    var season by remember(detail) { mutableStateOf(detail.episodes.firstOrNull { it.id == playingTarget }?.season ?: seasons.keys.first()) }
    val startPx = with(LocalDensity.current) { Tokens.SafeH.toPx() }

    if (seasons.size > 1) {
        Row(Modifier.padding(start = Tokens.SafeH, bottom = 6.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            seasons.keys.forEach { s ->
                Chip("Temporada $s", selected = s == season, onFocus = { season = s })
            }
        }
    } else {
        Text("Episódios", style = Type.RowTitle.copy(color = Tokens.TextPrimary), modifier = Modifier.padding(start = Tokens.SafeH))
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(startPx) { StartBringIntoViewSpec(startPx) }) {
        LazyRow(
            modifier = Modifier.focusRestorer(),
            contentPadding = PaddingValues(horizontal = Tokens.SafeH, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(seasons[season].orEmpty(), key = { it.id }) { ep ->
                EpisodeCard(
                    ep, detail, progress[ep.id],
                    onFocus = { onFocus(ep) }, onClick = { onPlay(ep) },
                    modifier = if (ep.id == lastEpisodeId) Modifier.focusRequester(episodeFocus) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun EpisodeCard(ep: MediaItem, detail: Detail, p: Progress?, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val number = ep.episode?.let { "E$it" } ?: ""
    Column(Modifier.width(EpW)) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(EpW, EpH).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
            shape = ClickableSurfaceDefaults.shape(EpShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Tokens.Surface, focusedContainerColor = Tokens.Surface),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White), inset = 0.dp, shape = EpShape)),
        ) {
            Box(Modifier.fillMaxSize().clip(EpShape)) {
                // O M3U não traz imagem por episódio: arte da série escurecida + número grande.
                Artwork(detail.item.art(), detail.title, Modifier.fillMaxSize(), fontSize = 11)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)))
                Text(number, style = Type.Display.copy(fontSize = 26.sp), modifier = Modifier.align(Alignment.Center))
                if (p?.finished == true) Text(
                    "✓", style = Type.RowTitle.copy(color = Tokens.TextPrimary),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
                )
                if (p != null && p.resumable) ProgressOverlay(p.fraction, Modifier.align(Alignment.BottomCenter))
            }
        }
        val a by animateFloatAsState(if (focused) 1f else 0.7f, tween(Motion.Base), label = "epTitle")
        Text(
            listOf(number, VodViewModel.episodeTitle(ep)).filter { it.isNotEmpty() }.joinToString(" · "),
            style = Type.Small.copy(color = Tokens.TextPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 9.dp).graphicsLayer { alpha = a },
        )
    }
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, main: Boolean = false) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (main) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.1f),
            contentColor = Tokens.TextPrimary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
    ) {
        Text(label, style = Type.Body.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp))
    }
}

/** Chip de temporada: focar já troca a temporada (como as abas). */
@Composable
private fun Chip(label: String, selected: Boolean, onFocus: () -> Unit) {
    Surface(
        onClick = onFocus,
        modifier = Modifier.onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Tokens.GlassHi else Color.Transparent,
            contentColor = if (selected) Tokens.TextPrimary else Tokens.TextSecondary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(label, style = Type.Category.copy(color = LocalContentColor.current), modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp))
    }
}

private fun detailMeta(d: Detail): String = if (d.isSeries) {
    val seasons = d.episodes.mapNotNull { it.season }.distinct().size.coerceAtLeast(1)
    listOfNotNull(
        "Série",
        d.item.year?.toString(),
        VodViewModel.categoryName(d.item.categoryId),
        d.item.rating?.let { "★ $it" },
        if (seasons > 1) "$seasons temporadas" else null,
        if (d.episodes.isEmpty()) null else "${d.episodes.size} episódio" + if (d.episodes.size == 1) "" else "s",
    ).joinToString(" · ")
} else VodViewModel.subtitleOf(d.item)

/** Episódio a oferecer no botão principal. */
private fun nextEpisode(eps: List<MediaItem>, progress: Map<String, Progress>): MediaItem? {
    if (eps.isEmpty()) return null
    val last = eps.filter { progress[it.id] != null }.maxByOrNull { progress[it.id]!!.updatedAt } ?: return eps.first()
    val p = progress[last.id]!!
    return if (p.finished) eps.getOrNull(eps.indexOf(last) + 1) ?: eps.first() else last
}
