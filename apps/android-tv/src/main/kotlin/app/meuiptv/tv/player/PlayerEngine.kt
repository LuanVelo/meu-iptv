package app.meuiptv.tv.player

import app.meuiptv.core.model.Kind
import app.meuiptv.core.model.MediaItem
import kotlinx.coroutines.flow.StateFlow

/** A UI só conversa com esta interface; hoje a implementação é o ExoPlayer (Media3). */
interface PlayerEngine {
    val state: StateFlow<PlaybackState>
    /** O que está carregado agora: a prévia e a tela cheia compartilham o mesmo player sem recarregar. */
    val request: StateFlow<PlayRequest?>

    /** Faixas de áudio e legenda do que está tocando (vazias até o vídeo carregar). */
    val tracks: StateFlow<MediaTracks>

    fun load(request: PlayRequest)
    fun selectAudio(id: String)
    /** null desliga a legenda. A escolha vira o idioma preferido para os próximos vídeos. */
    fun selectSubtitle(id: String?)
    fun play()
    fun pause()
    fun seekBy(deltaMs: Long)
    fun stop()
    fun release()
}

data class PlayRequest(
    val url: String,
    val live: Boolean,
    val fallbackUrl: String? = null,
    val resumeAtMs: Long = 0,
    /** Cabeçalhos exigidos pelo stream (User-Agent, Referer), vindos do M3U. */
    val headers: Map<String, String> = emptyMap(),
)

fun MediaItem.toPlayRequest(resumeAtMs: Long = 0) = PlayRequest(
    url = streamUrl.orEmpty(), live = kind == Kind.LIVE, fallbackUrl = fallbackUrl, resumeAtMs = resumeAtMs, headers = headers,
)

data class Track(val id: String, val label: String, val detail: String?, val selected: Boolean)

data class MediaTracks(val audio: List<Track> = emptyList(), val subtitles: List<Track> = emptyList()) {
    /** Vale abrir o painel: mais de um áudio ou alguma legenda. */
    val hasChoices: Boolean get() = audio.size > 1 || subtitles.isNotEmpty()
    val subtitlesOff: Boolean get() = subtitles.none { it.selected }
}

sealed interface PlaybackState {
    data object Idle : PlaybackState
    data object Loading : PlaybackState
    data class Playing(val paused: Boolean, val positionMs: Long, val durationMs: Long?) : PlaybackState
    data object Ended : PlaybackState
    data class Error(val message: String) : PlaybackState
}
