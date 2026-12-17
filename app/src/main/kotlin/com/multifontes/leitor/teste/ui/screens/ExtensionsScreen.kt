// Tela de Extensões (1.5.0) — visual teal como os Ajustes C.
//
// Secções: Instaladas (embutidas com selo "Embutida" + extensões com
// toggle e Desinstalar), Repositórios (adicionar/remover; sem URL de
// terceiros inventada — a lista começa vazia) e Instalar de ficheiro
// (seletor de APK -> instalador do sistema via ExtensionIntents).
// Sem download de APK por URL nesta versão: sem FileProvider no
// manifest, um ficheiro baixado para o cache não pode ser entregue ao
// instalador do sistema de forma segura — fica só o seletor de ficheiro.
// O aviso de confiança aparece antes de ativar qualquer extensão de fora.
package com.multifontes.leitor.teste.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.multifontes.leitor.teste.data.extensions.ExtensionInfo
import com.multifontes.leitor.teste.data.extensions.ExtensionIntents
import com.multifontes.leitor.teste.data.extensions.ExtensionRepo
import com.multifontes.leitor.teste.ui.components.EmptyState
import com.multifontes.leitor.teste.ui.components.ErrorState
import com.multifontes.leitor.teste.ui.components.LoadingState
import com.multifontes.leitor.teste.ui.components.SectionTitle
import com.multifontes.leitor.teste.ui.viewmodel.ExtensionsState
import com.multifontes.leitor.teste.ui.viewmodel.ExtensionsViewModel

@Composable
fun ExtensionsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val factory = viewModelFactory {
        initializer { ExtensionsViewModel(context.applicationContext) }
    }
    val viewModel: ExtensionsViewModel = viewModel(factory = factory)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingTrust by viewModel.pendingTrust.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var repoUrl by remember { mutableStateOf("") }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.startActivity(ExtensionIntents.installApkIntent(uri))
        }.onFailure {
            viewModel.showMessage("Não foi possível abrir o instalador.")
        }
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.clearMessage()
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Voltar",
                        )
                    }
                    Text(
                        text = "Extensões",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }

            val currentState = state
            when (currentState) {
                is ExtensionsState.Loading -> {
                    item { LoadingState() }
                }
                is ExtensionsState.Error -> {
                    item {
                        ErrorState(
                            message = "Não foi possível carregar as extensões: ${currentState.message}",
                            onRetry = { viewModel.refresh() },
                        )
                    }
                }
                is ExtensionsState.Data -> {
                    item {
                        SectionTitle(
                            text = "Instaladas",
                            actionText = "Atualizar",
                            onActionClick = { viewModel.refresh() },
                        )
                    }
                    item {
                        Text(
                            text = "Fontes embutidas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                        )
                    }
                    // Embutidas (builtIn = true) vêm do Registry, com selo
                    // "Embutida" e sem toggle nem desinstalar; o resto são
                    // extensões de APK descobertas.
                    val builtIns = currentState.extensions.filter { it.builtIn }
                    val externals = currentState.extensions.filter { !it.builtIn }
                    builtIns.forEach { info ->
                        item(key = "builtin:${info.manifest.id}") {
                            BuiltInRow(info = info)
                        }
                    }
                    if (externals.isEmpty()) {
                        item {
                            EmptyState(message = "Nenhuma extensão instalada")
                        }
                    } else {
                        externals.forEach { info ->
                            item(key = "ext:${info.manifest.packageName}") {
                                ExtensionRow(
                                    info = info,
                                    onToggle = { enabled ->
                                        viewModel.setEnabled(info, enabled)
                                    },
                                    onUninstall = {
                                        runCatching {
                                            context.startActivity(
                                                ExtensionIntents.uninstallIntent(
                                                    info.manifest.packageName,
                                                ),
                                            )
                                        }.onFailure {
                                            viewModel.showMessage(
                                                "Não foi possível abrir o desinstalador.",
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }

                    item {
                        SectionTitle(text = "Repositórios")
                        Text(
                            text = "De onde o app procura extensões novas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = repoUrl,
                            onValueChange = { repoUrl = it },
                            placeholder = { Text(text = "https://exemplo.com/repositorio") },
                            label = { Text(text = "URL do repositório") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.addRepository(repoUrl)
                                repoUrl = ""
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = "Adicionar")
                        }
                    }
                    if (currentState.repositories.isEmpty()) {
                        item {
                            EmptyState(message = "Nenhum repositório adicionado")
                        }
                    } else {
                        currentState.repositories.forEach { repo ->
                            item(key = "repo:${repo.url}") {
                                RepositoryRow(
                                    repo = repo,
                                    onRemove = { viewModel.removeRepository(repo.url) },
                                )
                            }
                        }
                    }

                    item {
                        SectionTitle(text = "Instalar de ficheiro")
                        Text(
                            text = "Escolhe um ficheiro APK no aparelho e o " +
                                "instalador do sistema abre para confirmar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                        )
                        OutlinedButton(
                            onClick = {
                                apkPicker.launch("application/vnd.android.package-archive")
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = "Escolher ficheiro APK")
                        }
                        Text(
                            text = "Só instale APKs de fontes em que confia.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }

    val trustInfo = pendingTrust
    if (trustInfo != null) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelTrust() },
            title = { Text(text = "Ativar extensão?") },
            text = {
                Text(
                    text = "Esta extensão vem de fora do app. Só ative " +
                        "extensões de fontes em que confia.\n\n" +
                        "${trustInfo.manifest.name} (${trustInfo.manifest.packageName})",
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmTrust() }) {
                    Text(text = "Confirmar")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelTrust() }) {
                    Text(text = "Cancelar")
                }
            },
        )
    }
}

@Composable
private fun BuiltInRow(info: ExtensionInfo) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.manifest.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = info.manifest.language,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Embutida",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ExtensionRow(
    info: ExtensionInfo,
    onToggle: (Boolean) -> Unit,
    onUninstall: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = info.manifest.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = info.manifest.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${info.manifest.version} · ${info.manifest.language}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = info.enabled,
                    onCheckedChange = onToggle,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onUninstall,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Desinstalar")
            }
        }
    }
}

@Composable
private fun RepositoryRow(
    repo: ExtensionRepo,
    onRemove: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repo.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = repo.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remover repositório",
                )
            }
        }
    }
}
