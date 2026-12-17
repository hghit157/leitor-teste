package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.multifontes.leitor.teste.ui.components.sourceLabel
import com.multifontes.leitor.teste.ui.viewmodel.LibraryFilter
import com.multifontes.leitor.teste.ui.viewmodel.LibraryViewModel
import com.multifontes.leitor.teste.ui.viewmodel.UpdateAllState

/**
 * Biblioteca (layout B): favoritos com estatísticas Lendo / Concluídos /
 * Não iniciados e contagem de Animes, abas Favoritos/Histórico, chips
 * Todas/Mangás/Animes e chips de género. O layout mostra "3 novos" e
 * "Cap. 52" nos cartões — omitidos: não há contagem de capítulos novos
 * na entidade de favorito. Os géneros vêm dos detalhes das obras
 * (a entidade não os guarda) e aparecem em ordem alfabética.
 * Botões para Estatísticas, Recentes e Ferramentas (mesclar/migrar);
 * modo agrupado mostra as categorias dinâmicas (tipo → fonte →
 * status → género) em secções expansíveis.
 */
@Composable
fun LibraryScreen(
    repository: LibraryRepository,
    onWorkClick: (String) -> Unit,
    onStatsClick: () -> Unit = {},
    onRecentsClick: () -> Unit = {},
    onToolsClick: () -> Unit = {},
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
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val showHistory by viewModel.showHistory.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val updatesByWork by viewModel.updatesByWork.collectAsStateWithLifecycle()

    var grouped by remember { mutableStateOf(false) }
    var expandedCategories by remember { mutableStateOf(setOf<String>()) }

    val visibleFavorites = favorites.filter { fav ->
        when (filter) {
            LibraryFilter.ALL -> true
            LibraryFilter.MANGA -> !fav.isAnime
            LibraryFilter.ANIME -> fav.isAnime
        } && (selectedGenre == null || genresByWork[fav.workKey]?.contains(selectedGenre) == true)
    }
    val visibleKeys = visibleFavorites.map { it.workKey }.toSet()
    val favoritesByKey = favorites.associateBy { it.workKey }
    // Categorias dinâmicas respeitam o filtro actual (tipo/género).
    val visibleCategories = categories.mapNotNull { category ->
        val keys = category.workKeys.filter { it in visibleKeys }
        if (keys.isEmpty()) null else category.name to keys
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
            LibraryToolButton(
                label = "Estatísticas",
                onClick = onStatsClick,
                modifier = Modifier.weight(1f),
            )
            LibraryToolButton(
                label = "Recentes",
                onClick = onRecentsClick,
                modifier = Modifier.weight(1f),
            )
            LibraryToolButton(
                label = "Ferramentas",
                onClick = onToolsClick,
                modifier = Modifier.weight(1f),
            )
        }

        // Atualizar tudo (1.5.0): verifica capítulos novos em todos os
        // favoritos e marca-os com o selo "N novos".
        val currentUpdateState = updateState
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        ) {
            OutlinedButton(
                onClick = { viewModel.checkAllUpdates() },
                enabled = currentUpdateState !is UpdateAllState.Checking,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Atualizar tudo", maxLines = 1)
            }
        }
        when (currentUpdateState) {
            is UpdateAllState.Checking -> {
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                    Text(
                        text = "A atualizar ${currentUpdateState.total} obras…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            is UpdateAllState.Done -> {
                val withNew = currentUpdateState.updates.count { it.newChapters > 0 }
                if (currentUpdateState.updates.isNotEmpty()) {
                    Text(
                        text = if (withNew > 0) {
                            "$withNew obras com capítulos novos"
                        } else {
                            "Nenhum capítulo novo."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    )
                }
            }
            is UpdateAllState.Error -> {
                Text(
                    text = "Falha ao atualizar: ${currentUpdateState.message}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
            }
            is UpdateAllState.Idle -> {}
        }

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
            if (genres.isNotEmpty()) {
                GenreChipsRow(
                    genres = genres,
                    selectedGenre = selectedGenre,
                    onGenreSelected = { viewModel.setGenre(it) },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
            }
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            ) {
                LibraryFilterChip(
                    label = if (grouped) "Ver em grelha" else "Agrupar por categoria",
                    selected = grouped,
                    onClick = { grouped = !grouped },
                )
            }
            if (grouped) {
                GroupedLibraryList(
                    categories = visibleCategories,
                    favoritesByKey = favoritesByKey,
                    progressByWork = progressByWork,
                    updatesByWork = updatesByWork,
                    expanded = expandedCategories,
                    onToggleCategory = { name ->
                        expandedCategories = if (name in expandedCategories) {
                            expandedCategories - name
                        } else {
                            expandedCategories + name
                        }
                    },
                    onWorkClick = onWorkClick,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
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
                                newChapters = updatesByWork[fav.workKey],
                                onClick = { onWorkClick(fav.workKey) },
                            )
                        }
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
    newChapters: Int? = null,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Column {
            Box {
                AsyncImage(
                    model = favorite.coverUrl,
                    contentDescription = favorite.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp),
                )
                val newCount = newChapters
                if (newCount != null && newCount > 0) {
                    Text(
                        text = "$newCount novos",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(8.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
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

@Composable
private fun LibraryToolButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
    ) {
        Text(text = label, maxLines = 1)
    }
}

@Composable
private fun GenreChipsRow(
    genres: List<String>,
    selectedGenre: String?,
    onGenreSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        FilterChip(
            selected = selectedGenre == null,
            onClick = { onGenreSelected(null) },
            label = { Text(text = "Todos os gêneros") },
        )
        genres.forEach { genre ->
            FilterChip(
                selected = selectedGenre == genre,
                onClick = { onGenreSelected(genre) },
                label = { Text(text = genre) },
            )
        }
    }
}

/**
 * Categorias dinâmicas em secções expansíveis. Cada categoria mostra
 * as obras em linhas compactas (capa + título + progresso).
 */
@Composable
private fun GroupedLibraryList(
    categories: List<Pair<String, List<String>>>,
    favoritesByKey: Map<String, FavoriteEntity>,
    progressByWork: Map<String, Float>,
    updatesByWork: Map<String, Int>,
    expanded: Set<String>,
    onToggleCategory: (String) -> Unit,
    onWorkClick: (String) -> Unit,
) {
    if (categories.isEmpty()) {
        EmptyState(message = "Nada neste filtro.")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        categories.forEach { (name, keys) ->
            item(key = "header:$name") {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleCategory(name) },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$name (${keys.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (name in expanded) "▾" else "▸",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (name in expanded) {
                listItems(keys, key = { "row:$name:$it" }) { workKey ->
                    val fav = favoritesByKey[workKey] ?: return@listItems
                    CategoryWorkRow(
                        favorite = fav,
                        progress = progressByWork[workKey],
                        newChapters = updatesByWork[workKey],
                        onClick = { onWorkClick(workKey) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryWorkRow(
    favorite: FavoriteEntity,
    progress: Float?,
    onClick: () -> Unit,
    newChapters: Int? = null,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = favorite.coverUrl,
                contentDescription = favorite.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(48.dp)
                    .height(64.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = favorite.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildList {
                    add(sourceLabel(com.multifontes.leitor.teste.model.SourceId.fromName(favorite.source)))
                    if (progress != null && progress > 0f) add(formatChapterNumber(progress))
                    val newCount = newChapters
                    if (newCount != null && newCount > 0) add("$newCount novos")
                }.joinToString(" · ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
