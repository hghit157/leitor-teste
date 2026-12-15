// Player de anime — motor primário: libmpv (io.github.midasvo:libmpv:1.4.0,
// wrapper Kotlin dev.jdtech.mpv.MPVLib, pacote mantido do fork).
//
// API do wrapper verificada no AAR 1.4.0 (javap indisponível na VM; os
// símbolos foram confirmados nas classes): MPVLib.create(context): MPVLib?,
// setOptionString(name, value): Int, init(), destroy(), attachSurface(Surface),
// detachSurface(), command(Array<String>), setPropertyString/Double/Boolean,
// getPropertyDouble/String/Boolean/Long (nullable), getPropertyNode(String):
// MpvNode? (extensão em dev.jdtech.mpv), eventFlow(): Flow<MpvPlayerEvent>
// (extensão em dev.jdtech.mpv), MpvPlayerEvent.EndFile(reason: Int, error: Long)
// com reason = mpv_end_file_reason (EOF=0, STOP=1, QUIT=2, ERROR=3, REDIRECT=4).
//
// Se a criação/inicialização falhar (ex. biblioteca nativa indisponível),
// o construtor lança MpvInitException — o PlayerScreen apanha e usa o
// Media3Player. Nada aqui rebenta a tela.
package com.multifontes.leitor.teste.ui.player

import android.content.Context
import android.view.Surface
import com.multifontes.leitor.teste.data.api.ApiClient
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MpvNode
import dev.jdtech.mpv.MpvPlayerEvent
import dev.jdtech.mpv.eventFlow
import dev.jdtech.mpv.getPropertyNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Uma faixa de vídeo (qualidade) exposta pelo motor. `id` é o identificador
 *  que setQuality espera: no mpv, o id da faixa no track-list; no Media3, a
 *  altura em p ("720"). */
data class MpvTrack(val label: String, val height: Int, val id: String)

/**
 * Interface mínima comum aos dois motores (libmpv e Media3), para o
 * PlayerScreen trocar de motor sem saber qual está a tocar.
 * play() aceita a posição inicial (retoma de troca de áudio/qualidade/
 * fallback) e o Referer do episódio (o CDN do AnimeFire pode exigi-lo).
 */
interface PlayerEngine {
    val positionMs: StateFlow<Long>
    val durationMs: StateFlow<Long>
    val isPlaying: StateFlow<Boolean>
    val isReady: StateFlow<Boolean>
    val error: StateFlow<String?>
    val tracks: StateFlow<List<MpvTrack>>
    /** Contador de fins de ficheiro naturais (aumenta 1x por fim de vídeo). */
    val endedCount: StateFlow<Int>

    fun play(url: String, startPositionMs: Long = 0L, referer: String? = null)
    fun pause()
    fun resume()
    fun seekTo(seconds: Double)
    /** trackId null = Auto; senão o id de currentTracks(). */
    fun setQuality(trackId: String?)
    fun setVolume(volume: Float)
    fun attachSurface(surface: Surface)
    fun detachSurface()
    fun clearError()
    fun currentTracks(): List<MpvTrack>
    fun release()
}

/** A inicialização do mpv falhou (biblioteca nativa indisponível ou init
 *  com erro). O PlayerScreen trata como "usar o Media3". */
class MpvInitException(message: String) : Exception(message)

class MpvPlayer(context: Context, scope: CoroutineScope) : PlayerEngine {

    private val playerJob = SupervisorJob(scope.coroutineContext[Job])
    private val playerScope = CoroutineScope(scope.coroutineContext + playerJob + Dispatchers.Main)
    private val mpv: MPVLib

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
    @Volatile
    private var surfaceAttached = false

    /** Retoma pendente (ms): aplicada no FileLoaded, além da opção start=
     *  do loadfile — a opção pode não existir em alguma build; o seek
     *  depois de carregar cobre esse caso. */
    @Volatile
    private var pendingSeekMs = 0L

    init {
        val created = runCatching { MPVLib.create(context.applicationContext) }.getOrNull()
            ?: throw MpvInitException("libmpv indisponível neste aparelho")
        mpv = created
        try {
            mpv.setOptionString("gpu-context", "android")
            mpv.setOptionString("hwdec", "mediacodec")
            mpv.setOptionString("user-agent", ApiClient.USER_AGENT)
            // O build do libmpv não traz CA bundle próprio (ver a doc do
            // midasvo: "tls-verify defaults to yes, and the build has no
            // CA bundle of its own") e o Android não tem um ficheiro de
            // bundle único para apontar em tls-ca-file — sem isto o
            // https do CDN falha na verificação. Só afeta o fetch do
            // vídeo; o Media3 continua a verificar TLS normalmente.
            mpv.setOptionString("tls-verify", "no")
            mpv.setOptionString("cache-secs", "30")
            mpv.init()
        } catch (e: Exception) {
            runCatching { mpv.destroy() }
            throw MpvInitException("Falha ao iniciar o mpv: ${e.message ?: "erro desconhecido"}")
        }
        observeEvents()
        startPolling()
    }

    private fun observeEvents() {
        playerScope.launch {
            runCatching { mpv.eventFlow() }.getOrNull()?.collect { event ->
                when (event) {
                    is MpvPlayerEvent.FileLoaded -> {
                        _isReady.value = true
                        refreshTracks()
                        val pending = pendingSeekMs
                        pendingSeekMs = 0L
                        if (pending > 0L) seekTo(pending / 1000.0)
                    }
                    is MpvPlayerEvent.PlaybackRestart -> {
                        _isReady.value = true
                        refreshTracks()
                    }
                    is MpvPlayerEvent.VideoReconfig -> refreshTracks()
                    is MpvPlayerEvent.EndFile -> {
                        when (event.reason) {
                            END_FILE_REASON_EOF -> {
                                _isPlaying.value = false
                                _endedCount.value += 1
                            }
                            END_FILE_REASON_ERROR -> {
                                _isPlaying.value = false
                                _error.value =
                                    "mpv: erro ao reproduzir (código ${event.error})"
                            }
                            // STOP/QUIT/REDIRECT: troca de ficheiro ou
                            // saída pedida — não é erro nem fim natural.
                            else -> Unit
                        }
                    }
                    is MpvPlayerEvent.Shutdown -> {
                        _error.value = "O motor mpv desligou."
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun startPolling() {
        playerScope.launch {
            while (isActive) {
                if (!released) {
                    runCatching {
                        val pos = mpv.getPropertyDouble("time-pos")
                        val dur = mpv.getPropertyDouble("duration")
                        val paused = mpv.getPropertyBoolean("pause") ?: false
                        if (pos != null) {
                            _positionMs.value = (pos * 1000).toLong().coerceAtLeast(0L)
                        }
                        if (dur != null) {
                            _durationMs.value = (dur * 1000).toLong().coerceAtLeast(0L)
                        }
                        _isPlaying.value = !paused && pos != null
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
        pendingSeekMs = startPositionMs
        runCatching {
            if (!referer.isNullOrBlank()) {
                mpv.setOptionString("http-header-fields", "Referer: $referer")
            }
            val args = if (startPositionMs > 0L) {
                arrayOf("loadfile", url, "replace", "start=${startPositionMs / 1000.0}")
            } else {
                arrayOf("loadfile", url, "replace")
            }
            mpv.command(args)
            mpv.setPropertyString("pause", "no")
        }.onFailure { e ->
            _error.value = "mpv: ${e.message ?: "falha ao carregar o vídeo"}"
        }
    }

    override fun pause() {
        if (released) return
        runCatching { mpv.setPropertyString("pause", "yes") }
    }

    override fun resume() {
        if (released) return
        runCatching { mpv.setPropertyString("pause", "no") }
    }

    override fun seekTo(seconds: Double) {
        if (released) return
        val target = seconds.coerceAtLeast(0.0)
        runCatching { mpv.command(arrayOf("seek", target.toString(), "absolute")) }
    }

    /** No mpv, a qualidade é a faixa de vídeo ativa (`vid`): o id da faixa
     *  do track-list, ou "auto" para o adaptativo (Auto). */
    override fun setQuality(trackId: String?) {
        if (released) return
        runCatching { mpv.setPropertyString("vid", trackId ?: "auto") }
    }

    override fun setVolume(volume: Float) {
        if (released) return
        val percent = (volume.coerceIn(0f, 1f) * 100.0)
        runCatching { mpv.setPropertyDouble("volume", percent) }
    }

    override fun attachSurface(surface: Surface) {
        if (released) return
        runCatching {
            // Como na doc do libmpv: vo/force-window depois de a
            // superfície existir, antes do primeiro loadfile.
            mpv.setOptionString("force-window", "yes")
            mpv.setOptionString("vo", "gpu")
            mpv.attachSurface(surface)
            surfaceAttached = true
        }.onFailure { e ->
            _error.value = "mpv: ${e.message ?: "falha ao ligar a superfície"}"
        }
    }

    override fun detachSurface() {
        if (!surfaceAttached) return
        surfaceAttached = false
        runCatching { mpv.detachSurface() }
    }

    override fun clearError() {
        _error.value = null
    }

    /**
     * Faixas de vídeo do track-list do mpv (cada variante HLS é uma faixa
     * com demux-h). Sem faixas (ou sem conseguir ler o nó), lista vazia —
     * o PlayerScreen usa as variantes da playlist como fallback.
     */
    override fun currentTracks(): List<MpvTrack> {
        if (released) return emptyList()
        val node = runCatching { mpv.getPropertyNode("track-list") }.getOrNull()
            ?: return emptyList()
        val items = (node as? MpvNode.ArrayValue)?.value ?: return emptyList()
        return items.mapNotNull { item ->
            val map = (item as? MpvNode.MapValue)?.value ?: return@mapNotNull null
            if ((map["type"] as? MpvNode.StringValue)?.value != "video") return@mapNotNull null
            val id = (map["id"] as? MpvNode.Int64Value)?.value ?: return@mapNotNull null
            val height = (map["demux-h"] as? MpvNode.Int64Value)?.value?.toInt()
                ?: return@mapNotNull null
            if (height <= 0) return@mapNotNull null
            MpvTrack(label = "${height}p", height = height, id = id.toString())
        }
            .distinctBy { it.height }
            .sortedByDescending { it.height }
    }

    private fun refreshTracks() {
        if (released) return
        _tracks.value = currentTracks()
    }

    override fun release() {
        if (released) return
        released = true
        playerJob.cancel()
        runCatching { detachSurface() }
        runCatching { mpv.destroy() }
    }

    companion object {
        // mpv_end_file_reason, pela ordem do enum (ver MpvEndFileReason).
        private const val END_FILE_REASON_EOF = 0
        private const val END_FILE_REASON_ERROR = 3
    }
}
