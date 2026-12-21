package app.meuiptv.tv.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import app.meuiptv.core.model.Kind
import app.meuiptv.tv.data.CatalogRepository
import app.meuiptv.tv.data.ListFilter
import app.meuiptv.tv.ui.live.LiveViewModel
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import app.meuiptv.tv.ui.vod.ShelvesScreen
import app.meuiptv.tv.ui.vod.VodViewModel
import app.meuiptv.tv.ui.vod.vodMeta
import kotlinx.coroutines.delay

/**
 * Início: um lugar só com o que importa agora — continuar assistindo, canais, Minha lista
 * e uma amostra de filmes e séries. Canal abre direto em tela cheia; filme/série abre o detalhe.
 */
@Composable
fun HomeScreen(
    vod: VodViewModel,
    live: LiveViewModel,
    entry: FocusRequester,
    requestInitialFocus: Boolean,
    onInitialFocusDone: () -> Unit,
) {
    val shelves by vod.homeShelves.collectAsStateWithLifecycle()
    val progress by vod.progress.collectAsStateWithLifecycle()
    val nowPlaying by live.nowPlaying.collectAsStateWithLifecycle()

    // Ao abrir o app, o foco já começa no primeiro card (nunca na barra de abas sem nada embaixo).
    val ready = shelves?.isNotEmpty() == true
    LaunchedEffect(ready, requestInitialFocus) {
        if (ready && requestInitialFocus) {
            delay(120)
            runCatching { entry.requestFocus() }
            onInitialFocusDone()
        }
    }

    ShelvesScreen(
        shelves = shelves,
        progress = progress,
        entry = entry,
        stateKey = "home",
        onClick = { shelf, item ->
            when {
                item.kind == Kind.LIVE ->
                    live.open(item, within = if (shelf.key == VodViewModel.HOME_LIVE_FAV) ListFilter.Favorites else ListFilter.All)
                shelf.key == "cont" -> vod.play(item)
                else -> vod.openDetail(item)
            }
        },
        onLongClick = { _, item -> if (item.kind == Kind.LIVE) live.toggleFavorite(item.id) else vod.toggleFavorite(item) },
        heroMeta = { item ->
            if (item.kind == Kind.LIVE) {
                val now = item.epgChannelId?.let { nowPlaying[it] }
                listOfNotNull("Ao vivo", CatalogRepository.displayCategory(item.categoryId), now?.let { "Agora: ${it.title}" })
                    .joinToString(" · ")
            } else vodMeta(item)
        },
        empty = { EmptyHome() },
    )
}

@Composable
private fun EmptyHome() {
    Column(Modifier.padding(start = Tokens.SafeH, top = 150.dp).width(480.dp)) {
        Text("Início", style = Type.Display.copy(fontSize = 44.sp))
        Spacer(Modifier.height(10.dp))
        Text(
            "A lista configurada ainda não tem nada para mostrar. Se ela acabou de ser trocada, espere carregar; " +
                "senão, confira o endereço em Ajustes › Fonte da lista.",
            style = Type.Body.copy(color = Tokens.TextSecondary, lineHeight = 22.sp),
        )
    }
}
