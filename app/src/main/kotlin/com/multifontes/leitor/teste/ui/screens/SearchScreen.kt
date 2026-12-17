package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.foundation.layout.FlowRow
import com.multifontes.leitor.teste.data.feed.SavedSearch
import com.multifontes.leitor.teste.data.feed.SavedSearchesStore
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.Work
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.components.WorkCard
import com.multifontes.leitor.teste.ui.viewmodel.ListState
import com.multifontes.leitor.teste.ui.viewmodel.SearchTab
import com.multifontes.leitor.teste.ui.viewmodel.SearchViewModel

/**
 * Buscar (layout C): campo de busca + abas Todas/Mangá/Anime; busca nas
 * fontes ativas (MangaFlix, Manhastro, AnimeFire + extensões ativadas,
 * via searchAllManga/searchAnime). Cada resultado mostra o selo da
 * fonte (WorkCard showSourceSeal) — extensões aparecem como "Extensão".
 * Sem texto, mostra os últimos lançamentos. O layout mostra estrelas de nota, "Cap. 52" e
 * fontes que não existem no app (Vegitoons, Manga Fire) — omitidos:
 * nenhuma fonte preenche Work.rating e só há 3 fontes embutidas.
 * Os chips de género vêm dos géneros reais dos resultados, em ordem
 * alfabética, e filtram a lista localmente.
 */
@Composable
fun SearchScreen(
    repository: LibraryRepository,
    onWorkClick: (Work) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val factory = viewModelFactory {
        initializer {
            SearchViewModel(repository, SavedSearchesStore(context.applicationContext))
        }
    }
    val viewModel: SearchViewModel = viewModel(factory = factory)
    val query by viewModel.query.collectAsStateWithLifecycle()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = "Buscar",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.setQuery(it) },
            placeholder = { Text(text = "Buscar...") },
            leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (query.isNotBlank()) {
            Row(modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = { viewModel.saveCurrentSearch() }) {
                    Text(text = "Guardar esta busca")
                }
            }
        }

        if (savedSearches.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                savedSearches.forEach { search ->
                    SavedSearchChip(
                        search = search,
                        onClick = { viewModel.runSavedSearch(search) },
                        onRemove = { viewModel.removeSavedSearch(search) },
                    )
                }
            }
        }

        // Abas Todas / Mangá / Anime.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 12.dp),
        ) {
            SearchTabChip(
                label = "Todas",
                selected = tab == SearchTab.ALL,
                onClick = { viewModel.setTab(SearchTab.ALL) },
            )
            SearchTabChip(
                label = "Mangá",
                selected = tab == SearchTab.MANGA,
                onClick = { viewModel.setTab(SearchTab.MANGA) },
            )
            SearchTabChip(
                label = "Anime",
                selected = tab == SearchTab.ANIME,
                onClick = { viewModel.setTab(SearchTab.ANIME) },
            )
        }

        val currentResults = results
        when (currentResults) {
            is ListState.Loading -> LoadingState()
            is ListState.Error -> ErrorState(
                message = "Não foi possível buscar: ${currentResults.message}",
                onRetry = { viewModel.retry() },
            )
            is ListState.Data -> {
                val genreFiltered = if (selectedGenre == null) {
                    currentResults.items
                } else {
                    currentResults.items.filter { it.genres.contains(selectedGenre) }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (genres.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            Column {
                                SectionTitle(text = "Gêneros")
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 8.dp),
                                ) {
                                    FilterChip(
                                        selected = selectedGenre == null,
                                        onClick = { viewModel.setGenre(null) },
                                        label = { Text(text = "Todos") },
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
                    }
                    item(span = { GridItemSpan(3) }) {
                        SectionTitle(
                            text = if (query.isBlank()) "Últimos lançamentos" else "Resultados",
                        )
                    }
                    if (genreFiltered.isEmpty()) {
                        item(span = { GridItemSpan(3) }) {
                            EmptyState(
                                message = if (query.isBlank()) {
                                    "Nenhum lançamento por aqui ainda."
                                } else {
                                    "Nada encontrado para \"$query\"."
                                },
                            )
                        }
                    } else {
                        items(genreFiltered, key = { LibraryRepository.workKey(it) }) { work ->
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

@Composable
private fun SearchTabChip(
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

/** Chip de busca guardada: tocar re-executa; o X remove-a. */
@Composable
private fun SavedSearchChip(
    search: SavedSearch,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    InputChip(
        selected = false,
        onClick = onClick,
        label = {
            Text(text = search.query + if (search.anime) " · Anime" else " · Mangá")
        },
        trailingIcon = {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remover busca guardada",
                )
            }
        },
    )
}
