package app.meuiptv.tv.ui.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.tv.data.CatalogRepository
import app.meuiptv.tv.data.ListFilter
import app.meuiptv.tv.ui.components.LocalAmbient
import app.meuiptv.tv.ui.components.StartBringIntoViewSpec
import app.meuiptv.tv.ui.components.seedColor
import app.meuiptv.tv.ui.live.LiveViewModel
import app.meuiptv.tv.ui.theme.Motion
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import app.meuiptv.tv.ui.vod.ChannelCard
import app.meuiptv.tv.ui.vod.PosterCard
import app.meuiptv.tv.ui.vod.VodViewModel
import app.meuiptv.tv.ui.vod.cardTitle
import kotlinx.coroutines.delay

private const val SPACE = "espaço"
private const val DELETE = "⌫"
private const val TO_NUM = "123"
private const val TO_ABC = "abc"
private val LETTERS = ('a'..'z').map { it.toString() }
private val DIGITS = ('1'..'9').map { it.toString() } + "0"
private const val COLS = 6
private val PanelW = 282.dp
private val KeyW = 42.dp
private val KeyH = 38.dp

private data class ResultRow(val key: String, val title: String, val items: List<MediaItem>)

/**
 * Buscar, como no app TV da Apple: à esquerda o campo e o teclado em grade (6 colunas, com espaço, apagar e 123),
 * à direita os resultados em prateleiras por tipo, que aparecem enquanto digita. Só setas e OK; nunca abre o
 * teclado do sistema. Sem acento e sem caixa: "sao" acha "São Paulo". Teclado físico também digita.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(repo: CatalogRepository, vod: VodViewModel, live: LiveViewModel, entry: FocusRequester) {
    val ambient = LocalAmbient.current
    var query by rememberSaveable { mutableStateOf("") }
    var numbers by rememberSaveable { mutableStateOf(false) }
    val progress by vod.progress.collectAsStateWithLifecycle()
    val firstKey = remember { FocusRequester() }

    // Espera ~250 ms sem digitar antes de buscar: cada letra não dispara uma consulta.
    val results by produceState<List<ResultRow>?>(null, query) {
        if (query.isBlank()) { value = null; return@produceState }
        delay(250)
        val r = repo.searchAll(query)
        value = listOfNotNull(
            r[Kind.MOVIE]?.takeIf { it.isNotEmpty() }?.let { ResultRow("movie", "Filmes", it) },
            r[Kind.SERIES]?.takeIf { it.isNotEmpty() }?.let { ResultRow("series", "Séries", it) },
            r[Kind.LIVE]?.takeIf { it.isNotEmpty() }?.let { ResultRow("live", "Canais", it) },
        )
    }
    var focusedTitle by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedTitle) { ambient.set(seedColor(focusedTitle ?: "Buscar")) }

    fun type(k: String) {
        when (k) {
            TO_NUM -> numbers = true
            TO_ABC -> numbers = false
            SPACE -> if (query.isNotEmpty() && !query.endsWith(" ")) query += " "
            DELETE -> query = query.dropLast(1)
            else -> query = (query + k).take(40)
        }
    }

    Row(
        Modifier
            .fillMaxSize()
            .focusRequester(entry)
            // Entrar na aba (↓ da barra) cai no teclado; voltar do detalhe cai no card de onde saiu.
            .focusRestorer { firstKey }
            .focusGroup()
            // Teclado físico: letras e números digitam, Backspace apaga. As setas continuam navegando.
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.Backspace, Key.Delete -> { type(DELETE); true }
                    Key.Spacebar -> { type(SPACE); true }
                    else -> {
                        val c = e.utf16CodePoint.toChar()
                        if (c.isLetterOrDigit()) { type(c.lowercaseChar().toString()); true } else false
                    }
                }
            },
    ) {
        // ---- Esquerda: campo + teclado ----
        Column(Modifier.padding(start = Tokens.SafeH, top = 92.dp).width(PanelW)) {
            SearchField(query)
            Spacer(Modifier.height(14.dp))
            Keyboard(numbers, firstKey, onKey = ::type, onFocus = { focusedTitle = null })
        }
        Spacer(Modifier.width(22.dp))
        // ---- Direita: resultados ----
        Box(Modifier.fillMaxHeight().weight(1f)) {
            val r = results
            when {
                query.isBlank() -> Message("Busque filmes, séries e canais", "Não precisa de acento nem de maiúscula.")
                r == null -> Message("Buscando…", "")
                r.isEmpty() -> Message("Nada encontrado", "Nenhum filme, série ou canal com “${query.trim()}”.")
                else -> Results(
                    rows = r,
                    progress = { item -> progress[item.id]?.takeIf { it.resumable && item.kind == Kind.MOVIE }?.fraction ?: 0f },
                    onFocus = { focusedTitle = it.cardTitle() },
                    onClick = { item -> if (item.kind == Kind.LIVE) live.open(item, within = ListFilter.All) else vod.openDetail(item) },
                    onLongClick = { item -> if (item.kind == Kind.LIVE) live.toggleFavorite(item.id) else vod.toggleFavorite(item) },
                )
            }
        }
    }
}

/** Campo de busca em vidro: lupa + termo (ou "Buscar" apagado) + cursor. */
@Composable
private fun SearchField(query: String) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).background(Tokens.GlassHi, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⌕", style = Type.Headline.copy(fontSize = 20.sp, color = Tokens.TextSecondary))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (query.isEmpty()) Text("Buscar", style = Type.Headline.copy(fontSize = 19.sp, color = Tokens.TextTertiary))
                else Text(query, style = Type.Headline.copy(fontSize = 19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Cursor()
            }
        }
    }
}

@Composable
private fun Cursor() {
    val blink by produceState(1f) { while (true) { delay(530); value = if (value > 0f) 0f else 1f } }
    Box(Modifier.padding(start = 2.dp).width(2.dp).height(22.dp).graphicsLayer { alpha = blink }.background(Tokens.Live))
}

/**
 * Teclado em grade, como no tvOS: linha de ações (abc/123, espaço, apagar) e as teclas em 6 colunas.
 * Nada rola; o foco anda tecla a tecla. → na última coluna vai para os resultados.
 */
@Composable
private fun Keyboard(numbers: Boolean, firstKey: FocusRequester, onKey: (String) -> Unit, onFocus: () -> Unit) {
    val keys = if (numbers) DIGITS else LETTERS
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Key(if (numbers) TO_ABC else TO_NUM, KeyW * 1.5f, onKey, onFocus)
            Key(SPACE, KeyW * 2.5f + 5.dp, onKey, onFocus)
            Key(DELETE, KeyW * 2f, onKey, onFocus)
        }
        keys.chunked(COLS).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEachIndexed { c, k ->
                    Key(k, KeyW, onKey, onFocus, if (r == 0 && c == 0) Modifier.focusRequester(firstKey) else Modifier)
                }
            }
        }
    }
}

@Composable
private fun Key(label: String, width: androidx.compose.ui.unit.Dp, onKey: (String) -> Unit, onFocus: () -> Unit, modifier: Modifier = Modifier) {
    val action = label.length > 1 || label == DELETE
    Surface(
        onClick = { onKey(label) },
        modifier = modifier.size(width, KeyH).onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x14FFFFFF), contentColor = Tokens.TextPrimary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
            pressedContainerColor = Color(0xFFD0D0D4), pressedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = if (action) Type.Small.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.Unspecified)
                else Type.Headline.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.Unspecified),
            )
        }
    }
}

@Composable
private fun Message(title: String, sub: String) {
    Column(Modifier.padding(top = 98.dp, end = Tokens.SafeH)) {
        Text(title, style = Type.Display.copy(fontSize = 26.sp, color = Tokens.TextSecondary))
        if (sub.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(sub, style = Type.Body.copy(color = Tokens.TextTertiary))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun Results(
    rows: List<ResultRow>,
    progress: (MediaItem) -> Float,
    onFocus: (MediaItem) -> Unit,
    onClick: (MediaItem) -> Unit,
    onLongClick: (MediaItem) -> Unit,
) {
    val startPx = with(LocalDensity.current) { 4.dp.toPx() }
    var focusedRow by remember { mutableIntStateOf(-1) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 84.dp, bottom = 200.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(rows, key = { _, r -> r.key }) { idx, row ->
            val alpha by animateFloatAsState(
                if (focusedRow == -1 || idx == focusedRow) 1f else 0.7f, tween(Motion.Base, easing = Motion.Ease), label = "rowAlpha",
            )
            Column(Modifier.graphicsLayer { this.alpha = alpha; compositingStrategy = CompositingStrategy.ModulateAlpha }) {
                Text("${row.title}  ${row.items.size}${if (row.items.size >= 40) "+" else ""}",
                    style = Type.RowTitle.copy(color = Tokens.TextPrimary), modifier = Modifier.padding(start = 4.dp))
                CompositionLocalProvider(LocalBringIntoViewSpec provides remember(startPx) { StartBringIntoViewSpec(startPx) }) {
                    LazyRow(
                        modifier = Modifier.focusRestorer(),
                        contentPadding = PaddingValues(start = 4.dp, end = Tokens.SafeH, top = 11.dp, bottom = 11.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        items(row.items, key = { it.id }) { item ->
                            val focused = { onFocus(item); focusedRow = idx }
                            if (item.kind == Kind.LIVE) {
                                ChannelCard(item, onClick = { onClick(item) }, onLongClick = { onLongClick(item) }, onFocused = focused)
                            } else {
                                PosterCard(item, progress(item), onClick = { onClick(item) }, onLongClick = { onLongClick(item) }, onFocused = focused)
                            }
                        }
                    }
                }
            }
        }
    }
}
