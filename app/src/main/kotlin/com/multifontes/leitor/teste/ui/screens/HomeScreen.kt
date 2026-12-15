package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.Work
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.components.WorkCard
import com.multifontes.leitor.teste.ui.components.formatChapterNumber
import com.multifontes.leitor.teste.ui.viewmodel.ContinueItem
import com.multifontes.leitor.teste.ui.viewmodel.HomeViewModel
import com.multifontes.leitor.teste.ui.viewmodel.ListState

/**
 * Início (layout C): destaque com a primeira obra em alta, "Continuar
 * lendo" a partir do histórico, "Em alta" (populares) e "Atualizados
 * hoje" (latest). O layout mostra estrelas de nota e "Recomendados para
 * você" — omitidos: nenhuma fonte preenche Work.rating e não há API de
 * recomendação. Cada secção de rede tem erro visível com retry.
 */
@Composable
fun HomeScreen(
    repository: LibraryRepository,
    onWorkClick: (Work) -> Unit,
    onChapterClick: (Work, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = viewModelFactory {
        initializer { HomeViewModel(repository) }
    }
    val viewModel: HomeViewModel = viewModel(factory = factory)
    val popular by viewModel.popular.collectAsStateWithLifecycle()
    val latest by viewModel.latest.collectAsStateWithLifecycle()
    val continueReading by viewModel.continueReading.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Text(
                text = "Início",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Destaque: primeira obra em alta.
        when (val currentPopular = popular) {
            is ListState.Loading -> item { LoadingState() }
            is ListState.Error -> item {
                ErrorState(
                    message = "Não foi possível carregar os destaques: ${currentPopular.message}",
                    onRetry = { viewModel.loadPopular() },
                )
            }
            is ListState.Data -> {
                val hero = currentPopular.items.firstOrNull()
                if (hero != null) {
                    item {
                        HeroCard(
                            work = hero,
                            onContinue = { onWorkClick(hero) },
                        )
                    }
                }
            }
        }

        // Continuar lendo (histórico).
        if (continueReading.isNotEmpty()) {
            item {
                SectionTitle(text = "Continuar lendo")
            }
            items(continueReading) { item ->
                ContinueReadingRow(
                    item = item,
                    onClick = { onChapterClick(item.work, item.chapterNumber) },
                )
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
                                WorkCard(work = work, onClick = { onWorkClick(work) })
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
                                WorkCard(work = work, onClick = { onWorkClick(work) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCard(
    work: Work,
    onContinue: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onContinue),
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
                Text(
                    text = "EM DESTAQUE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .background(
                            color = Color.Black.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = work.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (work.genres.isNotEmpty()) {
                        Text(
                            text = work.genres.take(3).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(onClick = onContinue) {
                    Text(text = "Continuar lendo")
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingRow(
    item: ContinueItem,
    onClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = item.work.coverUrl,
                contentDescription = item.work.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(72.dp)
                    .height(96.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.work.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatChapterNumber(item.chapterNumber),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val fraction = item.progressFraction
                if (fraction != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
    }
}
