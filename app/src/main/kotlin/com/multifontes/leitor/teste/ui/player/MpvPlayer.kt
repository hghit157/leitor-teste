// Player de anime — motor primário: libmpv (dev.jdtech.mpv:libmpv:0.5.1,
// wrapper Kotlin dev.jdtech.mpv.MPVLib, pacote mantido do fork).
//
// API do 0.5.1 — singleton ESTÁTICO, confirmada na fonte original
// (tag v0.5.1, MPVLib.java) e nas classes do AAR real:
//   MPVLib.create(context): Unit (cria o núcleo; carrega "mpv"+"player"),
//   init(), destroy(), attachSurface(Surface), detachSurface(),
//   command(Array<String>), setOptionString(name, value): Int,
//   getPropertyInt/Double/Boolean/String(name): T? (nullable),
//   setPropertyInt/Double/Boolean/String(name, value),
//   observeProperty(name, format), addObserver/removeObserver.
//   EventObserver: eventProperty(property) + 4 overloads com valor
//   (Long/Double/Boolean/String) + event(eventId: Int), com as
//   constantes MPV_EVENT_FILE_LOADED=8, MPV_EVENT_END_FILE=7,
//   MPV_EVENT_START_FILE=6, MPV_EVENT_PLAYBACK_RESTART=21,
//   MPV_EVENT_VIDEO_RECONFIG=17, MPV_EVENT_SHUTDOWN=1.
// NÃO existe aqui MpvNode, MpvPlayerEvent, eventFlow() nem
// getPropertyNode — isso é da linha 1.x (midasvo), que exige
// compileSdk 37 e por isso saiu no fix do build #22 (ver STATUS.md).
//
// Fim de ficheiro sem "reason": o 0.5.1 só entrega o id do evento
// (o event.cpp reencaminha MPV_EVENT_END_FILE sem payload). A
// distinção EOF/erro/paragem faz-se assim:
//   - "eof-reached" == true no END_FILE -> fim natural (endedCount++);
//   - senão, é erro ou o ficheiro antigo parado por um loadfile novo.
//     Cada play() incrementa loadSeq; o START_FILE do load atual
//     marca lastStartFileSeq = loadSeq. Se o END_FILE chegar ANTES
//     desse START_FILE, é o ficheiro antigo a parar — ignora-se.
//     Se chegar depois (mesma sequência), é o ficheiro atual que
//     falhou -> erro. Como rede de segurança, um watchdog de 15 s
//     após cada play() assinala erro se o FileLoaded nunca chegar
//     (ex. URL morta que nem START_FILE emite).
//
// Qualidade: sem getPropertyNode, o track-list lê-se por propriedades
// indexadas — track-list/count, track-list/N/type, /id, /demux-h
// (os mesmos nomes que o nó trazia na 1.4.0). setQuality continua a
// usar "vid" (id da faixa ou "auto"). Sem faixas, o PlayerScreen usa
// as variantes da playlist como fallback (troca de URL com retoma).
//
// Singleton: o MPVLib é global ao processo — só pode existir UM
// MpvPlayer de cada vez (mesmo uso do Findroid). O release() remove
// o observer e faz destroy(), por isso abrir o player outra vez
// recria o núcleo do zero. Não criar dois MpvPlayer em simultâneo.
//
// Se a criação/inicialização falhar (ex. biblioteca nativa indisponível),
// o construtor lança MpvInitException — o PlayerScreen apanha e usa o
// Media3Player. Nada aqui rebenta a tela.
package com.multifontes.leitor.teste.ui.player

import android.content.Context
import android.view.Surface
import com.multifontes.leitor.teste.data.api.ApiClient
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    /** Sequência de loads: cada play() incrementa loadSeq; o START_FILE
     *  do load atual marca lastStartFileSeq = loadSeq (ver onEndFile). */
    @Volatile
    private var loadSeq = 0L
    @Volatile
    private var lastStartFileSeq = 0L
    @Volatile
    private var pendingLoad = false

    private var watchdogJob: Job? = null

    /**
     * Observer do mpv (API 0.5.1: callbacks na thread de eventos do
     * mpv — as escritas em StateFlow e as chamadas MPVLib são
     * thread-safe, por isso trata-se aqui direto, sem salto de
     * dispatcher, para preservar a ordem dos eventos).
     */
    private val observer = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) = Unit
        override fun eventProperty(property: String, value: Long) = Unit
        override fun eventProperty(property: String, value: Double) = Unit
        override fun eventProperty(property: String, value: Boolean) = Unit
        override fun eventProperty(property: String, value: String) = Unit

        override fun event(eventId: Int) {
            if (released) return
            when (eventId) {
                MPVLib.MPV_EVENT_FILE_LOADED -> onFileLoaded()
                MPVLib.MPV_EVENT_PLAYBACK_RESTART -> {
                    _isReady.value = true
                    refreshTracks()
                }
                MPVLib.MPV_EVENT_VIDEO_RECONFIG -> refreshTracks()
                MPVLib.MPV_EVENT_START_FILE -> {
                    lastStartFileSeq = loadSeq
                }
                MPVLib.MPV_EVENT_END_FILE -> onEndFile()
                MPVLib.MPV_EVENT_SHUTDOWN -> {
                    _error.value = "O motor mpv desligou."
                }
                else -> Unit
            }
        }
    }

    init {
        // create() é estático e void (0.5.1) — e o static init da classe
        // carrega as .so; se a ABI não trouxer a biblioteca, cai aqui
        // UnsatisfiedLinkError (um Error, não Exception — apanhar
        // Throwable). O MpvInitException leva o PlayerScreen ao Media3.
        try {
            MPVLib.create(context.applicationContext)
        } catch (t: Throwable) {
            throw MpvInitException("libmpv indisponível neste aparelho")
        }
        try {
            MPVLib.setOptionString("gpu-context", "android")
            MPVLib.setOptionString("hwdec", "mediacodec")
            MPVLib.setOptionString("user-agent", ApiClient.USER_AGENT)
            // O build do libmpv não traz CA bundle próprio (ver a doc do
            // midasvo: "tls-verify defaults to yes, and the build has no
            // CA bundle of its own") e o Android não tem um ficheiro de
            // bundle único para apontar em tls-ca-file — sem isto o
            // https do CDN falha na verificação. Só afeta o fetch do
            // vídeo; o Media3 continua a verificar TLS normalmente.
            MPVLib.setOptionString("tls-verify", "no")
            MPVLib.setOptionString("cache-secs", "30")
            MPVLib.init()
        } catch (t: Throwable) {
            runCatching { MPVLib.destroy() }
            throw MpvInitException("Falha ao iniciar o mpv: ${t.message ?: "erro desconhecido"}")
        }
        MPVLib.addObserver(observer)
        startPolling()
    }

    private fun onFileLoaded() {
        if (released) return
        pendingLoad = false
        cancelWatchdog()
        _isReady.value = true
        refreshTracks()
        val pending = pendingSeekMs
        pendingSeekMs = 0L
        if (pending > 0L) seekTo(pending / 1000.0)
    }

    /**
     * Fim de ficheiro (0.5.1 não entrega o motivo — ver o cabeçalho):
     * "eof-reached" true = fim natural (avança o episódio);
     * senão, se o START_FILE do load atual ainda não chegou, é o
     * ficheiro antigo parado pelo loadfile novo — ignora-se; caso
     * contrário é o ficheiro atual que falhou — erro.
     */
    private fun onEndFile() {
        if (released) return
        val eof = runCatching { MPVLib.getPropertyBoolean("eof-reached") }.getOrNull() == true
        if (eof) {
            _isPlaying.value = false
            _endedCount.value += 1
            return
        }
        if (lastStartFileSeq != loadSeq) return
        _isPlaying.value = false
        _error.value = "mpv: erro ao reproduzir o vídeo"
    }

    /** Rede de segurança: se o FileLoaded não chegar a tempo do play(),
     *  assinala erro (o PlayerScreen troca para o Media3). Cancelado no
     *  FileLoaded e no release(); reiniciado em cada play(). */
    private fun restartWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = playerScope.launch {
            delay(WATCHDOG_TIMEOUT_MS)
            if (!released && pendingLoad && !_isReady.value && _error.value == null) {
                _error.value = "mpv: tempo esgotado ao carregar o vídeo"
            }
        }
    }

    private fun cancelWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun startPolling() {
        playerScope.launch {
            while (true) {
                if (!released) {
                    runCatching {
                        val pos: Double? = MPVLib.getPropertyDouble("time-pos")
                        val dur: Double? = MPVLib.getPropertyDouble("duration")
                        val paused: Boolean? = MPVLib.getPropertyBoolean("pause")
                        if (pos != null) {
                            _positionMs.value = (pos * 1000).toLong().coerceAtLeast(0L)
                        }
                        if (dur != null) {
                            _durationMs.value = (dur * 1000).toLong().coerceAtLeast(0L)
                        }
                        _isPlaying.value = (paused == false) && pos != null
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
        loadSeq += 1
        pendingLoad = true
        restartWatchdog()
        runCatching {
            if (!referer.isNullOrBlank()) {
                MPVLib.setOptionString("http-header-fields", "Referer: $referer")
            }
            val args = if (startPositionMs > 0L) {
                arrayOf("loadfile", url, "replace", "start=${startPositionMs / 1000.0}")
            } else {
                arrayOf("loadfile", url, "replace")
            }
            MPVLib.command(args)
            MPVLib.setPropertyString("pause", "no")
        }.onFailure { e ->
            _error.value = "mpv: ${e.message ?: "falha ao carregar o vídeo"}"
        }
    }

    override fun pause() {
        if (released) return
        runCatching { MPVLib.setPropertyString("pause", "yes") }
    }

    override fun resume() {
        if (released) return
        runCatching { MPVLib.setPropertyString("pause", "no") }
    }

    override fun seekTo(seconds: Double) {
        if (released) return
        val target = seconds.coerceAtLeast(0.0)
        runCatching { MPVLib.command(arrayOf("seek", target.toString(), "absolute")) }
    }

    /** No mpv, a qualidade é a faixa de vídeo ativa (`vid`): o id da faixa
     *  do track-list, ou "auto" para o adaptativo (Auto). */
    override fun setQuality(trackId: String?) {
        if (released) return
        runCatching { MPVLib.setPropertyString("vid", trackId ?: "auto") }
    }

    override fun setVolume(volume: Float) {
        if (released) return
        val percent = (volume.coerceIn(0f, 1f) * 100.0)
        runCatching { MPVLib.setPropertyDouble("volume", percent) }
    }

    override fun attachSurface(surface: Surface) {
        if (released) return
        runCatching {
            // Como na doc do libmpv: vo/force-window depois de a
            // superfície existir, antes do primeiro loadfile.
            MPVLib.setOptionString("force-window", "yes")
            MPVLib.setOptionString("vo", "gpu")
            MPVLib.attachSurface(surface)
            surfaceAttached = true
        }.onFailure { e ->
            _error.value = "mpv: ${e.message ?: "falha ao ligar a superfície"}"
        }
    }

    override fun detachSurface() {
        if (!surfaceAttached) return
        surfaceAttached = false
        runCatching { MPVLib.detachSurface() }
    }

    override fun clearError() {
        _error.value = null
    }

    /**
     * Faixas de vídeo do track-list do mpv, por propriedades indexadas
     * (track-list/count, /N/type, /N/id, /N/demux-h — os mesmos nomes
     * que o nó trazia na 1.4.0). Sem faixas (ou sem conseguir lê-las),
     * lista vazia — o PlayerScreen usa as variantes da playlist como
     * fallback.
     */
    override fun currentTracks(): List<MpvTrack> {
        if (released) return emptyList()
        val count = runCatching { MPVLib.getPropertyInt("track-list/count") }.getOrNull()
            ?: return emptyList()
        return (0 until count).mapNotNull { index ->
            val type: String? = runCatching {
                MPVLib.getPropertyString("track-list/$index/type")
            }.getOrNull()
            if (type != "video") return@mapNotNull null
            val id = runCatching {
                MPVLib.getPropertyInt("track-list/$index/id")
            }.getOrNull() ?: return@mapNotNull null
            val height = runCatching {
                MPVLib.getPropertyInt("track-list/$index/demux-h")
            }.getOrNull() ?: return@mapNotNull null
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
        cancelWatchdog()
        playerJob.cancel()
        runCatching { MPVLib.removeObserver(observer) }
        runCatching { detachSurface() }
        runCatching { MPVLib.destroy() }
    }

    companion object {
        /** Tempo máximo à espera do FileLoaded após um play() (ver o
         *  cabeçalho: rede de segurança contra URL morta). */
        private const val WATCHDOG_TIMEOUT_MS = 15_000L
    }
}
