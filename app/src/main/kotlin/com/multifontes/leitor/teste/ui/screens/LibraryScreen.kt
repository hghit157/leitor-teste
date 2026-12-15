package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import com.multifontes.leitor.teste.db.FavoriteEntity
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.formatChapterNumber
import com.multifontes.leitor.teste.ui.viewmodel.LibraryFilter
import com.multifontes.leitor.teste.ui.viewmodel.LibraryViewModel

/**
 * Biblioteca (layout B): favoritos com estatísticas Lendo / Concluídos /
 * Não iniciados e contagem de Animes, abas Favoritos/Histórico, chips
 * Todas/Mangás/Animes e chips de género. O layout mostra "3 novos" e
 * "Cap. 52" nos cartões — omitidos: não há contagem de capítulos novos
 * na entidade de favorito. Os géneros vêm dos detalhes das obras
 * (a entidade não os guarda) e aparecem em ordem alfabética.
 */
@Composable
fun LibraryScreen(
    repository: LibraryRepository,
    onWorkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = viewModelFactory {
        initializer { LibraryViewModel(repository) }
    }
    val viewModel: LibraryViewModel = viewModel(factory = factory)
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val progressByWork by viewModel.progressByWork.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val genres by viewModel.allGenres.collectAsStateWithLifecycle()
    val genresByWork by viewModel.genresByWork.collectAsStateWithLifecycle()
    val showHistory by viewModel.showHistory.collectAsStateWithLifecycle()

    val visibleFavorites = favorites.filter { fav ->
        when (filter) {
            LibraryFilter.ALL -> true
            LibraryFilter.MANGA -> !fav.isAnime
            LibraryFilter.ANIME -> fav.isAnime
        } && (selectedGenre == null || genresByWork[fav.workKey]?.contains(selectedGenre) == true)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = "Biblioteca",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp),
        )
        Text(
            text = "${stats.total} obras",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 4.dp),
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        ) {
            LibraryFilterChip(
                label = "Todas (${stats.total})",
                selected = filter == LibraryFilter.ALL,
                onClick = { viewModel.setFilter(LibraryFilter.ALL) },
            )
            LibraryFilterChip(
                label = "Mangás",
                selected = filter == LibraryFilter.MANGA,
                onClick = { viewModel.setFilter(LibraryFilter.MANGA) },
            )
            LibraryFilterChip(
                label = "Animes (${stats.animeCount})",
                selected = filter == LibraryFilter.ANIME,
                onClick = { viewModel.setFilter(LibraryFilter.ANIME) },
            )
        }

        TabRow(
            selectedTabIndex = if (showHistory) 1 else 0,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Tab(
                selected = !showHistory,
                onClick = { viewModel.setShowHistory(false) },
                text = { Text(text = "Favoritos") },
            )
            Tab(
                selected = showHistory,
                onClick = { viewModel.setShowHistory(true) },
                text = { Text(text = "Histórico") },
            )
        }

        if (showHistory) {
            HistoryList(
                history = history,
                onWorkClick = onWorkClick,
            )
        } else {
            Text(
                text = "${stats.total} obras · ${stats.reading} lendo · " +
                    "${stats.completed} concluídos · ${stats.notStarted} não iniciados",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (genres.isNotEmpty()) {
                    item(span = { GridItemSpan(3) }) {
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = selectedGenre == null,
                                onClick = { viewModel.setGenre(null) },
                                label = { Text(text = "Todos os gêneros") },
                            )
                            genres.forEach { genre ->
                                FilterChip(
                                    selected = selectedGenre == genre,
                                    onClick = { viewModel.setGenre(genre) },
                                    label = { Text(text = genre) },
                                )
                            }
                        }
                    }
                }
                if (visibleFavorites.isEmpty()) {
                    item(span = { GridItemSpan(3) }) {
                        EmptyState(
                            message = if (favorites.isEmpty()) {
                                "A biblioteca está vazia. Favorite uma obra para vê-la aqui."
                            } else {
                                "Nada neste filtro."
                            },
                        )
                    }
                } else {
                    items(visibleFavorites, key = { it.workKey }) { fav ->
                        FavoriteCard(
                            favorite = fav,
                            progress = progressByWork[fav.workKey],
                            onClick = { onWorkClick(fav.workKey) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
private fun FavoriteCard(
    favorite: FavoriteEntity,
    progress: Float?,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Column {
            AsyncImage(
                model = favorite.coverUrl,
                contentDescription = favorite.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
            )
            Text(
                text = favorite.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
            if (progress != null && progress > 0f) {
                val fraction = if (favorite.totalChapters > 0) {
                    (progress / favorite.totalChapters).coerceIn(0f, 1f)
                } else {
                    null
                }
                Text(
                    text = formatChapterNumber(progress),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp, bottom = 4.dp),
                )
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun HistoryList(
    history: List<com.multifontes.leitor.teste.db.HistoryEntity>,
    onWorkClick: (String) -> Unit,
) {
    if (history.isEmpty()) {
        EmptyState(message = "Nenhum histórico ainda. Leia um capítulo para vê-lo aqui.")
        return
    }
    androidx.compose.foundation.lazy.LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        listItems(history, key = { it.workKey }) { entry ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onWorkClick(entry.workKey) },
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = formatChapterNumber(entry.chapterNumber),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (entry.chapterTitle.isNotBlank()) {
                            Text(
                                text = entry.chapterTitle,
                                style = MaterialTheme.typography.bodyMedium,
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
    }
}
