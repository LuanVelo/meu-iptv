package app.meuiptv.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import java.util.Locale
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
class ExoPlayerEngine(context: Context, private val okHttp: OkHttpClient) : PlayerEngine {

    private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val state: StateFlow<PlaybackState> = _state

    private val _request = MutableStateFlow<PlayRequest?>(null)
    override val request: StateFlow<PlayRequest?> = _request

    private var current: PlayRequest? = null
    private var triedFallback = false
    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    val exo: ExoPlayer = ExoPlayer.Builder(context)
        // Decoders por software (FFmpeg) entram aqui depois, para AC3/E-AC3 em aparelhos sem suporte.
        .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setLoadControl(
            // Buffer curto para começar rápido (meta: < 1,5 s até o primeiro frame no ao vivo).
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 50_000, 1_000, 2_000)
                .build()
        )
        .build()
        .apply {
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) = publish()
                override fun onIsPlayingChanged(isPlaying: Boolean) = publish()
                override fun onPlayerError(error: PlaybackException) = handleError(error)
                override fun onTracksChanged(tracks: Tracks) = publishTracks(tracks)
            })
            // Idiomas escolhidos antes valem para todo vídeo novo.
            val audio = prefs.getString(KEY_AUDIO, null)
            val text = prefs.getString(KEY_TEXT, null)
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .apply { if (audio != null) setPreferredAudioLanguage(audio) }
                .apply {
                    when (text) {
                        null -> Unit
                        TEXT_OFF -> setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        else -> setPreferredTextLanguage(text)
                    }
                }
                .build()
        }

    private val _tracks = MutableStateFlow(MediaTracks())
    override val tracks: StateFlow<MediaTracks> = _tracks

    /** id da faixa → grupo e índice no ExoPlayer, para aplicar a escolha. */
    private val trackRefs = HashMap<String, Pair<Tracks.Group, Int>>()

    private fun publishTracks(tracks: Tracks) {
        trackRefs.clear()
        val audio = ArrayList<Track>()
        val text = ArrayList<Track>()
        tracks.groups.forEachIndexed { g, group ->
            val type = group.type
            if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_TEXT) return@forEachIndexed
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val f = group.getTrackFormat(i)
                val id = "$g:$i"
                trackRefs[id] = group to i
                val list = if (type == C.TRACK_TYPE_AUDIO) audio else text
                list += Track(
                    id = id,
                    label = trackName(f, list.size + 1),
                    detail = if (type == C.TRACK_TYPE_AUDIO) audioDetail(f) else textDetail(f),
                    selected = group.isTrackSelected(i),
                )
            }
        }
        _tracks.value = MediaTracks(dedupe(audio), dedupe(text))
    }

    override fun selectAudio(id: String) {
        val (group, index) = trackRefs[id] ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .apply { group.getTrackFormat(index).language?.let { setPreferredAudioLanguage(it) } }
            .build()
        group.getTrackFormat(index).language?.let { prefs.edit().putString(KEY_AUDIO, it).apply() }
    }

    override fun selectSubtitle(id: String?) {
        val ref = id?.let { trackRefs[it] }
        val b = exo.trackSelectionParameters.buildUpon()
        if (ref == null) {
            b.clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            prefs.edit().putString(KEY_TEXT, TEXT_OFF).apply()
        } else {
            val (group, index) = ref
            val lang = group.getTrackFormat(index).language
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
                .apply { if (lang != null) setPreferredTextLanguage(lang) }
            if (lang != null) prefs.edit().putString(KEY_TEXT, lang).apply()
        }
        exo.trackSelectionParameters = b.build()
    }

    private fun trackName(f: Format, n: Int): String {
        val lang = f.language?.takeIf { it.isNotBlank() && it != "und" && it != C.LANGUAGE_UNDETERMINED }
            ?.let { Locale.forLanguageTag(it).getDisplayLanguage(PT_BR).takeIf { d -> d.isNotBlank() && d != it } }
            ?.replaceFirstChar { it.titlecase(PT_BR) }
        val label = f.label?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            lang != null && label != null && !label.equals(lang, ignoreCase = true) && !label.contains(lang, ignoreCase = true) -> "$lang ($label)"
            label != null -> label
            lang != null -> lang
            else -> "Faixa $n"
        }
    }

    private fun audioDetail(f: Format): String? = listOfNotNull(
        when (f.channelCount) { 1 -> "Mono"; 2 -> "Estéreo"; 6 -> "5.1"; 8 -> "7.1"; else -> null },
        when (f.sampleMimeType) {
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus"
            MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
            else -> null
        },
        "Descrição de áudio".takeIf { f.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0 },
    ).joinToString(" · ").ifEmpty { null }

    private fun textDetail(f: Format): String? = listOfNotNull(
        "Forçada".takeIf { f.selectionFlags and C.SELECTION_FLAG_FORCED != 0 },
        "Para surdos".takeIf { f.roleFlags and (C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND or C.ROLE_FLAG_CAPTION) != 0 },
    ).joinToString(" · ").ifEmpty { null }

    /** Duas faixas com o mesmo nome ganham número ("Português 2"), para dar para distinguir. */
    private fun dedupe(list: List<Track>): List<Track> {
        val seen = HashMap<String, Int>()
        return list.map { t ->
            val key = t.label + "|" + t.detail
            val n = (seen[key] ?: 0) + 1
            seen[key] = n
            if (n == 1) t else t.copy(label = "${t.label} $n")
        }
    }

    override fun load(request: PlayRequest) {
        current = request
        _request.value = request
        triedFallback = false
        start(request.url, request)
    }

    private fun start(url: String, request: PlayRequest) {
        _state.value = PlaybackState.Loading
        val path = url.substringBefore('?').lowercase()
        val item = MediaItem.Builder()
            .setUri(url)
            .apply {
                when {
                    path.endsWith(".m3u8") -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    path.endsWith(".mpd") -> setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
            .apply {
                if (request.live) setLiveConfiguration(
                    MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(6_000).build()
                )
            }
            .build()
        // Fonte por pedido: cada canal pode exigir User-Agent/Referer próprios.
        val dataSource = OkHttpDataSource.Factory(okHttp).setDefaultRequestProperties(request.headers)
        val source = DefaultMediaSourceFactory(dataSource).createMediaSource(item)
        // A faixa escolhida no vídeo anterior não vale aqui; os idiomas preferidos, sim.
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().clearOverrides().build()
        _tracks.value = MediaTracks()
        exo.setMediaSource(source, if (request.live || request.resumeAtMs <= 10_000) C.TIME_UNSET else request.resumeAtMs)
        exo.prepare()
        exo.play()
    }

    private fun handleError(error: PlaybackException) {
        val req = current
        val fb = req?.fallbackUrl
        if (req != null && fb != null && !triedFallback) {
            triedFallback = true
            start(fb, req)
            return
        }
        _state.value = PlaybackState.Error(friendly(error))
    }

    private fun friendly(e: PlaybackException): String = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Sem conexão com o servidor do canal."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Canal fora do ar (o servidor recusou)."
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Canal não encontrado no servidor."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "O canal enviou dados inválidos."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Formato de vídeo/áudio não suportado neste aparelho."
        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> "O ao vivo atrasou demais. Tente de novo."
        else -> "Não foi possível tocar (${e.errorCodeName})."
    }

    private fun publish() {
        if (_state.value is PlaybackState.Error) return
        _state.value = when (exo.playbackState) {
            Player.STATE_BUFFERING -> PlaybackState.Loading
            Player.STATE_READY -> PlaybackState.Playing(
                paused = !exo.playWhenReady,
                positionMs = exo.currentPosition,
                durationMs = exo.duration.takeIf { it != C.TIME_UNSET },
            )
            Player.STATE_ENDED -> PlaybackState.Ended
            else -> PlaybackState.Idle
        }
    }

    override fun play() { exo.play() }
    override fun pause() { exo.pause() }
    override fun seekBy(deltaMs: Long) {
        if (!exo.isCurrentMediaItemLive) exo.seekTo((exo.currentPosition + deltaMs).coerceAtLeast(0))
    }
    override fun stop() { exo.stop(); current = null; _request.value = null; _state.value = PlaybackState.Idle }
    override fun release() { exo.release() }

    private companion object {
        const val KEY_AUDIO = "audio_lang"
        const val KEY_TEXT = "text_lang"
        const val TEXT_OFF = "off"
        val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
    }
}
