// Player de reserva: ExoPlayer (Media3 1.6.1, HLS) com a mesma interface
// mínima do MpvPlayer (PlayerEngine), para o PlayerScreen trocar de motor
// sem saber qual está a tocar.
//
// Qualidades a partir das faixas do próprio ExoPlayer
// (Tracks.Group.getTrackFormat(it) — em Media3 1.6.1 NÃO existe
// group.getFormat(it); o erro foi o que quebrou o build 161 do Otaku Life
// 1.3.7), com as variantes da playlist como fallback no PlayerScreen.
// A seleção é por altura máxima no DefaultTrackSelector — sem recriar o
// player e sem reiniciar o vídeo.
package com.multifontes.leitor.teste.ui.player

import android.content.Context
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.multifontes.leitor.teste.data.api.ApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class Media3Player(context: Context, scope: CoroutineScope) : PlayerEngine {

    private val appContext = context.applicationContext
    private val playerJob = SupervisorJob(scope.coroutineContext[Job])
    private val playerScope = CoroutineScope(scope.coroutineContext + playerJob + Dispatchers.Main)
    private val trackSelector = DefaultTrackSelector(appContext)
    private val player: ExoPlayer

    private val _positionMs = MutableStateFlow(0L)
    private val _durationMs = MutableStateFlow(0L)
    private val _isPlaying = MutableStateFlow(false)
    private val _isReady = MutableStateFlow(false)
    private val _error = MutableStateFlow<String?>(null)
    private val _tracks = MutableStateFlow<List<MpvTrack>>(emptyList())
    private val _endedCount = MutableStateFlow(0)

    override val positionMs: StateFlow<Long> = _positionMs
    override val durationMs: StateFlow<Long> = _durationMs
    override val isPlaying: StateFlow<Boolean> = _isPlaying
    override val isReady: StateFlow<Boolean> = _isReady
    override val error: StateFlow<String?> = _error
    override val tracks: StateFlow<List<MpvTrack>> = _tracks
    override val endedCount: StateFlow<Int> = _endedCount

    @Volatile
    private var released = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            _isReady.value = state == Player.STATE_READY
            if (state == Player.STATE_ENDED) {
                _isPlaying.value = false
                _endedCount.value += 1
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _isPlaying.value = false
            _error.value = "Media3: ${describePlaybackError(error)}"
        }

        override fun onTracksChanged(tracks: Tracks) {
            _tracks.value = currentTracks()
        }
    }

    init {
        player = ExoPlayer.Builder(appContext)
            .setTrackSelector(trackSelector)
            .build()
        player.addListener(listener)
        startPolling()
    }

    private fun startPolling() {
        playerScope.launch {
            while (isActive) {
                if (!released) {
                    runCatching {
                        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
                        _durationMs.value = player.duration.coerceAtLeast(0L)
                        _isPlaying.value = player.isPlaying
                        val heights = currentTracks()
                        if (heights != _tracks.value) _tracks.value = heights
                    }
                }
                delay(500)
            }
        }
    }

    override fun play(url: String, startPositionMs: Long, referer: String?) {
        if (released) return
        _error.value = null
        _isReady.value = false
        val headers = mutableMapOf<String, String>()
        if (!referer.isNullOrBlank()) headers["Referer"] = referer
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ApiClient.USER_AGENT)
            .setDefaultRequestProperties(headers)
        // HLS forçado: as URLs assinadas do AnimeFire muitas vezes não
        // têm extensão .m3u8 (mesma regra do Otaku Life 1.3.6).
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()
        // setMediaSourceFactory só existe no ExoPlayer.Builder — não na
        // interface ExoPlayer (Media3 1.6.1). A factory é por play (o
        // Referer muda por fonte), por isso cria-se o MediaSource com ela
        // e entrega-se ao player com setMediaSource (este existe na
        // interface). O MediaItem fica dentro do MediaSource.
        val mediaSource = DefaultMediaSourceFactory(httpFactory).createMediaSource(mediaItem)
        player.setMediaSource(mediaSource)
        if (startPositionMs > 0L) player.seekTo(startPositionMs)
        player.prepare()
        player.playWhenReady = true
    }

    override fun pause() {
        if (released) return
        player.playWhenReady = false
    }

    override fun resume() {
        if (released) return
        player.playWhenReady = true
    }

    override fun seekTo(seconds: Double) {
        if (released) return
        player.seekTo((seconds * 1000).toLong().coerceAtLeast(0L))
    }

    /**
     * trackId é a altura em p ("720", ver currentTracks) — impõe a altura
     * máxima no track selector; null = Auto (limpa o limite, adaptativo
     * livre). Sem recriar o player, sem perder o ponto.
     */
    override fun setQuality(trackId: String?) {
        if (released) return
        val height = trackId?.toIntOrNull()
        trackSelector.setParameters(
            trackSelector.buildUponParameters().apply {
                if (height == null) {
                    clearVideoSizeConstraints()
                } else {
                    setMaxVideoSize(Int.MAX_VALUE, height)
                }
            }.build(),
        )
    }

    override fun setVolume(volume: Float) {
        if (released) return
        player.volume = volume.coerceIn(0f, 1f)
    }

    override fun attachSurface(surface: Surface) {
        if (released) return
        runCatching { player.setVideoSurface(surface) }
    }

    override fun detachSurface() {
        if (released) return
        runCatching { player.setVideoSurface(null) }
    }

    override fun clearError() {
        _error.value = null
    }

    /** Alturas de vídeo das faixas do ExoPlayer (fonte da verdade para a
     *  qualidade). O id de cada faixa é a altura em string. */
    override fun currentTracks(): List<MpvTrack> {
        if (released) return emptyList()
        return runCatching {
            player.currentTracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .flatMap { group ->
                    (0 until group.length).map { group.getTrackFormat(it).height }
                }
                .filter { it > 0 }
                .distinct()
                .sortedDescending()
                .map { MpvTrack(label = "${it}p", height = it, id = it.toString()) }
        }.getOrDefault(emptyList())
    }

    override fun release() {
        if (released) return
        released = true
        playerJob.cancel()
        runCatching { player.removeListener(listener) }
        runCatching { player.release() }
    }
}

/** Mensagem de erro real do ExoPlayer: nome do código + causa, quando há. */
private fun describePlaybackError(error: PlaybackException): String {
    val code = runCatching { error.errorCodeName }.getOrNull()
        ?.takeIf { it.isNotBlank() } ?: "código ${error.errorCode}"
    val cause = error.cause?.message?.takeIf { it.isNotBlank() }
    return listOfNotNull(code, cause).joinToString(": ")
}
