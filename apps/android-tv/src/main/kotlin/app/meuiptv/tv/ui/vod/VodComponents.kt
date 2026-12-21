package app.meuiptv.tv.ui.vod

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.meuiptv.core.model.MediaItem
import app.meuiptv.tv.data.seriesKey
import app.meuiptv.tv.ui.components.seedColor
import app.meuiptv.tv.ui.theme.Motion
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import coil3.compose.AsyncImage

/** Pôster em retrato (2:3). Base 1920×1080: 200×300 px. */
val PosterW = 100.dp
val PosterH = 150.dp
private val PosterShape = RoundedCornerShape(10.dp)

/** Título mostrado no card: a série, não o episódio. */
fun MediaItem.cardTitle(): String = if (kind == app.meuiptv.core.model.Kind.SERIES) seriesKey else name

/** Imagem do item: pôster > logo (no M3U o tvg-logo faz as vezes de pôster). */
fun MediaItem.art(): String? = poster ?: logo

/**
 * Arte própria quando a lista não manda imagem (ou ela falha): degradê na cor do título com o nome.
 * Melhor que uma miniatura borrada.
 */
@Composable
fun FallbackArt(title: String, modifier: Modifier = Modifier, fontSize: Int = 13) {
    val c = seedColor(title)
    Box(
        modifier.background(Brush.linearGradient(listOf(c.copy(alpha = 0.95f), Color(0xFF15161A)))),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(
            title, style = Type.Big.copy(fontSize = fontSize.sp, lineHeight = (fontSize + 3).sp, color = Tokens.TextPrimary),
            maxLines = 4, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(9.dp),
        )
    }
}

/** Imagem com arte própria por baixo: some só quando a imagem chega. */
@Composable
fun Artwork(url: String?, title: String, modifier: Modifier = Modifier, fontSize: Int = 13) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) FallbackArt(title, Modifier.fillMaxSize(), fontSize)
        if (url != null) {
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                onSuccess = { loaded = true }, onError = { loaded = false },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Card de pôster estilo tvOS: focado cresce 1.1, ganha borda branca e brilho, e o título aparece embaixo.
 * Pressão longa no OK = Minha lista.
 */
@Composable
fun PosterCard(
    item: MediaItem,
    progress: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val title = item.cardTitle()
    Column(Modifier.width(PosterW)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
                .size(PosterW, PosterH)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(PosterShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Tokens.Surface, focusedContainerColor = Tokens.Surface),
            scale = ClickableSurfaceDefaults.scale(focusedScale = Tokens.FocusScalePoster),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(2.dp, Color.White), inset = 0.dp, shape = PosterShape),
            ),
            // Sem sombra projetada: numa TV fraca ela é recalculada a cada quadro da animação de foco.
            // O destaque fica por conta do tamanho (1.1), da borda branca e do brilho diagonal.
        ) {
            Box(Modifier.fillMaxSize().clip(PosterShape)) {
                Artwork(item.art(), title, Modifier.fillMaxSize())
                if (progress > 0f) ProgressOverlay(progress, Modifier.align(Alignment.BottomCenter))
                // Brilho diagonal do foco.
                val sheen by animateFloatAsState(if (focused) 1f else 0f, tween(Motion.Slow, easing = Motion.Ease), label = "sheen")
                if (sheen > 0f) Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = sheen }.background(
                        Brush.linearGradient(0f to Color.White.copy(alpha = 0.18f), 0.45f to Color.Transparent)
                    )
                )
            }
        }
        val captionAlpha by animateFloatAsState(if (focused) 1f else 0f, tween(Motion.Base), label = "caption")
        Text(
            title, style = Type.Small.copy(fontSize = 11.sp, color = Tokens.TextPrimary, textAlign = TextAlign.Center),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).graphicsLayer { alpha = captionAlpha; compositingStrategy = CompositingStrategy.ModulateAlpha },
        )
    }
}

/** Card de canal (paisagem): logo inteiro sobre fundo neutro; sem logo, a inicial. Focado mostra o nome embaixo. */
@Composable
fun ChannelCard(
    item: MediaItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    var loaded by remember(item.logo) { mutableStateOf(false) }
    Column(Modifier.width(ChannelW)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
                .size(ChannelW, ChannelH)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(PosterShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF26272D), focusedContainerColor = Color(0xFF34353C)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(2.dp, Color.White), inset = 0.dp, shape = PosterShape),
            ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!loaded) Text(
                    item.name, style = Type.RowTitle.copy(color = Tokens.TextSecondary, textAlign = TextAlign.Center),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp),
                )
                if (item.logo != null) AsyncImage(
                    model = item.logo, contentDescription = null, contentScale = ContentScale.Fit,
                    onSuccess = { loaded = true }, onError = { loaded = false },
                    modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp),
                )
            }
        }
        val captionAlpha by animateFloatAsState(if (focused) 1f else 0f, tween(Motion.Base), label = "chCaption")
        Text(
            item.name, style = Type.Small.copy(fontSize = 11.sp, color = Tokens.TextPrimary, textAlign = TextAlign.Center),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).graphicsLayer { alpha = captionAlpha; compositingStrategy = CompositingStrategy.ModulateAlpha },
        )
    }
}

val ChannelW = 160.dp
val ChannelH = 90.dp

/** Barra de "onde parei" no pé do card. */
@Composable
fun ProgressOverlay(fraction: Float, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(
        modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 7.dp).height(height)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(2.dp))
    ) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.03f, 1f)).height(height).background(Color.White, RoundedCornerShape(2.dp)))
    }
}

/**
 * Destaque do topo: acompanha o card focado. Título grande, linha de apoio e sinopse (se a fonte tiver);
 * a arte entra pela direita, esmaecida nas bordas.
 */
@Composable
fun Hero(item: MediaItem?, meta: String, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = item,
        transitionSpec = { fadeIn(tween(Motion.Slow, easing = Motion.Ease)) togetherWith fadeOut(tween(Motion.Base)) },
        contentKey = { it?.cardTitle() },
        label = "hero",
        modifier = modifier,
    ) { it ->
        if (it == null) return@AnimatedContent Box(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize()) {
            // Canal: o logo não serve de arte grande (é pequeno e ficaria borrado/cortado).
            val art = if (it.kind == app.meuiptv.core.model.Kind.LIVE) null else it.backdrop ?: it.art()
            if (art != null) {
                app.meuiptv.tv.ui.components.FadedArt(
                    art,
                    Modifier.align(Alignment.TopEnd).width(560.dp).height(330.dp),
                )
            }
            Column(Modifier.padding(start = Tokens.SafeH, top = 92.dp).width(470.dp)) {
                Text(
                    it.cardTitle(), style = Type.Display.copy(fontSize = 40.sp, lineHeight = 44.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotEmpty()) Text(meta, style = Type.Body.copy(fontSize = 13.sp, color = Tokens.TextSecondary), modifier = Modifier.padding(top = 8.dp))
                val plot = it.plot
                if (!plot.isNullOrBlank()) Text(
                    plot, style = Type.Body.copy(fontSize = 13.sp, lineHeight = 19.sp, color = Tokens.TextSecondary),
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

/** Esmaece a imagem para a esquerda e para baixo, fundindo com o fundo ambiente. */
fun Modifier.fadeToBackground(): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.75f), 1f to Color.Black), blendMode = BlendMode.DstIn)
        drawRect(Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.7f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }
