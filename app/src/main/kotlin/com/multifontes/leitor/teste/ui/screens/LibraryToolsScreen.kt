package com.multifontes.leitor.teste.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.multifontes.leitor.teste.data.library.DuplicateGroup
import com.multifontes.leitor.teste.data.library.MergeManager
import com.multifontes.leitor.teste.data.library.MigrationPlan
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.db.FavoriteEntity
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.components.formatChapterNumber
import com.multifontes.leitor.teste.ui.components.sourceLabel
import com.multifontes.leitor.teste.ui.viewmodel.LibraryToolsViewModel
import com.multifontes.leitor.teste.ui.viewmodel.ListState
import com.multifontes.leitor.teste.ui.viewmodel.parseWorkKey

/**
 * Ferramentas da biblioteca (funções 7b/7c): mesclar obras duplicadas
 * e migração de fonte em lote. Nada é aplicado sem revisão: as
 * duplicadas mostram os títulos/fontes agrupados antes de "Mesclar"
 * e a migração mostra o plano antes de "Aplicar migração".
 */
@Composable
fun LibraryToolsScreen(
    repository: LibraryRepository,
    onWorkClick: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val factory = viewModelFactory {
        initializer {
            LibraryToolsViewModel(repository, MergeManager(context.applicationContext))
        }
    }
    val viewModel: LibraryToolsViewModel = viewModel(factory = factory)
    val duplicates by viewModel.duplicates.collectAsStateWithLifecycle()
    val favoritesByKey by viewModel.favoritesByKey.collectAsStateWithLifecycle()
    val mergedGroups by viewModel.mergedGroups.collectAsStateWithLifecycle()
    val fromSource by viewModel.fromSource.collectAsStateWithLifecycle()
    val destQuery by viewModel.destQuery.collectAsStateWithLifecycle()
    val destResults by viewModel.destResults.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val planError by viewModel.planError.collectAsStateWithLifecycle()
    val migrationMessage by viewModel.migrationMessage.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Voltar")
            }
            Text(
                text = "Ferramentas",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                SectionTitle(text = "Obras duplicadas")
                Text(
                    text = "Obras com o mesmo título em fontes diferentes. Mesclar " +
                        "agrupa-as sem apagar favoritos nem progresso.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (duplicates.isEmpty()) {
                item {
                    EmptyState(message = "Nenhuma duplicada encontrada.")
                }
            } else {
                items(duplicates, key = { it.canonicalWorkKey }) { group ->
                    DuplicateGroupCard(
                        group = group,
                        favoritesByKey = favoritesByKey,
                        merged = group.canonicalWorkKey in mergedGroups,
                        onMerge = { viewModel.mergeGroup(group) },
                        onUnmerge = { viewModel.unmerge(group.canonicalWorkKey) },
                        onWorkClick = onWorkClick,
                    )
                }
            }
            item {
                SectionTitle(text = "Migração de fonte")
                Text(
                    text = "Transfere o progresso e o histórico de uma obra para a " +
                        "mesma obra noutra fonte. Escolhe a fonte de origem, busca " +
                        "a obra de destino e revê o plano antes de aplicar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    SourceId.entries.forEach { source ->
                        FilterChip(
                            selected = fromSource == source,
                            onClick = { viewModel.setFromSource(source) },
                            label = { Text(text = sourceLabel(source)) },
                        )
                    }
                }
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    OutlinedTextField(
                        value = destQuery,
                        onValueChange = { viewModel.setDestQuery(it) },
                        placeholder = { Text(text = "Título da obra no destino...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { viewModel.searchDestination() }) {
                        Text(text = "Buscar")
                    }
                }
            }
            val currentResults = destResults
            when (currentResults) {
                is ListState.Loading -> item { LoadingState() }
                is ListState.Error -> item {
                    ErrorState(
                        message = "Não foi possível buscar: ${currentResults.message}",
                        onRetry = { viewModel.searchDestination() },
                    )
                }
                is ListState.Data -> {
                    if (currentResults.items.isEmpty()) {
                        if (destQuery.isNotBlank()) {
                            item {
                                EmptyState(message = "Nada encontrado para \"$destQuery\".")
                            }
                        }
                    } else {
                        items(currentResults.items, key = { LibraryRepository.workKey(it) }) { work ->
                            DestinationRow(
                                work = work,
                                onClick = { viewModel.selectDestination(work) },
                            )
                        }
                    }
                }
            }
            val currentPlan = plan
            if (currentPlan != null) {
                item {
                    MigrationPlanCard(
                        plan = currentPlan,
                        onApply = { removeSource -> viewModel.applyMigration(removeSource) },
                        onCancel = { viewModel.clearPlan() },
                    )
                }
            }
            val currentPlanError = planError
            if (currentPlanError != null) {
                item {
                    Text(
                        text = currentPlanError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            val currentMessage = migrationMessage
            if (currentMessage != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp),
                        ) {
                            Text(
                                text = currentMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { viewModel.clearMigrationMessage() }) {
                                Text(text = "OK")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    favoritesByKey: Map<String, FavoriteEntity>,
    merged: Boolean,
    onMerge: () -> Unit,
    onUnmerge: () -> Unit,
    onWorkClick: (String) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = group.displayTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            group.workKeys.forEach { workKey ->
                val fav = favoritesByKey[workKey]
                val source = parseWorkKey(workKey).first
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clickable { onWorkClick(workKey) },
                ) {
                    Text(
                        text = "• ${fav?.title ?: workKey} — ${sourceLabel(source)}" +
                            if (workKey == group.canonicalWorkKey) " (canónica)" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(modifier = Modifier.padding(top = 8.dp)) {
                if (merged) {
                    OutlinedButton(onClick = onUnmerge) {
                        Text(text = "Desfazer mesclagem")
                    }
                    Text(
                        text = "Mesclado",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .align(Alignment.CenterVertically),
                    )
                } else {
                    Button(onClick = onMerge) {
                        Text(text = "Mesclar")
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationRow(
    work: Work,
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
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = sourceLabel(work.source),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun MigrationPlanCard(
    plan: MigrationPlan,
    onApply: (Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var removeSource by remember(plan) { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Plano de migração",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "De: ${plan.fromTitle} (${sourceLabel(parseWorkKey(plan.fromWorkKey).first)})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = "Para: ${plan.toTitle} (${sourceLabel(parseWorkKey(plan.toWorkKey).first)})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val lastRead = plan.lastReadChapter
            Text(
                text = if (lastRead != null) {
                    "Último capítulo lido: ${formatChapterNumber(lastRead)}"
                } else {
                    "Origem nunca lida — só os identificadores migram"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            val historyNumber = plan.lastHistoryChapterNumber
            if (historyNumber != null) {
                val historyTitle = plan.lastHistoryChapterTitle
                Text(
                    text = "Histórico: ${formatChapterNumber(historyNumber)}" +
                        if (!historyTitle.isNullOrBlank()) " — $historyTitle" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Checkbox(
                    checked = removeSource,
                    onCheckedChange = { removeSource = it },
                )
                Text(
                    text = "Remover a obra de origem dos favoritos",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Button(
                    onClick = { onApply(removeSource) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Aplicar migração")
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Cancelar")
                }
            }
        }
    }
}
