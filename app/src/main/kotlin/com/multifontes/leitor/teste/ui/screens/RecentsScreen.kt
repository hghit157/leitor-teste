package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.multifontes.leitor.teste.data.stats.RecentContinue
import com.multifontes.leitor.teste.data.stats.RecentWork
import com.multifontes.leitor.teste.data.stats.RecentsData
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.components.WorkCard
import com.multifontes.leitor.teste.ui.components.formatChapterNumber
import com.multifontes.leitor.teste.ui.viewmodel.RecentsState
import com.multifontes.leitor.teste.ui.viewmodel.RecentsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Recentes (função 6b): continuar de onde parou (tocar abre o próximo
 * capítulo/episódio), obras novas e capítulos novos.
 */
@Composable
fun RecentsScreen(
    repository: LibraryRepository,
    onWorkClick: (String) -> Unit,
    onChapterClick: (String, String) -> Unit,
    onEpisodeClick: (String, String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = viewModelFactory {
        initializer { RecentsViewModel(repository) }
    }
    val viewModel: RecentsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Voltar")
            }
            Text(
                text = "Recentes",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        when (val currentState = state) {
            is RecentsState.Loading -> LoadingState()
            is RecentsState.Error -> ErrorState(
                message = "Não foi possível carregar os recentes: ${currentState.message}",
                onRetry = { viewModel.load() },
                modifier = Modifier.padding(16.dp),
            )
            is RecentsState.Data -> RecentsContent(
                data = currentState.data,
                onContinueClick = { item ->
                    viewModel.openContinue(item, onChapterClick, onEpisodeClick, onWorkClick)
                },
                onWorkClick = onWorkClick,
            )
        }
    }
}

@Composable
private fun RecentsContent(
    data: RecentsData,
    onContinueClick: (RecentContinue) -> Unit,
    onWorkClick: (String) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            SectionTitle(text = "Continuar de onde parou")
        }
        if (data.continueReading.isEmpty()) {
            item {
                EmptyState(message = "Nada para continuar — lê um capítulo para aparecer aqui.")
            }
        } else {
            items(data.continueReading, key = { it.workKey }) { item ->
                ContinueRow(
                    item = item,
                    onClick = { onContinueClick(item) },
                )
            }
        }
        item {
            SectionTitle(text = "Obras novas")
        }
        if (data.newWorks.isEmpty()) {
            item {
                EmptyState(message = "Nenhuma obra favoritada ainda.")
            }
        } else {
            items(data.newWorks, key = { it.workKey }) { work ->
                RecentWorkRow(
                    work = work,
                    onClick = { onWorkClick(work.workKey) },
                )
            }
        }
        item {
            SectionTitle(text = "Capítulos novos")
            Text(
                text = "Últimos lançamentos das fontes — uma aproximação, " +
                    "não só as tuas obras.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (data.newChapters.isEmpty()) {
            item {
                EmptyState(message = "Nenhum lançamento por aqui ainda.")
            }
        } else {
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    data.newChapters.forEach { work ->
                        WorkCard(
                            work = work,
                            onClick = { onWorkClick(LibraryRepository.workKey(work)) },
                            showSourceSeal = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueRow(
    item: RecentContinue,
    onClick: () -> Unit,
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
                model = item.coverUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(56.dp)
                    .height(76.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val next = item.nextChapterNumber
                val subtitle = if (next != null) {
                    "${formatChapterNumber(item.lastChapterNumber)} · Próximo: ${formatChapterNumber(next)}"
                } else {
                    formatChapterNumber(item.lastChapterNumber)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (item.progressFraction != null) {
                    LinearProgressIndicator(
                        progress = { item.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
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
private fun RecentWorkRow(
    work: RecentWork,
    onClick: () -> Unit,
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
                model = work.coverUrl,
                contentDescription = work.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(56.dp)
                    .height(76.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Adicionado em ${formatAddedDate(work.addedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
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

private fun formatAddedDate(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(millis))
