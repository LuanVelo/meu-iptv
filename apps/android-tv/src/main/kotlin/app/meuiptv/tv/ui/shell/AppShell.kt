package app.meuiptv.tv.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.meuiptv.tv.data.CatalogRepository
import app.meuiptv.tv.data.ListFilter
import app.meuiptv.tv.data.SyncStatus
import app.meuiptv.tv.player.ExoPlayerEngine
import app.meuiptv.tv.ui.components.AmbientBackground
import app.meuiptv.tv.ui.components.AmbientState
import app.meuiptv.tv.ui.components.LocalAmbient
import app.meuiptv.tv.ui.components.PillButton
import app.meuiptv.tv.ui.components.seedColor
import app.meuiptv.tv.ui.live.LiveScreen
import app.meuiptv.tv.ui.live.LiveViewModel
import app.meuiptv.tv.ui.live.hm
import app.meuiptv.tv.ui.player.PlayerScreen
import app.meuiptv.tv.ui.setup.SetupScreen
import app.meuiptv.tv.ui.home.HomeScreen
import app.meuiptv.tv.ui.setup.SendFromPhoneScreen
import app.meuiptv.core.source.SourceConfig
import app.meuiptv.tv.ui.vod.DetailScreen
import app.meuiptv.tv.ui.vod.VodScreen
import app.meuiptv.tv.ui.vod.VodViewModel
import app.meuiptv.core.model.Kind
import app.meuiptv.tv.ui.theme.Motion
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.delay

private val TABS = listOf("Início", "Ao vivo", "Filmes", "Séries", "Minha lista", "Buscar", "Ajustes")
private const val LIVE = 1
private const val MOVIES = 2
private const val SERIES = 3
private const val SEARCH = 5
private const val SETTINGS = 6
/** Aba "casa" do Voltar (conteúdo → aba → casa → sair). Vira Início quando ele existir. */
private const val HOME = 0

/**
 * Casca do app: fundo ambiente, barra de abas em pílula (some quando o foco desce),
 * conteúdo da aba, player por cima e Voltar subindo um nível por vez.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppShell(live: LiveViewModel, vod: VodViewModel, engine: ExoPlayerEngine, repo: CatalogRepository, onExit: () -> Unit) {
    val ambient = remember { AmbientState() }
    var tab by rememberSaveable { mutableIntStateOf(HOME) }
    var tabsFocused by remember { mutableStateOf(false) }
    var exitAsk by remember { mutableStateOf(false) }
    var setupOpen by remember { mutableStateOf(false) }
    var sendOpen by remember { mutableStateOf(false) }
    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    val tabReq = remember { List(TABS.size) { FocusRequester() } }
    // Entrada do conteúdo da aba atual: ↓ na barra de abas vai direto para ela.
    val contentEntry = remember { FocusRequester() }
    val playing by live.playing.collectAsStateWithLifecycle()
    val vodPlaying by vod.playing.collectAsStateWithLifecycle()
    val detail by vod.detail.collectAsStateWithLifecycle()
    val vodOverlay = vodPlaying != null || detail != null
    // Canal aberto fora do Ao vivo (pela Início): também é uma camada por cima das prateleiras.
    val overShelves = vodOverlay || (playing != null && tab != LIVE)

    // Fechou detalhe/player: o foco volta para o card de onde saiu.
    LaunchedEffect(overShelves) {
        if (!overShelves && (tab == HOME || tab == MOVIES || tab == SERIES || tab == SEARCH)) { delay(30); runCatching { contentEntry.requestFocus() } }
    }

    BackHandler(enabled = playing == null && !vodOverlay && !setupOpen && !sendOpen && !exitAsk) {
        when {
            !tabsFocused -> runCatching { tabReq[tab].requestFocus() }
            tab != HOME -> { tab = HOME; runCatching { tabReq[HOME].requestFocus() } }
            else -> exitAsk = true
        }
    }

    CompositionLocalProvider(LocalAmbient provides ambient) {
        Box(Modifier.fillMaxSize().background(Tokens.Bg)) {
            AmbientBackground(ambient)

            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(Motion.Fast)) },
                label = "tab",
            ) { t ->
                when (t) {
                    HOME -> HomeScreen(
                        vod = vod, live = live, entry = contentEntry,
                        requestInitialFocus = !initialFocusDone, onInitialFocusDone = { initialFocusDone = true },
                    )
                    LIVE -> LiveScreen(
                        vm = live, engine = engine, playerOpen = playing != null,
                        requestInitialFocus = !initialFocusDone, onInitialFocusDone = { initialFocusDone = true },
                        entry = contentEntry,
                    )
                    MOVIES -> VodScreen(Kind.MOVIE, vod, contentEntry)
                    SERIES -> VodScreen(Kind.SERIES, vod, contentEntry)
                    SEARCH -> app.meuiptv.tv.ui.search.SearchScreen(repo, vod, live, contentEntry)
                    SETTINGS -> SettingsScreen(repo, onOpenSetup = { setupOpen = true }, onOpenSend = { sendOpen = true }, entry = contentEntry)
                    else -> ComingSoon(TABS[t])
                }
            }

            TabBar(
                selected = tab, requesters = tabReq, visible = tabsFocused,
                onSelect = { tab = it }, onFocusChange = { tabsFocused = it },
                onDown = { runCatching { contentEntry.requestFocus() } },
            )

            playing?.let { p ->
                PlayerScreen(item = p.item, upcoming = p.upcoming, engine = engine, onStep = live::step,
                    // Fora do Ao vivo não há prévia para continuar tocando: fechar a tela cheia para o vídeo.
                    onClose = { live.close(); if (tab != LIVE) engine.stop() })
            }

            detail?.let { d -> DetailScreen(d, vod, playerOpen = vodPlaying != null, onClose = vod::closeDetail) }

            vodPlaying?.let { p ->
                PlayerScreen(
                    item = p.item, upcoming = emptyList(), engine = engine, onStep = null,
                    onClose = { vod.closePlayer(); engine.stop() },
                    resumeAtMs = p.resumeAtMs, title = p.title, subtitle = p.subtitle,
                    onProgress = { pos, dur -> vod.saveProgress(p.item, pos, dur) },
                    onEnded = vod::onEnded,
                )
            }

            if (setupOpen) {
                BackHandler { setupOpen = false }
                SetupScreen(
                    current = repo.source(), canCancel = true,
                    onSave = { repo.saveSource(it); live.setFilter(ListFilter.All); setupOpen = false },
                    onCancel = { setupOpen = false },
                    onSendFromPhone = { setupOpen = false; sendOpen = true },
                )
            }

            if (sendOpen) {
                BackHandler { sendOpen = false }
                SendFromPhoneScreen(
                    currentEpg = (repo.source() as? SourceConfig.M3u)?.epgUrls.orEmpty(),
                    onReceived = { repo.saveSource(it); live.setFilter(ListFilter.All) },
                    onClose = { sendOpen = false },
                )
            }
        }
        if (exitAsk) ExitDialog(onStay = { exitAsk = false }, onExit = onExit)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TabBar(
    selected: Int,
    requesters: List<FocusRequester>,
    visible: Boolean,
    onSelect: (Int) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onDown: () -> Unit,
) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(Motion.Base, easing = Motion.Ease), label = "tabsAlpha")
    val dy by animateFloatAsState(if (visible) 0f else -18f, tween(Motion.Slow, easing = Motion.Ease), label = "tabsY")
    Box(
        Modifier.fillMaxWidth().padding(top = 22.dp).graphicsLayer {
            this.alpha = alpha
            translationY = dy * density
        }
    ) {
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .background(Tokens.Glass, CircleShape)
                .padding(3.5.dp)
                // Subir do conteúdo sempre cai na aba atual, nunca na mais próxima (que trocaria de aba).
                .focusProperties { enter = { requesters[selected] } }
                .onFocusChanged { onFocusChange(it.hasFocus) }
                // ↓ leva ao conteúdo da aba. A busca automática do Compose não acha a lista que fica por baixo da barra.
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) { onDown(); true } else false
                }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            TABS.forEachIndexed { i, label ->
                val isSel = i == selected
                Surface(
                    onClick = { onSelect(i) },
                    modifier = Modifier
                        .focusRequester(requesters[i])
                        // Como na Apple TV: focar a aba já mostra o conteúdo dela.
                        .onFocusChanged { if (it.isFocused) onSelect(i) },
                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isSel) Tokens.GlassHi else Color.Transparent,
                        contentColor = if (isSel) Tokens.TextPrimary else Tokens.TextSecondary,
                        focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                ) {
                    Text(label, style = Type.Tab, modifier = Modifier.padding(horizontal = 15.dp, vertical = 6.dp))
                }
            }
        }
        Clock(Modifier.align(Alignment.TopEnd).padding(end = Tokens.SafeH, top = 8.dp))
    }
}

@Composable
private fun Clock(modifier: Modifier) {
    val t by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(10_000) } }
    Text(hm(t), style = Type.Clock, modifier = modifier)
}

@Composable
private fun ComingSoon(label: String) {
    val ambient = LocalAmbient.current
    LaunchedEffect(label) { ambient.set(seedColor(label)) }
    val text = when (label) {
        "Minha lista" -> "Seus filmes, séries e canais favoritos vão aparecer aqui. Os canais favoritos já estão em Ao vivo › Favoritos."
        else -> "Busca por filmes, séries e canais, sem precisar de acento."
    }
    Column(Modifier.padding(start = Tokens.SafeH, top = 150.dp).width(460.dp)) {
        Text(label, style = Type.Display.copy(fontSize = 44.sp))
        Spacer(Modifier.height(10.dp))
        Text(text, style = Type.Body.copy(color = Tokens.TextSecondary, lineHeight = 22.sp))
    }
}

@Composable
private fun SettingsScreen(repo: CatalogRepository, onOpenSetup: () -> Unit, onOpenSend: () -> Unit, entry: FocusRequester) {
    val ambient = LocalAmbient.current
    LaunchedEffect(Unit) { ambient.set(Color(0xFF3A4E8C)) }
    val status by repo.status.collectAsStateWithLifecycle()
    val syncText = when (val s = status) {
        is SyncStatus.Running -> s.step
        is SyncStatus.Done -> "${s.items} itens · guia em ${s.epgChannels} canais" + (s.note?.let { " · $it" } ?: "")
        is SyncStatus.Failed -> (if (s.hasCache) "Usando a lista salva. " else "") + s.message
        SyncStatus.Idle -> "A lista se atualiza sozinha a cada 6 horas"
    }
    Column(Modifier.padding(start = Tokens.SafeH, top = 95.dp).width(560.dp).focusRequester(entry).focusGroup()) {
        Text("Ajustes", style = Type.Display)
        Spacer(Modifier.height(14.dp))
        val srcText = when (val src = repo.source()) {
            null -> "Nenhuma lista"
            is SourceConfig.Xtream -> "Login Xtream"
            is SourceConfig.M3u -> if (src.url.startsWith("file://")) "Lista enviada pela rede" else "Lista M3U por link"
        }
        SettingRow("Fonte da lista", srcText, "Trocar", onOpenSetup)
        SettingRow("Enviar lista pelo celular ou computador", "Pela rede de casa, sem digitar no controle", "", onOpenSend)
        SettingRow("Atualizar agora", syncText, "", onClick = { repo.sync(force = true) }, error = status is SyncStatus.Failed)
    }
}

@Composable
private fun SettingRow(title: String, sub: String, value: String, onClick: () -> Unit, error: Boolean = false) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Tokens.TextPrimary,
            focusedContainerColor = Tokens.Focus, focusedContentColor = Tokens.OnFocus,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        val secondary = LocalContentColor.current.copy(alpha = 0.6f)
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.RowTitle.copy(fontSize = 15.sp))
                Text(sub, style = Type.Small.copy(color = if (error) Tokens.Error else secondary))
            }
            if (value.isNotEmpty()) Text(value, style = Type.Category.copy(color = secondary))
        }
    }
}

@Composable
private fun ExitDialog(onStay: () -> Unit, onExit: () -> Unit) {
    Dialog(onDismissRequest = onStay, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val stay = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { stay.requestFocus() } }
        Column(
            Modifier.width(380.dp).background(Color(0xF02C2C32), RoundedCornerShape(18.dp)).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Sair do Meu IPTV?", style = Type.Display.copy(fontSize = 23.sp))
            Spacer(Modifier.height(7.dp))
            Text("Você volta para a tela inicial da TV.", style = Type.Body.copy(color = Tokens.TextSecondary, textAlign = TextAlign.Center))
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PillButton("Ficar", onStay, Modifier.focusRequester(stay))
                PillButton("Sair", onExit)
            }
        }
    }
}
