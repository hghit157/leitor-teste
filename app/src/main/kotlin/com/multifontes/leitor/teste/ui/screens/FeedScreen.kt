package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.multifontes.leitor.teste.data.feed.FeedData
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.components.WorkCard
import com.multifontes.leitor.teste.ui.components.sourceLabel
import com.multifontes.leitor.teste.ui.viewmodel.FeedState
import com.multifontes.leitor.teste.ui.viewmodel.FeedViewModel

/**
 * Feed de lançamentos (função 8): últimos lançamentos das 3 fontes em
 * blocos por fonte, recomendações a partir dos favoritos e erro por
 * fonte quando uma chamada falha (as outras continuam).
 */
@Composable
fun FeedScreen(
    repository: LibraryRepository,
    onWorkClick: (Work) -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = viewModelFactory {
        initializer { FeedViewModel(repository) }
    }
    val viewModel: FeedViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = "Feed",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp),
        )
        when (val currentState = state) {
            is FeedState.Loading -> LoadingState()
            is FeedState.Error -> ErrorState(
                message = "Não foi possível carregar o feed: ${currentState.message}",
                onRetry = { viewModel.load() },
                modifier = Modifier.padding(16.dp),
            )
            is FeedState.Data -> FeedContent(
                feed = currentState.feed,
                recommendations = currentState.recommendations,
                onWorkClick = onWorkClick,
            )
        }
    }
}

@Composable
private fun FeedContent(
    feed: FeedData,
    recommendations: List<Work>,
    onWorkClick: (Work) -> Unit,
) {
    val bySource = feed.items.groupBy { it.source }
    val sourceOrder = listOf(SourceId.MANGAFLIX, SourceId.MANHASTRO, SourceId.ANIMEFIRE)
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (feed.errors.isNotEmpty()) {
            item(span = { GridItemSpan(3) }) {
                FeedErrorsCard(errors = feed.errors)
            }
        }
        if (recommendations.isNotEmpty()) {
            item(span = { GridItemSpan(3) }) {
                SectionTitle(text = "Recomendações para ti")
            }
            items(recommendations, key = { LibraryRepository.workKey(it) }) { work ->
                WorkCard(
                    work = work,
                    onClick = { onWorkClick(work) },
                    showSourceSeal = true,
                )
            }
        }
        sourceOrder.forEach { source ->
            val works = bySource[source].orEmpty()
            if (works.isNotEmpty()) {
                item(span = { GridItemSpan(3) }) {
                    SectionTitle(text = sourceLabel(source))
                }
                items(works, key = { LibraryRepository.workKey(it) }) { work ->
                    WorkCard(
                        work = work,
                        onClick = { onWorkClick(work) },
                        showSourceSeal = true,
                    )
                }
            }
        }
        if (feed.items.isEmpty() && recommendations.isEmpty()) {
            item(span = { GridItemSpan(3) }) {
                EmptyState(message = "Nenhum lançamento por aqui ainda.")
            }
        }
    }
}

@Composable
private fun FeedErrorsCard(errors: List<String>) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Algumas fontes falharam:",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            errors.forEach { error ->
                Text(
                    text = "• $error",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
