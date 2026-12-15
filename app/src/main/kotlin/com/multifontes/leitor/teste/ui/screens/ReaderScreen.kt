package com.multifontes.leitor.teste.ui.screens

import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.settings.SettingsStore
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.ui.settings.ReadingDirection
import com.multifontes.leitor.teste.ui.settings.ReadingLayout
import com.multifontes.leitor.teste.ui.settings.readingDirectionEnum
import com.multifontes.leitor.teste.ui.settings.readingLayoutEnum
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.formatChapterNumber
import com.multifontes.leitor.teste.ui.viewmodel.ReaderState
import com.multifontes.leitor.teste.ui.viewmodel.ReaderViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Leitor (layout A): páginas com zoom por toque duplo, modo vertical
 * contínuo ou paginado (dos Ajustes), direção de leitura, prev/next
 * capítulo dentro do leitor, progresso guardado no repositório e
 * número do capítulo sem ".0" (ex. "Cap. 457").
 *
 * As páginas usam [AsyncImage] simples (Coil 2), como no Otaku Life —
 * o ZoomableAsyncImage do Telephoto não renderizava as páginas nesta
 * configuração (área preta com spinner eterno, 1.3.4.1).
 * O pedido de cada página leva o `Referer` do site da fonte, caso o CDN
 * das imagens o exija. O zoom é o do Otaku Life: toque duplo alterna
 * 1x ↔ 2x (sem pinch, sem pan quando ampliado).
 */
@Composable
fun ReaderScreen(
    workKey: String,
    chapterId: String,
    repository: LibraryRepository,
    settingsStore: SettingsStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = viewModelFactory {
        initializer { ReaderViewModel(repository, settingsStore) }
    }
    val viewModel: ReaderViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    // Manter a tela ligada, se ativado nos Ajustes.
    val view = LocalView.current
    DisposableEffect(settings.keepScreenOn) {
        val window = (view.context as? android.app.Activity)?.window
        if (settings.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(workKey, chapterId) {
        viewModel.load(workKey, chapterId)
    }

    when (val currentState = state) {
        is ReaderState.Loading -> LoadingState(modifier = modifier)
        is ReaderState.Error -> ErrorState(
            message = "Não foi possível carregar o capítulo: ${currentState.message}",
            onRetry = { viewModel.load(workKey, chapterId) },
            modifier = modifier.padding(16.dp),
        )
        is ReaderState.Ready -> ReaderContent(
            workTitle = currentState.work.title,
            source = currentState.work.source,
            chapters = currentState.chapters,
            chapter = currentState.chapter,
            pages = currentState.pages,
            layout = settings.readingLayoutEnum,
            direction = settings.readingDirectionEnum,
            onChapterChange = { viewModel.openChapter(it) },
            onBack = onBack,
            modifier = modifier,
        )
    }
}

@Composable
private fun ReaderContent(
    workTitle: String,
    source: SourceId,
    chapters: List<Chapter>,
    chapter: Chapter,
    pages: List<String>,
    layout: ReadingLayout,
    direction: ReadingDirection,
    onChapterChange: (Chapter) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sorted = remember(chapters) { chapters.sortedBy { it.number } }
    val index = sorted.indexOfFirst { it.id == chapter.id }.coerceAtLeast(0)
    val prevChapter = sorted.getOrNull(index - 1)
    val nextChapter = sorted.getOrNull(index + 1)

    var showChapters by remember { mutableStateOf(false) }
    var pageIndex by remember(chapter.id) { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(chapter.id) {
        pageIndex = 0
        if (pages.isNotEmpty()) pagerState.scrollToPage(0)
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Topo: voltar, título, capítulo.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Voltar")
            }
            Text(
                text = workTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Text(
                text = formatChapterNumber(chapter.number),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Páginas.
        Box(modifier = Modifier.weight(1f)) {
            if (pages.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "Nenhuma página encontrada neste capítulo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (layout == ReadingLayout.PAGED) {
                PagedReader(
                    pages = pages,
                    source = source,
                    direction = direction,
                    pagerState = pagerState,
                    onPageChange = { pageIndex = it },
                )
            } else {
                VerticalReader(
                    pages = pages,
                    source = source,
                    onPageChange = { pageIndex = it },
                )
            }
        }

        // Barra inferior: lista de capítulos, progresso, prev/next.
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Capítulos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.clickable { showChapters = !showChapters },
                )
                IconButton(onClick = { showChapters = !showChapters }) {
                    Icon(
                        imageVector = if (showChapters) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (showChapters) "Esconder capítulos" else "Mostrar capítulos",
                    )
                }
            }
            if (showChapters) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                ) {
                    itemsIndexed(sorted.reversed()) { _, item ->
                        val selected = item.id == chapter.id
                        Text(
                            text = formatChapterNumber(item.number),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onChapterChange(item) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                        )
                    }
                }
            }
            if (pages.isNotEmpty()) {
                Text(
                    text = "Página ${pageIndex + 1} de ${pages.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (layout == ReadingLayout.PAGED) {
                    Slider(
                        value = pageIndex.toFloat(),
                        onValueChange = { value ->
                            pageIndex = value.toInt().coerceIn(0, pages.size - 1)
                            scope.launch { pagerState.scrollToPage(pageIndex) }
                        },
                        valueRange = 0f..(pages.size - 1).coerceAtLeast(1).toFloat(),
                        steps = (pages.size - 2).coerceAtLeast(0),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { (pageIndex + 1).toFloat() / pages.size },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { if (prevChapter != null) onChapterChange(prevChapter) },
                    enabled = prevChapter != null,
                ) {
                    Text(text = "← Anterior")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { if (nextChapter != null) onChapterChange(nextChapter) },
                    enabled = nextChapter != null,
                ) {
                    Text(
                        text = if (nextChapter != null) {
                            "Próximo: ${formatChapterNumber(nextChapter.number)}"
                        } else {
                            "Último capítulo"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalReader(
    pages: List<String>,
    source: SourceId,
    onPageChange: (Int) -> Unit,
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collectLatest { onPageChange(it) }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(pages) { index, url ->
            PageImage(
                pageUrl = url,
                pageNumber = index + 1,
                contentScale = ContentScale.FillWidth,
                referer = refererFor(source),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PagedReader(
    pages: List<String>,
    source: SourceId,
    direction: ReadingDirection,
    pagerState: androidx.compose.foundation.pager.PagerState,
    onPageChange: (Int) -> Unit,
) {
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collectLatest { onPageChange(it) }
    }
    HorizontalPager(
        state = pagerState,
        reverseLayout = direction == ReadingDirection.RTL,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        PageImage(
            pageUrl = pages[page],
            pageNumber = page + 1,
            contentScale = ContentScale.Fit,
            referer = refererFor(source),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * `Referer` enviado no pedido de cada página, por fonte — alguns CDNs
 * de imagens recusam o pedido sem ele. Bases iguais às das APIs
 * (MangaFlixApi.siteUrl / ManhastroApi.siteUrl). O leitor só abre
 * mangá/manhwa (AnimeFire nunca chega aqui), por isso null nessa fonte.
 */
private fun refererFor(source: SourceId): String? = when (source) {
    SourceId.MANGAFLIX -> "https://mangaflix.net/"
    SourceId.MANHASTRO -> "https://manhastro.net/"
    SourceId.ANIMEFIRE -> null
}

/**
 * Uma página do capítulo: [AsyncImage] simples (Coil 2) com o `Referer`
 * da fonte, placeholder escuro como no Otaku Life e zoom por toque
 * duplo (1x ↔ 2x, sem pinch). Se a imagem falhar, mostra o erro no
 * lugar da página — tocar tenta de novo — em vez de preto eterno.
 */
@Composable
private fun PageImage(
    pageUrl: String,
    pageNumber: Int,
    contentScale: ContentScale,
    referer: String?,
    modifier: Modifier = Modifier,
) {
    var zoomed by remember(pageUrl) { mutableStateOf(false) }
    var failed by remember(pageUrl) { mutableStateOf(false) }
    var retryKey by remember(pageUrl) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val request = remember(pageUrl, retryKey) {
        ImageRequest.Builder(context)
            .data(pageUrl)
            .apply { if (referer != null) addHeader("Referer", referer) }
            .build()
    }

    if (failed) {
        Box(
            modifier = modifier.clickable {
                failed = false
                retryKey++
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Não foi possível carregar a página — tocar para tentar de novo",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
    } else {
        AsyncImage(
            model = request,
            contentDescription = "Página $pageNumber",
            contentScale = contentScale,
            placeholder = ColorPainter(Color(0xFF1A1A1A)),
            error = ColorPainter(Color(0xFF1A1A1A)),
            onError = { failed = true },
            modifier = modifier
                .graphicsLayer {
                    val scale = if (zoomed) 2f else 1f
                    scaleX = scale
                    scaleY = scale
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { zoomed = !zoomed })
                },
        )
    }
}
