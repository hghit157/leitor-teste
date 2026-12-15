package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.stats.ReadingStats
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.viewmodel.StatsState
import com.multifontes.leitor.teste.ui.viewmodel.StatsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Milissegundos num dia (chaves de `readsByDay` são dias da época, UTC). */
private const val DAY_MILLIS: Long = 86_400_000L

/**
 * Estatísticas de leitura (função 6a). Os números são APROXIMADOS: o
 * histórico guarda só o último capítulo aberto por obra (um registo
 * por obra) — a UI deixa isso claro no aviso no topo.
 */
@Composable
fun StatsScreen(
    repository: LibraryRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val factory = viewModelFactory {
        initializer { StatsViewModel(repository) }
    }
    val viewModel: StatsViewModel = viewModel(factory = factory)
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
                text = "Estatísticas",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        when (val currentState = state) {
            is StatsState.Loading -> LoadingState()
            is StatsState.Error -> ErrorState(
                message = "Não foi possível calcular as estatísticas: ${currentState.message}",
                onRetry = { viewModel.load() },
                modifier = Modifier.padding(16.dp),
            )
            is StatsState.Data -> StatsContent(stats = currentState.stats)
        }
    }
}

@Composable
private fun StatsContent(stats: ReadingStats) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Números aproximados — o histórico guarda só o último " +
                        "capítulo aberto por obra, por isso os capítulos lidos e o " +
                        "tempo são estimativas, não contagens exactas.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        item {
            Column {
                SectionTitle(text = "Leitura")
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        StatRow(label = "Obras na biblioteca", value = "${stats.totalWorks}")
                        StatRow(label = "Mangás", value = "${stats.mangaCount}")
                        StatRow(label = "Animes", value = "${stats.animeCount}")
                        StatRow(
                            label = "Capítulos lidos (aprox.)",
                            value = "≈ ${stats.chaptersReadApprox}",
                        )
                        StatRow(
                            label = "Tempo estimado (aprox.)",
                            value = "≈ ${formatMinutes(stats.estimatedMinutesRead)}",
                        )
                        StatRow(
                            label = "Dias ativos (últimos 7 dias)",
                            value = "${stats.activeDaysLast7Days}",
                        )
                        StatRow(
                            label = "Última atividade",
                            value = stats.lastActivityAtMillis?.let { formatDate(it) } ?: "Nunca",
                        )
                    }
                }
            }
        }
        item {
            Column {
                SectionTitle(text = "Por estado")
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        StatRow(label = "Lendo", value = "${stats.reading}")
                        StatRow(label = "Concluídos", value = "${stats.completed}")
                        StatRow(label = "Não iniciados", value = "${stats.notStarted}")
                    }
                }
            }
        }
        item {
            Column {
                SectionTitle(text = "Atividade por dia")
                Text(
                    text = "Obras tocadas por dia. Cada obra conta 1 vez por dia, " +
                        "mesmo que tenhas lido vários capítulos dela.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                val recentDays = stats.readsByDay.entries
                    .sortedByDescending { it.key }
                    .take(14)
                if (recentDays.isEmpty()) {
                    EmptyState(message = "Sem atividade registada ainda.")
                } else {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            recentDays.forEach { (day, count) ->
                                StatRow(
                                    label = formatDay(day),
                                    value = if (count == 1) "1 obra" else "$count obras",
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
private fun StatRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatMinutes(minutes: Int): String {
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) "$hours h" else "$hours h $rest min"
}

private fun formatDate(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(millis))

private fun formatDay(epochDay: Long): String {
    val format = SimpleDateFormat("dd/MM", Locale("pt", "BR"))
    format.timeZone = TimeZone.getTimeZone("UTC")
    return format.format(Date(epochDay * DAY_MILLIS))
}
