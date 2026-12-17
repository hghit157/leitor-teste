package com.multifontes.leitor.teste.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.multifontes.leitor.teste.data.download.DownloadManager
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.shortcuts.updateContinueShortcut
import com.multifontes.leitor.teste.data.tracker.TrackerStore
import com.multifontes.leitor.teste.db.DatabaseProvider
import com.multifontes.leitor.teste.ui.theme.accentOnColor
import com.multifontes.leitor.teste.ui.theme.rememberCoverAccent
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.Episode
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.formatChapterNumberShort
import com.multifontes.leitor.teste.ui.viewmodel.DetailsState
import com.multifontes.leitor.teste.ui.viewmodel.DetailsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Detalhes (layout C): capa, título, géneros, descrição, lista de
 * capítulos/episódios, favorito, "Continuar" (próximo não lido) e
 * "Notificar" (toggle local — não há backend de notificações).
 * O layout mostra estrelas de nota, contagem de avaliações, "Baixar" e
 * "Sugestões" — omitidos: nenhuma fonte preenche Work.rating, a onda
 * de downloads ainda não existe e não há API de sugestões.
 * Se o repositório lançar "Conteúdo adulto bloqueado", mostra o ecrã
 * de bloqueado.
 */
@Composable
fun DetailsScreen(
    workKey: String,
    repository: LibraryRepository,
    onBack: () -> Unit,
    onChapterClick: (String, Chapter) -> Unit,
    onEpisodeClick: (String, Episode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    // TrackerStore e DownloadManager nascem protegidos (padrão da 1.4.2):
    // se o backend ainda não existir, os Detalhes abrem na mesma e as
    // secções de Tracker/download mostram "indisponível".
    val trackerStore = remember(appContext) {
        runCatching { TrackerStore(appContext) }.getOrNull()
    }
    val downloadManager = remember(appContext) {
        runCatching {
            // O repository é obrigatório para o enqueueNextChapter
            // resolver as páginas do próximo capítulo — sem ele o
            // botão devolvia sempre false.
            DownloadManager(appContext, DatabaseProvider.get(appContext).libraryDao(), repository)
        }.getOrNull()
    }
    val factory = viewModelFactory {
        initializer { DetailsViewModel(repository, trackerStore, downloadManager) }
    }
    val viewModel: DetailsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val notifyEnabled by viewModel.notifyEnabled.collectAsStateWithLifecycle()
    val malId by viewModel.malId.collectAsStateWithLifecycle()
    val anilistId by viewModel.anilistId.collectAsStateWithLifecycle()
    val malUrl by viewModel.malUrl.collectAsStateWithLifecycle()
    val anilistUrl by viewModel.anilistUrl.collectAsStateWithLifecycle()
    val downloadMessage by viewModel.downloadMessage.collectAsStateWithLifecycle()

    LaunchedEffect(workKey) {
        viewModel.load(workKey)
    }

    when (val currentState = state) {
        is DetailsState.Loading -> LoadingState(modifier = modifier)
        is DetailsState.Error -> ErrorState(
            message = "Não foi possível carregar os detalhes: ${currentState.message}",
            onRetry = { viewModel.load(workKey) },
            modifier = modifier.padding(16.dp),
        )
        is DetailsState.Blocked -> BlockedContent(modifier = modifier, onBack = onBack)
        is DetailsState.Manga -> {
            // Tocar num capítulo (ou "Continuar") actualiza o atalho
            // "Continuar lendo" com o id do capítulo, antes de abrir o leitor.
            val openChapter: (Chapter) -> Unit = { chapter ->
                updateContinueShortcut(context, workKey, currentState.work.title, chapter.id)
                onChapterClick(workKey, chapter)
            }
            DetailsContent(
                title = currentState.work.title,
                coverUrl = currentState.work.coverUrl,
                genres = currentState.work.genres,
                description = currentState.work.description,
                status = currentState.work.status,
                totalLabel = "${currentState.chapters.size} capítulos",
                isFavorite = isFavorite,
                notifyEnabled = notifyEnabled,
                continueLabel = "Continuar lendo",
                onToggleFavorite = { viewModel.toggleFavorite() },
                onToggleNotify = { viewModel.toggleNotify() },
                onShare = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, currentState.work.detailUrl)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Compartilhar"))
                },
                onContinue = {
                    val next = viewModel.nextUnreadChapter()
                    if (next != null) openChapter(next)
                },
                onBack = onBack,
                modifier = modifier,
                malId = malId,
                anilistId = anilistId,
                onMalIdChange = { viewModel.setMalId(it) },
                onAnilistIdChange = { viewModel.setAnilistId(it) },
                malUrl = malUrl,
                anilistUrl = anilistUrl,
                onDownloadNext = { viewModel.downloadNextChapter() },
                downloadMessage = downloadMessage,
                listContent = {
                    if (currentState.chapters.isEmpty()) {
                        item { EmptyState(message = "Nenhum capítulo encontrado.") }
                    } else {
                        items(currentState.chapters, key = { it.id }) { chapter ->
                            ChapterRow(
                                chapter = chapter,
                                onClick = { openChapter(chapter) },
                            )
                        }
                    }
                },
            )
        }
        is DetailsState.Anime -> DetailsContent(
            title = currentState.work.title,
            coverUrl = currentState.work.coverUrl,
            genres = currentState.work.genres,
            description = currentState.work.description,
            status = currentState.work.status,
            totalLabel = "${currentState.episodes.size} episódios",
            isFavorite = isFavorite,
            notifyEnabled = notifyEnabled,
            continueLabel = "Continuar assistindo",
            onToggleFavorite = { viewModel.toggleFavorite() },
            onToggleNotify = { viewModel.toggleNotify() },
            onShare = {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, currentState.work.detailUrl)
                }
                context.startActivity(Intent.createChooser(sendIntent, "Compartilhar"))
            },
            onContinue = {
                val next = viewModel.nextUnreadEpisode()
                if (next != null) onEpisodeClick(workKey, next)
            },
            onBack = onBack,
            modifier = modifier,
            malId = malId,
            anilistId = anilistId,
            onMalIdChange = { viewModel.setMalId(it) },
            onAnilistIdChange = { viewModel.setAnilistId(it) },
            malUrl = malUrl,
            anilistUrl = anilistUrl,
            listContent = {
                if (currentState.episodes.isEmpty()) {
                    item { EmptyState(message = "Nenhum episódio encontrado.") }
                } else {
                    items(currentState.episodes, key = { it.id }) { episode ->
                        EpisodeRow(
                            episode = episode,
                            onClick = { onEpisodeClick(workKey, episode) },
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun BlockedContent(
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Conteúdo bloqueado",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Esta obra foi bloqueada por ser conteúdo adulto. " +
                "O app não mostra conteúdo +18.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onBack) {
            Text(text = "Voltar")
        }
    }
}

@Composable
private fun DetailsContent(
    title: String,
    coverUrl: String?,
    genres: List<String>,
    description: String,
    status: String,
    totalLabel: String,
    isFavorite: Boolean,
    notifyEnabled: Boolean,
    continueLabel: String,
    onToggleFavorite: () -> Unit,
    onToggleNotify: () -> Unit,
    onShare: () -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    malId: String = "",
    anilistId: String = "",
    onMalIdChange: (String) -> Unit = {},
    onAnilistIdChange: (String) -> Unit = {},
    malUrl: String? = null,
    anilistUrl: String? = null,
    onDownloadNext: (() -> Unit)? = null,
    downloadMessage: String? = null,
    listContent: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    // Cor de destaque extraída da capa (cai para o primary do tema
    // enquanto carrega ou quando não há capa).
    val accent = rememberCoverAccent(coverUrl, MaterialTheme.colorScheme.primary)
    val onAccent = accentOnColor(accent)
    val context = LocalContext.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        item {
            Box {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                )
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Voltar",
                        tint = Color.White,
                    )
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remover dos favoritos" else "Favoritar",
                        tint = if (isFavorite) accent else Color.White,
                    )
                }
            }
        }
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(4.dp))
                val subtitle = buildList {
                    if (genres.isNotEmpty()) add(genres.joinToString(" · "))
                    add(totalLabel)
                    if (status.isNotBlank()) add(status)
                }.joinToString(" · ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (genres.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        genres.take(5).forEach { genre ->
                            SuggestionChip(
                                onClick = {},
                                label = { Text(text = genre) },
                            )
                        }
                    }
                }
                if (description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onContinue,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = continueLabel)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(imageVector = Icons.Default.Share, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Compartilhar")
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = onToggleNotify,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (notifyEnabled) Icons.Default.Notifications else Icons.Default.NotificationsNone,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Notificar")
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                // Tracker simples (1.5.0): só IDs, sem login.
                Text(
                    text = "Tracker",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = malId,
                    onValueChange = onMalIdChange,
                    label = { Text(text = "ID do MyAnimeList") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = anilistId,
                    onValueChange = onAnilistIdChange,
                    label = { Text(text = "ID do AniList") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            val url = malUrl ?: return@OutlinedButton
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url)),
                            )
                        },
                        enabled = malUrl != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "Abrir no MAL")
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            val url = anilistUrl ?: return@OutlinedButton
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url)),
                            )
                        },
                        enabled = anilistUrl != null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "Abrir no AniList")
                    }
                }
                // Baixar próximo capítulo (1.5.0): só mangá — o Anime
                // não passa onDownloadNext e não mostra o botão.
                if (onDownloadNext != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    androidx.compose.material3.OutlinedButton(
                        onClick = onDownloadNext,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "Baixar próximo capítulo")
                    }
                    val message = downloadMessage
                    if (message != null) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = if (totalLabel.contains("episódio")) "Episódios" else "Capítulos",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        listContent()
    }
}

private fun formatDate(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("dd MMM yyyy", Locale("pt", "BR")).format(Date(millis))
}

@Composable
private fun ChapterRow(
    chapter: Chapter,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Capítulo ${formatChapterNumberShort(chapter.number)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val date = formatDate(chapter.dateMillis)
                val name = chapter.name.takeIf { it.isNotBlank() }
                val sub = listOfNotNull(name, date.takeIf { it.isNotEmpty() })
                    .joinToString(" · ")
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Episódio ${formatChapterNumberShort(episode.number)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val date = formatDate(episode.dateMillis)
                val name = episode.name.takeIf { it.isNotBlank() }
                val sub = listOfNotNull(name, date.takeIf { it.isNotEmpty() })
                    .joinToString(" · ")
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
