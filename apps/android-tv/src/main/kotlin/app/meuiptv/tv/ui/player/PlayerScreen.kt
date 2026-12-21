package app.meuiptv.tv.ui.player

import android.view.KeyEvent as AndroidKey
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import androidx.tv.material3.Text
import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import app.meuiptv.core.model.Programme
import app.meuiptv.tv.data.CatalogRepository
import app.meuiptv.tv.player.ExoPlayerEngine
import app.meuiptv.tv.player.PlaybackState
import app.meuiptv.tv.player.toPlayRequest
import app.meuiptv.tv.ui.components.ProgressLine
import app.meuiptv.tv.ui.live.hm
import app.meuiptv.tv.ui.theme.Motion
import app.meuiptv.tv.ui.theme.Tokens
import app.meuiptv.tv.ui.theme.Type
import kotlinx.coroutines.delay

private const val HUD_MS = 3_500L
private const val SAVE_EVERY_MS = 10_000L

/**
 * Tela cheia. HUD aparece com qualquer tecla e some em 3,5 s.
 * Ao vivo: ↑/↓ e CH± trocam de canal. Filme/episódio: ←/→ ±10 s, OK pausa, progresso salvo para "continuar".
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    item: MediaItem,
    upcoming: List<Programme>,
    engine: ExoPlayerEngine,
    onStep: ((Int) -> Unit)?,
    onClose: () -> Unit,
    resumeAtMs: Long = 0,
    title: String = item.name,
    subtitle: String? = null,
    onProgress: ((positionMs: Long, durationMs: Long) -> Unit)? = null,
    onEnded: (() -> Unit)? = null,
) {
    val live = item.kind == Kind.LIVE
    val state by engine.state.collectAsState()
    val focus = remember { FocusRequester() }
    // Cada tecla incrementa: o HUD reaparece e o timer recomeça.
    val hudPing = remember { mutableIntStateOf(0) }
    var hudVisible by remember { mutableStateOf(true) }
    var badge by remember { mutableStateOf<String?>(null) }
    var firstItem by remember { mutableStateOf(true) }
    val progressCb by rememberUpdatedState(onProgress)
    val endedCb by rememberUpdatedState(onEnded)
    val tracks by engine.tracks.collectAsState()
    var panel by remember { mutableStateOf(false) }

    fun closePanel() { panel = false; hudPing.intValue++; runCatching { focus.requestFocus() } }

    /** Lê a posição atual do player e avisa quem guarda o progresso. */
    fun report() {
        val cb = progressCb ?: return
        val dur = engine.exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        cb(engine.exo.currentPosition, dur)
    }

    LaunchedEffect(item.id) {
        // Vindo da prévia, o canal já está tocando: nada de recarregar (a troca fica instantânea).
        if (engine.request.value?.url != item.streamUrl) engine.load(item.toPlayRequest(resumeAtMs))
        hudPing.intValue++
        if (!firstItem && live) {
            badge = item.channelNumber?.toString() ?: item.name
            delay(1_200)
            badge = null
        }
        firstItem = false
    }
    LaunchedEffect(hudPing.intValue) {
        hudVisible = true
        delay(HUD_MS)
        hudVisible = false
    }
    // Progresso salvo de tempos em tempos (se a TV desligar no meio, "continuar" ainda funciona).
    if (onProgress != null) LaunchedEffect(item.id) {
        while (true) { delay(SAVE_EVERY_MS); if (engine.exo.isPlaying) report() }
    }
    val ended = state is PlaybackState.Ended
    LaunchedEffect(ended) {
        if (ended && !live) {
            val dur = engine.exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            progressCb?.invoke(dur, dur)
            endedCb?.invoke()
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler { report(); onClose() }
    // Registrado depois, tem prioridade: com o painel aberto, Voltar só fecha o painel.
    BackHandler(enabled = panel) { closePanel() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                // Painel aberto: as setas são do painel (navegação de foco), nada de trocar canal ou avançar.
                if (panel) return@onKeyEvent false
                hudPing.intValue++
                val code = e.key.nativeKeyCode
                when {
                    code in TRACK_KEYS -> { panel = true; true }
                    // Ao vivo, OK abre áudio e legendas (pausar canal ao vivo não faz sentido). No filme, ↓ abre.
                    live && code in OK_KEYS -> { panel = true; true }
                    !live && code == AndroidKey.KEYCODE_DPAD_DOWN -> { panel = true; true }
                    onStep != null && code in STEP_PREV -> { onStep(-1); true }
                    onStep != null && code in STEP_NEXT -> { onStep(1); true }
                    code == AndroidKey.KEYCODE_DPAD_LEFT || code == AndroidKey.KEYCODE_MEDIA_REWIND -> { engine.seekBy(-10_000); true }
                    code == AndroidKey.KEYCODE_DPAD_RIGHT || code == AndroidKey.KEYCODE_MEDIA_FAST_FORWARD -> { engine.seekBy(10_000); true }
                    code in OK_KEYS -> { if (engine.exo.isPlaying) { engine.pause(); report() } else engine.play(); true }
                    // ↑/↓ no filme só mostram o HUD.
                    code == AndroidKey.KEYCODE_DPAD_UP || code == AndroidKey.KEYCODE_DPAD_DOWN -> true
                    else -> false
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false // sem controles nativos: o HUD é nosso
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setKeepContentOnPlayerReset(true)
                    isFocusable = false
                    // Legenda de TV: maior, branca com fundo translúcido, legível a 3 m.
                    subtitleView?.apply {
                        setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.2f)
                        setBottomPaddingFraction(0.07f)
                        setApplyEmbeddedStyles(false)
                        setStyle(
                            CaptionStyleCompat(
                                android.graphics.Color.WHITE, 0x99000000.toInt(), android.graphics.Color.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, android.graphics.Color.BLACK, null,
                            )
                        )
                    }
                    player = engine.exo
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        val error = (state as? PlaybackState.Error)?.message
        val paused = (state as? PlaybackState.Playing)?.paused == true
        val center = when {
            error != null -> if (live) error else error.replace("Canal", "Vídeo").replace("canal", "vídeo")
            state is PlaybackState.Loading -> if (live) "Sintonizando…" else "Carregando…"
            paused -> "Pausado"
            else -> null
        }
        AnimatedVisibility(center != null, enter = fadeIn(tween(Motion.Fast)), exit = fadeOut(tween(Motion.Base)), modifier = Modifier.align(Alignment.Center)) {
            Text(
                center.orEmpty(),
                style = Type.Body.copy(color = if (error != null) Tokens.Error else Tokens.TextPrimary, textAlign = TextAlign.Center),
                modifier = Modifier.widthIn(max = 420.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }

        AnimatedVisibility(
            visible = badge != null,
            enter = fadeIn(tween(Motion.Fast)), exit = fadeOut(tween(Motion.Base)),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 35.dp, end = Tokens.SafeH),
        ) {
            Text(badge.orEmpty(), style = Type.Display.copy(fontSize = 32.sp, color = Tokens.TextPrimary.copy(alpha = 0.9f)))
        }

        // Pausado, o HUD fica: mostra onde o filme parou.
        AnimatedVisibility(
            visible = hudVisible || error != null || paused,
            enter = fadeIn(tween(Motion.Base)) + slideInVertically(tween(Motion.Slow, easing = Motion.Ease)) { it / 8 },
            exit = fadeOut(tween(Motion.Slow)) + slideOutVertically(tween(Motion.Slow, easing = Motion.Ease)) { it / 8 },
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            if (live) LiveHud(item, upcoming, tracks.hasChoices) else VodHud(engine, title, subtitle, tracks.hasChoices)
        }

        AnimatedVisibility(
            visible = panel,
            enter = fadeIn(tween(Motion.Base)) + slideInVertically(tween(Motion.Slow, easing = Motion.Ease)) { -it / 3 },
            exit = fadeOut(tween(Motion.Base)) + slideOutVertically(tween(Motion.Base, easing = Motion.Ease)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TracksPanel(
                tracks,
                onAudio = { engine.selectAudio(it) },
                onSubtitle = { engine.selectSubtitle(it) },
                onClose = ::closePanel,
            )
        }
    }
}

private val TRACK_KEYS = setOf(AndroidKey.KEYCODE_CAPTIONS, AndroidKey.KEYCODE_MEDIA_AUDIO_TRACK, AndroidKey.KEYCODE_MENU)

/** "↓ Áudio e legendas": só aparece quando o vídeo tem o que escolher. */
@Composable
private fun TracksHint(key: String) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = Tokens.TextPrimary, fontWeight = FontWeight.Bold)) { append(key) }
            append("  Áudio e legendas")
        },
        style = Type.Small.copy(color = Tokens.TextSecondary),
    )
}

private val STEP_PREV = setOf(AndroidKey.KEYCODE_DPAD_UP, AndroidKey.KEYCODE_CHANNEL_UP, AndroidKey.KEYCODE_PAGE_UP)
private val STEP_NEXT = setOf(AndroidKey.KEYCODE_DPAD_DOWN, AndroidKey.KEYCODE_CHANNEL_DOWN, AndroidKey.KEYCODE_PAGE_DOWN)
private val OK_KEYS = setOf(AndroidKey.KEYCODE_DPAD_CENTER, AndroidKey.KEYCODE_ENTER, AndroidKey.KEYCODE_MEDIA_PLAY_PAUSE)

private val hudBackground = Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.88f))

@Composable
private fun LiveHud(item: MediaItem, upcoming: List<Programme>, hasTracks: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(hudBackground)
            .padding(start = Tokens.SafeH, end = Tokens.SafeH, top = 100.dp, bottom = 35.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("● AO VIVO", style = Type.Overline.copy(color = Tokens.Live, fontSize = 11.sp))
            if (hasTracks) TracksHint("OK")
        }
        Spacer(Modifier.height(4.dp))
        Text(
            (item.channelNumber?.let { "$it  " } ?: "") + item.name,
            style = Type.Display, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val nowMs = System.currentTimeMillis()
        val current = upcoming.firstOrNull { it.startMs <= nowMs && it.endMs > nowMs }
        if (current != null) {
            Text("${hm(current.startMs)}–${hm(current.endMs)} · ${current.title}", style = Type.Body.copy(color = Tokens.TextSecondary, fontSize = 14.sp))
            ProgressLine(
                (nowMs - current.startMs).toFloat() / (current.endMs - current.startMs).coerceAtLeast(1),
                Tokens.Live, Modifier.padding(top = 13.dp), height = 4.dp,
            )
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(17.dp)) {
                upcoming.filter { it.startMs >= current.endMs }.take(3).forEach { p ->
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = Tokens.TextPrimary, fontWeight = FontWeight.Bold)) { append(hm(p.startMs)) }
                            append("  ")
                            append(p.title)
                        },
                        style = Type.Small.copy(color = Tokens.TextSecondary),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Text(CatalogRepository.displayCategory(item.categoryId), style = Type.Body.copy(color = Tokens.TextSecondary, fontSize = 14.sp))
        }
    }
}

/** HUD de filme/episódio: título, linha de apoio, barra de progresso com tempo decorrido e restante. */
@OptIn(UnstableApi::class)
@Composable
private fun VodHud(engine: ExoPlayerEngine, title: String, subtitle: String?, hasTracks: Boolean) {
    var pos by remember { mutableLongStateOf(engine.exo.currentPosition) }
    var dur by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        // Só enquanto o HUD está na tela.
        while (true) {
            pos = engine.exo.currentPosition
            dur = engine.exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            delay(500)
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(hudBackground)
            .padding(start = Tokens.SafeH, end = Tokens.SafeH, top = 100.dp, bottom = 35.dp)
    ) {
        Text(title, style = Type.Display, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrEmpty()) {
            Text(subtitle, style = Type.Body.copy(color = Tokens.TextSecondary, fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ProgressLine(if (dur > 0) pos.toFloat() / dur else 0f, Color.White, Modifier.padding(top = 13.dp), height = 4.dp)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(pos), style = Type.Small.copy(color = Tokens.TextSecondary))
            if (hasTracks) TracksHint("↓")
            if (dur > 0) Text("−" + clock(dur - pos), style = Type.Small.copy(color = Tokens.TextSecondary))
        }
    }
}

/** 1:02:03 ou 12:34. */
fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
