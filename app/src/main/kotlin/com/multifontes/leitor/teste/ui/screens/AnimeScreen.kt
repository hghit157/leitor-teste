package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.Work
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.components.WorkCard
import com.multifontes.leitor.teste.ui.viewmodel.AnimeViewModel
import com.multifontes.leitor.teste.ui.viewmodel.ListState

/**
 * Anime (layout C): destaque do primeiro anime em alta, "Meus animes"
 * (favoritos de anime com progresso), "Em alta" e "Atualizados hoje"
 * do AnimeFire, com selo da fonte nos cartões. O layout mostra
 * "Próximo: EP 2 · Lança sábado", abas Assistindo/Concluídos/Quero ver
 * e "SÁB 3 lançamentos" — omitidos: a API não dá data de lançamento
 * nem estado de acompanhamento. Erros visíveis com retry.
 */
@Composable
fun AnimeScreen(
    repository: LibraryRepository,
    onWorkClick: (Work) -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = viewModelFactory {
        initializer { AnimeViewModel(repository) }
    }
    val viewModel: AnimeViewModel = viewModel(factory = factory)
    val popular by viewModel.popular.collectAsStateWithLifecycle()
    val latest by viewModel.latest.collectAsStateWithLifecycle()
    val animeFavorites by viewModel.animeFavorites.collectAsStateWithLifecycle()
    val progressByWork by viewModel.progressByWork.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Text(
                text = "Animes",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Destaque: primeiro anime em alta.
        when (val currentPopular = popular) {
            is ListState.Loading -> item { LoadingState() }
            is ListState.Error -> item {
                ErrorState(
                    message = "Não foi possível carregar os animes: ${currentPopular.message}",
                    onRetry = { viewModel.loadPopular() },
                )
            }
            is ListState.Data -> {
                val hero = currentPopular.items.firstOrNull()
                if (hero != null) {
                    item {
                        AnimeHeroCard(
                            work = hero,
                            onClick = { onWorkClick(hero) },
                        )
                    }
                }
            }
        }

        // Meus animes (favoritos de anime).
        if (animeFavorites.isNotEmpty()) {
            item { SectionTitle(text = "Meus animes") }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(animeFavorites, key = { it.workKey }) { fav ->
                        val work = Work(
                            id = fav.workKey.substringAfter(':'),
                            source = com.multifontes.leitor.teste.model.SourceId.ANIMEFIRE,
                            title = fav.title,
                            coverUrl = fav.coverUrl,
                            description = "",
                            genres = emptyList(),
                            status = "",
                            detailUrl = "",
                            extraInfo = "",
                            totalChapters = fav.totalChapters,
                        )
                        val last = progressByWork[fav.workKey] ?: 0f
                        val fraction = if (fav.totalChapters > 0 && last > 0f) {
                            (last / fav.totalChapters).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        WorkCard(
                            work = work,
                            onClick = { onWorkClick(work) },
                            showSourceSeal = true,
                            progress = fraction,
                        )
                    }
                }
            }
        }

        // Em alta.
        item { SectionTitle(text = "Em alta") }
        when (val currentPopular = popular) {
            is ListState.Loading -> item { LoadingState() }
            is ListState.Error -> item {
                ErrorState(
                    message = "Não foi possível carregar os populares: ${currentPopular.message}",
                    onRetry = { viewModel.loadPopular() },
                )
            }
            is ListState.Data -> {
                if (currentPopular.items.isEmpty()) {
                    item { Text(text = "Nada por aqui ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(currentPopular.items, key = { LibraryRepository.workKey(it) }) { work ->
                                WorkCard(
                                    work = work,
                                    onClick = { onWorkClick(work) },
                                    showSourceSeal = true,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Atualizados hoje.
        item { SectionTitle(text = "Atualizados hoje") }
        when (val currentLatest = latest) {
            is ListState.Loading -> item { LoadingState() }
            is ListState.Error -> item {
                ErrorState(
                    message = "Não foi possível carregar as atualizações: ${currentLatest.message}",
                    onRetry = { viewModel.loadLatest() },
                )
            }
            is ListState.Data -> {
                if (currentLatest.items.isEmpty()) {
                    item { Text(text = "Nada atualizado hoje.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(currentLatest.items, key = { LibraryRepository.workKey(it) }) { work ->
                                WorkCard(
                                    work = work,
                                    onClick = { onWorkClick(work) },
                                    showSourceSeal = true,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeHeroCard(
    work: Work,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column {
            Box {
                AsyncImage(
                    model = work.coverUrl,
                    contentDescription = work.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                )
                androidx.compose.material3.Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                ) {
                    IconButton(onClick = onClick) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Assistir",
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
            Text(
                text = work.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
