// Player de anime do AnimeFire — libmpv como primário, Media3 (ExoPlayer)
// como reserva automática se o mpv falhar (na criação ou a tocar).
//
// Lições do Otaku Life 1.3.6/1.3.7 aplicadas aqui:
// - ao trocar de episódio/áudio, o stream antigo NÃO é posto a null antes
//   de resolver o novo: o motor fica montado em pausa, com um carregamento
//   por cima, até o novo stream estar pronto;
// - trocar de qualidade ou de áudio mantém o ponto do vídeo (a qualidade
//   usa as faixas do motor — sem recriar o player; só sem faixas é que
//   troca a URL da variante, com retoma no mesmo ponto);
// - o botão "Qualidade" está SEMPRE visível com stream AnimeFire (menu
//   Auto + qualidades; sem faixas nem variantes, mostra só "Auto");
// - erro visível com "Tentar de novo" — nunca falha em silêncio.
//
// O vídeo sai por UM SurfaceView partilhado pelos dois motores: o motor
// ativo liga-se à superfície; na troca mpv -> Media3 a superfície é a
// mesma, por isso o vídeo não pisca nem recria a view.
package com.multifontes.leitor.teste.ui.player

import android.app.Activity
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.multifontes.leitor.teste.data.aniskip.AniSkipApi
import com.multifontes.leitor.teste.data.aniskip.SkipTimes
import com.multifontes.leitor.teste.data.api.AnimeFireStream
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.Episode
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun PlayerScreen(
    work: Work,
    episode: Episode,
    episodes: List<Episode>,
    repository: LibraryRepository,
    onBack: () -> Unit,
    onEpisodeChange: (Episode) -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()

    // ---------- Estado ----------
    // true quando o áudio ativo é o dublado (false = legendado). Mantém-se
    // entre episódios — é preferência do utilizador, não do episódio.
    var audioDubbed by remember { mutableStateOf(false) }
    // Stream resolvido pelo repositório (null = ainda por resolver ou sem
    // stream). Preservado durante a resolução do novo (ver 1.3.6).
    var stream by remember { mutableStateOf<AnimeFireStream?>(null) }
    // URL que o motor está a tocar agora (mestra ou variante de qualidade).
    var currentStreamUrl by remember { mutableStateOf<String?>(null) }
    // true enquanto o resolveAnimeStream está a correr (primeira carga,
    // troca de episódio ou troca de idioma).
    var resolving by remember { mutableStateOf(false) }
    // Erro da última resolução falhada (null = sem erro de resolução).
    var resolveError by remember { mutableStateOf<String?>(null) }
    // Contador de tentativas: "Tentar de novo" relança a resolução.
    var resolveAttempt by remember { mutableStateOf(0) }
    // Altura de qualidade escolhida (null = Auto).
    var qualityHeight by remember { mutableStateOf<Int?>(null) }
    // Menu de qualidade aberto.
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    // Posição a retomar quando o novo stream arrancar (troca de idioma ou
    // de variante; 0 = recomeçar do zero). Consumida no efeito de resolução.
    var pendingResumeMs by remember { mutableStateOf(0L) }
    // Posição a retomar no motor de reserva quando o mpv falha a meio.
    // Consumida uma só vez no efeito do motor.
    var fallbackResumeMs by remember { mutableStateOf<Long?>(null) }
    // true quando o mpv já falhou (criação ou a tocar): o motor passa a
    // ser o Media3 e não volta atrás nesta tela.
    var mpvFailed by remember { mutableStateOf(false) }
    // Controlos visíveis (tocar no vídeo alterna; escondem sozinhos a
    // tocar, ao fim de 4s).
    var controlsVisible by remember { mutableStateOf(true) }
    // Arrastar da seek bar (enquanto arrasta, a sondagem não a move).
    var sliderDragging by remember { mutableStateOf(false) }
    var sliderPos by remember { mutableStateOf(0L) }
    // Mudo (ícone de volume da barra de controlos).
    var muted by remember { mutableStateOf(false) }
    // Tela cheia (só layout: esconde header, seletores e anterior/próximo).
    var fullscreen by remember { mutableStateOf(false) }
    // Superfície do SurfaceView partilhado (null até ser criada).
    var surface by remember { mutableStateOf<Surface?>(null) }
    // Contador de resoluções: só a mais recente pode aplicar o resultado.
    var resolveSeq by remember { mutableStateOf(0) }
    // Volume atual (0..1): gesto vertical do lado direito e botão de mudo.
    var volumeLevel by remember { mutableStateOf(1f) }
    // Brilho aplicado à janela (null = o do sistema). Gesto vertical
    // do lado esquerdo. Mantém-se na sessão do player.
    var brightnessLevel by remember { mutableStateOf<Float?>(null) }
    // Texto do indicador de gesto ("+10 s", "Volume 70%", "Brilho 60%",
    // "12:34"). Some sozinho ao fim de ~1,2 s.
    var gestureText by remember { mutableStateOf<String?>(null) }
    // Tempos AniSkip do episódio (null = sem MAL id / sem tempos
    // marcados). Sem id guardado nas obras, na prática é sempre null.
    var skipTimes by remember { mutableStateOf<SkipTimes?>(null) }
    // Tamanho da área do vídeo (decide o lado do gesto e o duplo toque).
    var videoSize by remember { mutableStateOf(IntSize.Zero) }
    // Estado do arrasto de gesto: o modo decide-se no primeiro
    // movimento (vertical = volume/brilho, horizontal = busca).
    var dragMode by remember { mutableStateOf(GestureDragMode.NONE) }
    var dragStartX by remember { mutableStateOf(0f) }
    var dragStartPositionMs by remember { mutableStateOf(0L) }
    var dragStartVolume by remember { mutableStateOf(1f) }
    var dragStartBrightness by remember { mutableStateOf(0.5f) }
    var dragDx by remember { mutableStateOf(0f) }
    var dragDy by remember { mutableStateOf(0f) }

    // Activity para o gesto de brilho (window.attributes.screenBrightness).
    val activity = context as? Activity

    // ---------- Motor (libmpv primário, Media3 de reserva) ----------
    // Criado uma vez; recriado só quando o mpv falha (mpvFailed). Se o
    // mpv nem arrancar, o Media3 é criado logo aqui.
    val engine: PlayerEngine? = remember(appContext, mpvFailed) {
        val mpv = if (!mpvFailed) {
            runCatching { MpvPlayer(appContext, scope) }.getOrNull()
        } else {
            null
        }
        mpv ?: runCatching { Media3Player(appContext, scope) }.getOrNull()
    }
    DisposableEffect(engine) {
        onDispose { engine?.release() }
    }

    // Fluxos do motor, com valores por omissão estáveis quando não há motor
    // (o remember(engine) mantém as chamadas de collectAsState estáveis).
    val positionMs by remember(engine) {
        engine?.positionMs ?: MutableStateFlow(0L)
    }.collectAsState()
    val durationMs by remember(engine) {
        engine?.durationMs ?: MutableStateFlow(0L)
    }.collectAsState()
    val isPlaying by remember(engine) {
        engine?.isPlaying ?: MutableStateFlow(false)
    }.collectAsState()
    val isReady by remember(engine) {
        engine?.isReady ?: MutableStateFlow(false)
    }.collectAsState()
    val engineError by remember(engine) {
        engine?.error ?: MutableStateFlow<String?>(null)
    }.collectAsState()
    val engineTracks by remember(engine) {
        engine?.tracks ?: MutableStateFlow(emptyList<MpvTrack>())
    }.collectAsState()
    val endedCount by remember(engine) {
        engine?.endedCount ?: MutableStateFlow(0)
    }.collectAsState()

    // Referência sempre atual do motor, para os callbacks da superfície
    // (criados uma só vez na factory do AndroidView) não ficarem com o
    // motor antigo depois da troca mpv -> Media3.
    val engineRef = remember { mutableStateOf<PlayerEngine?>(null) }
    LaunchedEffect(engine) {
        engineRef.value = engine
    }

    // Liga o motor à superfície partilhada quando um dos dois aparece ou
    // muda (primeira criação, rotação, troca mpv -> Media3).
    LaunchedEffect(engine, surface) {
        val activeSurface = surface
        val activeEngine = engine
        if (activeSurface != null && activeEngine != null) {
            runCatching { activeEngine.attachSurface(activeSurface) }
        }
    }

    // Falha do mpv a tocar: guarda o ponto e passa para o Media3. O
    // erro do Media3 já não tem reserva — aparece no estado de erro.
    LaunchedEffect(engineError) {
        val errorMessage = engineError
        if (errorMessage != null && engine is MpvPlayer && !mpvFailed) {
            fallbackResumeMs = positionMs
            mpvFailed = true
        }
    }

    // Retoma no motor de reserva depois da troca (consome fallbackResumeMs
    // uma só vez). Também corre na primeira criação, mas aí é no-op.
    LaunchedEffect(engine) {
        val resume = fallbackResumeMs
        val activeStream = stream
        if (resume != null && activeStream != null) {
            fallbackResumeMs = null
            engine?.play(activeStream.hlsUrl, resume, episode.pageUrl)
        }
    }

    // Fim natural do vídeo: avança para o próximo episódio, se existir.
    LaunchedEffect(endedCount) {
        if (endedCount > 0) {
            nextEpisode(episode, episodes)?.let { onEpisodeChange(it) }
        }
    }

    // Esconde os controlos sozinhos ao fim de 4s a tocar; em pausa ficam.
    LaunchedEffect(isPlaying, controlsVisible) {
        if (isPlaying && controlsVisible) {
            delay(4000)
            controlsVisible = false
        }
    }

    // Indicador de gesto some sozinho ~1,2 s depois do último gesto.
    LaunchedEffect(gestureText) {
        val text = gestureText
        if (text == null) return@LaunchedEffect
        delay(1200)
        gestureText = null
    }

    // AniSkip: tempos de abertura/encerramento do episódio. Sem MAL id
    // guardado nas obras o malId é null e a chamada devolve null sem
    // rede — o caminho principal continua o botão manual +85 s. Quando
    // houver id no futuro, os chips aparecem sozinhos (ver abaixo).
    LaunchedEffect(episode.id) {
        skipTimes = null
        skipTimes = runCatching {
            AniSkipApi.skipTimes(null, episode.number)
        }.getOrNull()
    }

    // Repõe os controlos e guarda o progresso quando o episódio muda.
    // O idioma mantém-se (preferência do utilizador); a qualidade volta a
    // Auto porque as variantes são da playlist do novo episódio.
    LaunchedEffect(episode.id) {
        qualityHeight = null
        controlsVisible = true
        sliderDragging = false
        muted = false
        fullscreen = false
        withContext(Dispatchers.IO) {
            runCatching {
                repository.updateProgress(LibraryRepository.workKey(work), episode.number)
            }
        }
    }

    // Resolução do stream (primeira carga, troca de episódio ou de idioma):
    // o motor antigo fica montado EM PAUSA com o URL antigo — nunca é
    // posto a null antes de o novo resolver — e um carregamento cobre a
    // área do vídeo. Só a resolução mais recente aplica (ver resolveSeq).
    LaunchedEffect(episode.id, audioDubbed, resolveAttempt) {
        val currentEpisode = episode
        resolveSeq += 1
        val seq = resolveSeq
        engine?.pause()
        resolving = true
        resolveError = null
        qualityHeight = null
        val resolved = runCatching {
            repository.resolveAnimeStream(currentEpisode, audioDubbed)
        }.getOrNull()
        if (seq != resolveSeq) return@LaunchedEffect
        resolving = false
        if (resolved == null || resolved.hlsUrl.isBlank()) {
            resolveError = "Não foi possível resolver o vídeo no AnimeFire."
            return@LaunchedEffect
        }
        stream = resolved
        currentStreamUrl = resolved.hlsUrl
        val resume = pendingResumeMs
        pendingResumeMs = 0L
        engine?.play(resolved.hlsUrl, resume, currentEpisode.pageUrl)
    }

    // ---------- Ações ----------
    // Troca de idioma (Legendado/Dublado): resolve o stream do outro áudio
    // e recomeça NO MESMO PONTO. A qualidade volta a Auto (as variantes
    // são da playlist-mestra do novo áudio).
    fun switchAudio(dubbed: Boolean) {
        if (dubbed == audioDubbed || resolving) return
        pendingResumeMs = positionMs
        audioDubbed = dubbed
    }

    // Troca de qualidade (menu Auto + qualidades): altura null = Auto.
    // Dois caminhos:
    //   1. Faixas do motor expostas (fonte da verdade): impõe a altura no
    //      motor — sem recriar o player, sem perder o ponto. Auto limpa
    //      o limite (adaptativo livre).
    //   2. Fallback (sem faixas): troca a URL para a variante da playlist
    //      com essa altura, mantendo o ponto do vídeo.
    fun switchQuality(height: Int?) {
        val activeEngine = engine ?: return
        val activeStream = stream ?: return
        if (height == qualityHeight) return
        val tracks = activeEngine.currentTracks()
        if (tracks.isNotEmpty()) {
            val trackId = if (height == null) {
                null
            } else {
                tracks.firstOrNull { it.height == height }?.id ?: return
            }
            activeEngine.clearError()
            activeEngine.setQuality(trackId)
            qualityHeight = height
            return
        }
        val url = if (height == null) {
            activeStream.hlsUrl
        } else {
            activeStream.variants.firstOrNull { parseQualityHeight(it.label) == height }
                ?.streamUrl ?: return
        }
        if (url == currentStreamUrl) {
            qualityHeight = height
            return
        }
        val resume = positionMs
        qualityHeight = height
        currentStreamUrl = url
        activeEngine.clearError()
        activeEngine.play(url, resume, episode.pageUrl)
    }

    // "Tentar de novo": sem stream (resolução falhou), relança a resolução;
    // com stream, volta a tocar a URL atual no mesmo ponto.
    fun retry() {
        engine?.clearError()
        val activeStream = stream
        if (resolveError != null || activeStream == null) {
            resolveError = null
            resolveAttempt += 1
        } else {
            engine?.play(activeStream.hlsUrl, positionMs, episode.pageUrl)
        }
    }

    // Avanço/recuo com clamp à duração.
    fun seekBy(deltaMs: Long) {
        val activeEngine = engine ?: return
        val end = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (positionMs + deltaMs).coerceIn(0L, end)
        activeEngine.seekTo(target / 1000.0)
        controlsVisible = true
    }

    BackHandler(enabled = fullscreen) {
        fullscreen = false
    }

    // ---------- Opções de qualidade do menu ----------
    // (altura, rótulo) — null = Auto. Fonte da verdade: as alturas das
    // faixas do motor; sem elas, as alturas das variantes da playlist.
    // O botão nunca some: sem faixas nem variantes, o menu mostra só "Auto".
    val qualityOptions: List<Pair<Int?, String>> = run {
        val heights = engineTracks.map { it.height }
            .filter { it > 0 }
            .distinct()
            .sortedDescending()
        if (heights.isNotEmpty()) {
            listOf(null to "Auto") + heights.map { it to "${it}p" }
        } else {
            val activeStream = stream
            if (activeStream == null) {
                listOf(null to "Auto")
            } else {
                listOf(null to "Auto") + activeStream.variants.mapNotNull { variant ->
                    parseQualityHeight(variant.label)?.let { it to variant.label }
                }.distinctBy { it.first }
            }
        }
    }
    val currentQualityLabel = qualityHeight?.let { "${it}p" } ?: "Auto"

    // Seletor de idioma: só quando a API traz os dois áudios.
    val audios = stream?.availableAudios.orEmpty()
    val showAudio = audios.any { it == "dublado" } && audios.any { it != "dublado" }

    // Estado de erro a mostrar: falha de resolução, falha do motor de
    // reserva, ou nenhum motor disponível. O erro do mpv não se mostra:
    // a troca para o Media3 é automática (ver o efeito do engineError).
    val visibleError: String? = when {
        engine == null -> "O player não pôde ser iniciado neste aparelho."
        resolveError != null -> resolveError
        engineError != null && engine !is MpvPlayer -> engineError
        else -> null
    }

    // Abertura: só dentro dela, quando a API devolve os tempos.
    val introStart = stream?.introStartSec
    val introEnd = stream?.introEndSec
    val inIntro = introStart != null && introEnd != null &&
        positionMs >= (introStart * 1000).toLong() &&
        positionMs < (introEnd * 1000).toLong()

    // AniSkip: abertura/encerramento enquanto a posição estiver dentro
    // do intervalo marcado (só existe com MAL id — hoje sempre null).
    val positionSec = positionMs / 1000.0
    val openingRange = skipTimes?.opening
    val endingRange = skipTimes?.ending
    val inOpening = openingRange != null && positionSec in openingRange
    val inEnding = endingRange != null && positionSec in endingRange

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Header: voltar + título do anime + "Episódio N". Escondido em
        // tela cheia.
        if (!fullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Voltar",
                        tint = Color.White,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = work.title,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Episódio ${formatChapterNumber(episode.number)}",
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Área do vídeo: SurfaceView partilhado pelos dois motores, com
        // controlos próprios em Compose por cima. Em tela cheia ocupa a
        // tela toda.
        Box(
            modifier = if (fullscreen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            },
        ) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                surface = holder.surface
                            }

                            override fun surfaceChanged(
                                holder: SurfaceHolder,
                                format: Int,
                                width: Int,
                                height: Int,
                            ) = Unit

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                engineRef.value?.detachSurface()
                                if (surface === holder.surface) surface = null
                            }
                        })
                    }
                },
                onRelease = {
                    engineRef.value?.detachSurface()
                    surface = null
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Gestos no vídeo (padrão Aniyomi):
            // - toque simples mostra/esconde os controlos;
            // - duplo toque à direita +10 s, à esquerda -10 s (o centro
            //   não faz nada — é onde está o botão de play/pausa);
            // - arrasto vertical: direita = volume, esquerda = brilho;
            // - arrasto horizontal = busca. Os botões e a seek bar por
            //   cima continuam a funcionar: o gesto só dispara fora deles
            //   (o filho consome o toque/arrasto na sua área).
            // Os callbacks usam engineRef e leituras de estado no momento
            // do gesto, por isso o motor trocado (mpv -> Media3) e a
            // posição atual estão sempre certos.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { videoSize = it }
                    .pointerInput(engineRef) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                val activeEngine = engineRef.value
                                    ?: return@detectTapGestures
                                val width = videoSize.width.toFloat()
                                if (width <= 0f) return@detectTapGestures
                                val end = durationMs.takeIf { it > 0L }
                                    ?: Long.MAX_VALUE
                                val deltaMs = when {
                                    offset.x < width * 0.4f -> -10_000L
                                    offset.x > width * 0.6f -> 10_000L
                                    else -> return@detectTapGestures
                                }
                                val target = (positionMs + deltaMs)
                                    .coerceIn(0L, end)
                                activeEngine.seekTo(target / 1000.0)
                                controlsVisible = true
                                gestureText = if (deltaMs > 0L) "+10 s" else "-10 s"
                            },
                        )
                    }
                    .pointerInput(engineRef) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                dragMode = GestureDragMode.NONE
                                dragDx = 0f
                                dragDy = 0f
                                dragStartX = offset.x
                                dragStartPositionMs = positionMs
                                dragStartVolume = volumeLevel
                                val currentBrightness = activity?.window
                                    ?.attributes?.screenBrightness ?: -1f
                                dragStartBrightness =
                                    if (currentBrightness < 0f) 0.5f
                                    else currentBrightness
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragDx += dragAmount.x
                                dragDy += dragAmount.y
                                if (dragMode == GestureDragMode.NONE) {
                                    // Decide o modo no primeiro movimento
                                    // além do limiar (24 px).
                                    if (abs(dragDx) < 24f && abs(dragDy) < 24f) {
                                        return@detectDragGestures
                                    }
                                    dragMode = if (abs(dragDy) > abs(dragDx)) {
                                        if (dragStartX < videoSize.width / 2f) {
                                            GestureDragMode.BRIGHTNESS
                                        } else {
                                            GestureDragMode.VOLUME
                                        }
                                    } else {
                                        GestureDragMode.SEEK
                                    }
                                    controlsVisible = true
                                }
                                when (dragMode) {
                                    GestureDragMode.VOLUME -> {
                                        val height = videoSize.height.toFloat()
                                            .coerceAtLeast(1f)
                                        val newVolume = (dragStartVolume - dragDy / height)
                                            .coerceIn(0f, 1f)
                                        volumeLevel = newVolume
                                        muted = newVolume == 0f
                                        engineRef.value?.setVolume(newVolume)
                                        gestureText =
                                            "Volume ${(newVolume * 100).toInt()}%"
                                    }
                                    GestureDragMode.BRIGHTNESS -> {
                                        val height = videoSize.height.toFloat()
                                            .coerceAtLeast(1f)
                                        val newBrightness =
                                            (dragStartBrightness - dragDy / height)
                                                .coerceIn(0.01f, 1f)
                                        brightnessLevel = newBrightness
                                        val windowActivity = activity
                                        if (windowActivity != null) {
                                            val attrs = windowActivity.window.attributes
                                            attrs.screenBrightness = newBrightness
                                            windowActivity.window.attributes = attrs
                                        }
                                        gestureText =
                                            "Brilho ${(newBrightness * 100).toInt()}%"
                                    }
                                    GestureDragMode.SEEK -> {
                                        val width = videoSize.width.toFloat()
                                            .coerceAtLeast(1f)
                                        val dur = durationMs
                                        if (dur <= 0L) return@detectDragGestures
                                        val target = (dragStartPositionMs +
                                            (dragDx / width * dur).toLong())
                                            .coerceIn(0L, dur)
                                        engineRef.value?.seekTo(target / 1000.0)
                                        gestureText = formatTime(target)
                                    }
                                    GestureDragMode.NONE -> Unit
                                }
                            },
                            onDragEnd = { dragMode = GestureDragMode.NONE },
                            onDragCancel = { dragMode = GestureDragMode.NONE },
                        )
                    },
            ) {
                // A carregar: spinner ao centro (depois de resolver, antes
                // de READY). Durante a resolução, o overlay próprio cobre.
                if (!resolving && !isReady && visibleError == null) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                // Play/pausa ao centro.
                if (controlsVisible && isReady && visibleError == null) {
                    IconButton(
                        onClick = {
                            val activeEngine = engine ?: return@IconButton
                            if (isPlaying) activeEngine.pause() else activeEngine.resume()
                        },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(72.dp),
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar" else "Tocar",
                            tint = Color.White,
                            modifier = Modifier.size(64.dp),
                        )
                    }
                }

                // Indicador do gesto (duplo toque / volume / brilho /
                // busca): some sozinho ao fim de ~1,2 s.
                val indicatorText = gestureText
                if (indicatorText != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 16.dp)
                            .background(
                                Color.Black.copy(alpha = 0.7f),
                                RoundedCornerShape(8.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = indicatorText,
                            color = Color.White,
                            fontSize = 14.sp,
                        )
                    }
                }

                // "Pular abertura": só dentro da abertura, quando a API
                // devolve os tempos. Fica visível mesmo com os controlos
                // escondidos — é o motivo de existir.
                if (inIntro && introEnd != null && visibleError == null) {
                    Button(
                        onClick = {
                            engine?.seekTo(introEnd.toDouble())
                            controlsVisible = true
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 76.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = null,
                        )
                        Text(
                            text = "Pular abertura",
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }

                // Chips AniSkip: só dentro do intervalo marcado (hoje
                // nunca — sem MAL id). À esquerda para não tapar o botão
                // de "Pular abertura" da API do AnimeFire. Ao tocar,
                // salta para o fim do intervalo.
                if (inOpening && openingRange != null && visibleError == null) {
                    Button(
                        onClick = {
                            engine?.seekTo(openingRange.endInclusive)
                            controlsVisible = true
                        },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 76.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = null,
                        )
                        Text(
                            text = "Pular abertura",
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                } else if (inEnding && endingRange != null && visibleError == null) {
                    Button(
                        onClick = {
                            engine?.seekTo(endingRange.endInclusive)
                            controlsVisible = true
                        },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 76.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = null,
                        )
                        Text(
                            text = "Pular encerramento",
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }

                // Barra de controlos inferior.
                if (controlsVisible && visibleError == null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { seekBy(-10_000L) }) {
                            Icon(
                                imageVector = Icons.Filled.Replay10,
                                contentDescription = "Voltar 10 segundos",
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = {
                                val activeEngine = engine ?: return@IconButton
                                if (isPlaying) activeEngine.pause() else activeEngine.resume()
                            },
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Tocar",
                                tint = Color.White,
                            )
                        }
                        IconButton(onClick = { seekBy(10_000L) }) {
                            Icon(
                                imageVector = Icons.Filled.Forward10,
                                contentDescription = "Avançar 10 segundos",
                                tint = Color.White,
                            )
                        }
                        // Pular abertura manual (+85 s): sempre visível,
                        // porque o AniSkip não tem MAL id para consultar
                        // (padrão do Aniyomi).
                        TextButton(
                            onClick = { seekBy(85_000L) },
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) {
                            Text(
                                text = "+85 s",
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                        }
                        IconButton(
                            onClick = {
                                val nextMuted = !muted
                                muted = nextMuted
                                volumeLevel = if (nextMuted) 0f else 1f
                                engine?.setVolume(volumeLevel)
                            },
                        ) {
                            Icon(
                                imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                contentDescription = if (muted) "Ativar som" else "Silenciar",
                                tint = Color.White,
                            )
                        }
                        Slider(
                            value = (if (sliderDragging) sliderPos else positionMs)
                                .toFloat()
                                .coerceIn(0f, durationMs.coerceAtLeast(1L).toFloat()),
                            onValueChange = {
                                sliderDragging = true
                                sliderPos = it.toLong()
                            },
                            onValueChangeFinished = {
                                engine?.seekTo(sliderPos / 1000.0)
                                sliderDragging = false
                            },
                            valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${formatTime(positionMs)} / ${formatTime(durationMs)}",
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                        IconButton(onClick = { fullscreen = !fullscreen }) {
                            Icon(
                                imageVector = if (fullscreen) {
                                    Icons.Filled.FullscreenExit
                                } else {
                                    Icons.Filled.Fullscreen
                                },
                                contentDescription = if (fullscreen) {
                                    "Sair da tela cheia"
                                } else {
                                    "Tela cheia"
                                },
                                tint = Color.White,
                            )
                        }
                    }
                }
            }

            // A resolver: cobre TUDO na área do vídeo — motor antigo em
            // pausa e controlos — enquanto o novo stream resolve (primeira
            // carga, troca de episódio ou de idioma).
            if (resolving) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = Color.White)
                    Text(
                        text = "A resolver o vídeo no AnimeFire…",
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }

            // Estado de erro: cobre a área do vídeo com a mensagem real e
            // "Tentar de novo". Nunca falha em silêncio.
            if (!resolving && visibleError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "Não foi possível carregar o vídeo.",
                        color = Color.White,
                    )
                    Text(
                        text = visibleError,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Button(
                        onClick = { retry() },
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        Text(text = "Tentar de novo")
                    }
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text(text = "Voltar")
                    }
                }
            }
        }

        // Seletores (só com stream AnimeFire, fora da tela cheia): idioma
        // (Legendado/Dublado, só quando a API traz os dois áudios) e
        // qualidade (SEMPRE com stream — Auto + qualidades).
        if (!fullscreen && stream != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showAudio) {
                    // Idioma ativo em destaque (botão cheio); o outro é
                    // contorno. Trocar recomeça no mesmo ponto.
                    if (!audioDubbed) {
                        Button(onClick = { /* já ativo */ }) {
                            Text(text = "Legendado")
                        }
                        OutlinedButton(onClick = { switchAudio(true) }) {
                            Text(text = "Dublado")
                        }
                    } else {
                        OutlinedButton(onClick = { switchAudio(false) }) {
                            Text(text = "Legendado")
                        }
                        Button(onClick = { /* já ativo */ }) {
                            Text(text = "Dublado")
                        }
                    }
                }
                Box {
                    OutlinedButton(onClick = { qualityMenuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                        )
                        Text(
                            text = "Qualidade: $currentQualityLabel",
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = qualityMenuExpanded,
                        onDismissRequest = { qualityMenuExpanded = false },
                    ) {
                        qualityOptions.forEach { (height, label) ->
                            DropdownMenuItem(
                                text = { Text(text = label) },
                                onClick = {
                                    qualityMenuExpanded = false
                                    switchQuality(height)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Anterior / próximo episódio, por número. Escondido em tela cheia.
        if (!fullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val prev = previousEpisode(episode, episodes)
                val next = nextEpisode(episode, episodes)
                IconButton(
                    onClick = { prev?.let { onEpisodeChange(it) } },
                    enabled = prev != null,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChevronLeft,
                        contentDescription = "Episódio anterior",
                        tint = Color.White,
                    )
                }
                Text(
                    text = "Episódio ${formatChapterNumber(episode.number)}",
                    color = Color.White,
                )
                IconButton(
                    onClick = { next?.let { onEpisodeChange(it) } },
                    enabled = next != null,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "Próximo episódio",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

/** Episódio anterior na lista (por número), se existir. */
private fun previousEpisode(current: Episode, episodes: List<Episode>): Episode? =
    episodes.sortedBy { it.number }.lastOrNull { it.number < current.number }

/** Próximo episódio na lista (por número), se existir. */
private fun nextEpisode(current: Episode, episodes: List<Episode>): Episode? =
    episodes.sortedBy { it.number }.firstOrNull { it.number > current.number }

/** "52.0" → "52"; "52.5" fica "52.5" (mesma regra das outras telas). */
private fun formatChapterNumber(number: Float): String =
    if (number == number.toInt().toFloat()) number.toInt().toString() else number.toString()

/**
 * Altura em p de um rótulo de variante ("720p (H.264)" -> 720;
 * "Auto" -> null). Usado para mapear as variantes da playlist para as
 * opções do menu de qualidade e para a escolha no fallback.
 */
private fun parseQualityHeight(label: String): Int? =
    Regex("""(\d+)p""").find(label)?.groupValues?.get(1)?.toIntOrNull()

/**
 * "754000" -> "12:34"; com horas, "1:02:03". Tempos dos controlos
 * próprios.
 */
private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/**
 * Modo do arrasto de gesto no player. Decide-se no primeiro movimento
 * além do limiar (24 px): vertical = volume (direita) ou brilho
 * (esquerda), horizontal = busca.
 */
private enum class GestureDragMode { NONE, VOLUME, BRIGHTNESS, SEEK }
