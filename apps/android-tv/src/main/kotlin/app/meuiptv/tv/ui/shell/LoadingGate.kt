package app.meuiptv.tv.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.meuiptv.core.model.Kind
import app.meuiptv.tv.ui.components.prefetchImages
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import app.meuiptv.tv.ui.vod.ChannelH
import app.meuiptv.tv.ui.vod.ChannelW
import app.meuiptv.tv.ui.vod.PosterH
import app.meuiptv.tv.ui.vod.PosterW
import app.meuiptv.tv.ui.vod.VodViewModel
import app.meuiptv.tv.ui.vod.art
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Carregamento ao abrir, como o app da Apple: a navegação só é liberada quando a primeira tela já tem
 * os dados e as imagens prontos na memória. Assim, enquanto você navega, a TV só desenha.
 * Teto de ~5 s: lista lenta ou sem internet não prende ninguém aqui.
 */
@Composable
fun LoadingGate(vod: VodViewModel, onReady: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        val shelves = withTimeoutOrNull(2_500) { vod.homeShelves.filterNotNull().first() }.orEmpty()
        val posters = shelves.filter { s -> s.items.firstOrNull()?.kind != Kind.LIVE }.flatMap { it.items.take(8) }.mapNotNull { it.art() }
        val logos = shelves.filter { s -> s.items.firstOrNull()?.kind == Kind.LIVE }.flatMap { it.items.take(10) }.mapNotNull { it.logo }
        with(density) {
            coroutineScope {
                launch { prefetchImages(context, posters, PosterW.roundToPx(), PosterH.roundToPx(), 3_000) }
                // Mesmo espaço que o logo ocupa no card (card menos o respiro interno).
                launch { prefetchImages(context, logos, (ChannelW - 44.dp).roundToPx(), (ChannelH - 28.dp).roundToPx(), 3_000) }
            }
        }
        onReady()
    }
    Column(
        Modifier.fillMaxSize().background(Tokens.Bg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Meu IPTV", style = Type.Display.copy(fontSize = 40.sp))
        Spacer(Modifier.height(10.dp))
        Text("Preparando…", style = Type.Body.copy(color = Tokens.TextSecondary))
    }
}
