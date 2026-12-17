package com.multifontes.leitor.teste.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.settings.SettingsStore
import com.multifontes.leitor.teste.ui.settings.Accent
import com.multifontes.leitor.teste.ui.settings.AppLanguage
import com.multifontes.leitor.teste.ui.settings.ReadingDirection
import com.multifontes.leitor.teste.ui.settings.ReadingLayout
import com.multifontes.leitor.teste.ui.settings.ThemeMode
import com.multifontes.leitor.teste.ui.settings.accentEnum
import com.multifontes.leitor.teste.ui.settings.languageEnum
import com.multifontes.leitor.teste.ui.settings.readingDirectionEnum
import com.multifontes.leitor.teste.ui.settings.readingLayoutEnum
import com.multifontes.leitor.teste.ui.settings.themeModeEnum
import com.multifontes.leitor.teste.ui.theme.accentColor
import com.multifontes.leitor.teste.ui.viewmodel.SettingsViewModel

/**
 * Ajustes (layout C): tema (Sistema/Escuro/Claro), cor de destaque
 * (Teal/Violeta/Rosa/Âmbar), preto absoluto, idioma (pt/en), layout do
 * leitor, direção de leitura, manter a tela ligada, backup
 * (exportar/importar .tachibk) e sobre (versão 1.4.0). Novas secções
 * da 1.4.0: sincronização WebDAV, servidor OPDS e tradução IA (modelo
 * JA->PT do ML Kit).
 * O layout mostra "Downloads" com uso de disco — omitido: a onda de
 * downloads ainda não existe.
 */
@Composable
fun SettingsScreen(
    repository: LibraryRepository,
    settingsStore: SettingsStore,
    modifier: Modifier = Modifier,
    onExtensionsClick: () -> Unit = {},
) {
    val context = LocalContext.current
    val factory = viewModelFactory {
        initializer { SettingsViewModel(context.applicationContext, repository, settingsStore) }
    }
    val viewModel: SettingsViewModel = viewModel(factory = factory)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val backupMessage by viewModel.backupMessage.collectAsStateWithLifecycle()
    val initWarning by viewModel.initWarning.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.exportBackup { json ->
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Bytes em bruto: o .tachibk real do Komikku é gzip binário e NÃO
        // pode ser lido como texto (corrompe os bytes); o BackupManager
        // deteta o formato pelo conteúdo (JSON próprio ou gzip+protobuf).
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes()
            }
        }.getOrNull()
        if (bytes != null) viewModel.importBackup(bytes)
    }

    LaunchedEffect(backupMessage) {
        val message = backupMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearBackupMessage()
    }

    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Text(
                text = "Ajustes",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // 1.4.2: quando um subsistema novo (WebDAV, OPDS, tradução IA)
        // não arranca, a tela abre na mesma e avisa aqui — antes disso
        // a falha fechava o app todo ao tocar em Ajustes.
        val warning = initWarning
        if (warning != null) {
            item {
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Sua biblioteca, do seu jeito",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(20.dp),
                )
            }
        }

        item {
            SettingsSection(title = "Tema") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeOptionCard(
                        label = "Sistema",
                        selected = settings.themeModeEnum == ThemeMode.SYSTEM,
                        onClick = { viewModel.setThemeMode(ThemeMode.SYSTEM) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemeOptionCard(
                        label = "Escuro",
                        selected = settings.themeModeEnum == ThemeMode.DARK,
                        onClick = { viewModel.setThemeMode(ThemeMode.DARK) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemeOptionCard(
                        label = "Claro",
                        selected = settings.themeModeEnum == ThemeMode.LIGHT,
                        onClick = { viewModel.setThemeMode(ThemeMode.LIGHT) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                SwitchRow(
                    label = "Preto absoluto",
                    checked = settings.pureBlack,
                    onCheckedChange = { viewModel.setPureBlack(it) },
                    enabled = settings.themeModeEnum != ThemeMode.LIGHT,
                )
            }
        }

        item {
            SettingsSection(title = "Cor de destaque") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(vertical = 4.dp),
                ) {
                    AccentDot(
                        accent = Accent.VIOLET,
                        label = "Violeta",
                        selected = settings.accentEnum == Accent.VIOLET,
                        onClick = { viewModel.setAccent(Accent.VIOLET) },
                    )
                    AccentDot(
                        accent = Accent.PINK,
                        label = "Rosa",
                        selected = settings.accentEnum == Accent.PINK,
                        onClick = { viewModel.setAccent(Accent.PINK) },
                    )
                    AccentDot(
                        accent = Accent.TEAL,
                        label = "Teal",
                        selected = settings.accentEnum == Accent.TEAL,
                        onClick = { viewModel.setAccent(Accent.TEAL) },
                    )
                    AccentDot(
                        accent = Accent.AMBER,
                        label = "Âmbar",
                        selected = settings.accentEnum == Accent.AMBER,
                        onClick = { viewModel.setAccent(Accent.AMBER) },
                    )
                }
            }
        }

        item {
            SettingsSection(title = "Idioma") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeOptionCard(
                        label = "Português",
                        selected = settings.languageEnum == AppLanguage.PT,
                        onClick = { viewModel.setLanguage(AppLanguage.PT) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemeOptionCard(
                        label = "English",
                        selected = settings.languageEnum == AppLanguage.EN,
                        onClick = { viewModel.setLanguage(AppLanguage.EN) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = "O idioma passa a valer ao reiniciar o app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        item {
            SettingsSection(title = "Leitura") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeOptionCard(
                        label = "Vertical",
                        selected = settings.readingLayoutEnum == ReadingLayout.VERTICAL,
                        onClick = { viewModel.setReadingLayout(ReadingLayout.VERTICAL) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemeOptionCard(
                        label = "Paginado",
                        selected = settings.readingLayoutEnum == ReadingLayout.PAGED,
                        onClick = { viewModel.setReadingLayout(ReadingLayout.PAGED) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeOptionCard(
                        label = "Esquerda → direita",
                        selected = settings.readingDirectionEnum == ReadingDirection.LTR,
                        onClick = { viewModel.setReadingDirection(ReadingDirection.LTR) },
                        modifier = Modifier.weight(1f),
                    )
                    ThemeOptionCard(
                        label = "Direita → esquerda",
                        selected = settings.readingDirectionEnum == ReadingDirection.RTL,
                        onClick = { viewModel.setReadingDirection(ReadingDirection.RTL) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                SwitchRow(
                    label = "Manter a tela ligada",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { viewModel.setKeepScreenOn(it) },
                )
            }
        }

        item {
            SettingsSection(title = "Backup") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeOptionCard(
                        label = "Exportar .tachibk",
                        selected = false,
                        onClick = { exportLauncher.launch("otaku-life-teste-backup.tachibk") },
                        modifier = Modifier.weight(1f),
                    )
                    ThemeOptionCard(
                        label = "Importar .tachibk",
                        selected = false,
                        onClick = { importLauncher.launch("*/*") },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = "O backup guarda favoritos, progresso e histórico. " +
                        "Obras adultas são bloqueadas na importação.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        item {
            SettingsSection(title = "Extensões") {
                ThemeOptionCard(
                    label = "Extensões",
                    selected = false,
                    onClick = onExtensionsClick,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Fontes de mangá e anime instaladas como extensão, " +
                        "repositórios e instalação de APK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        item {
            WebDavSection(viewModel = viewModel)
        }

        item {
            OpdsSection(viewModel = viewModel)
        }

        item {
            TranslationSection(viewModel = viewModel)
        }

        item {
            SettingsSection(title = "Sobre") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Otaku Life Teste",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Versão 1.4.0",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

        androidx.compose.material3.SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        content()
    }
}

@Composable
private fun ThemeOptionCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        modifier = modifier
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                },
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
        )
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun AccentDot(
    accent: Accent,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(accentColor(accent))
                .border(
                    width = if (selected) 3.dp else 0.dp,
                    color = MaterialTheme.colorScheme.onBackground,
                    shape = CircleShape,
                ),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

// ---------------------------------------------------------------------------
// Secções da 1.4.0
// ---------------------------------------------------------------------------

@Composable
private fun SettingsTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    password: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = label) },
        singleLine = true,
        visualTransformation = if (password) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SectionNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Sincronização WebDAV (função 4): config + auto-sync + sync agora. */
@Composable
private fun WebDavSection(viewModel: SettingsViewModel) {
    val config by viewModel.webDavConfig.collectAsStateWithLifecycle()
    val configured by viewModel.webDavConfigured.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val syncResult by viewModel.syncResult.collectAsStateWithLifecycle()
    val webDavMessage by viewModel.webDavMessage.collectAsStateWithLifecycle()

    // Os campos seguem a config guardada; quando ela muda (ex.: depois
    // de "Guardar"), os campos voltam ao valor guardado.
    val savedUrl = config?.url.orEmpty()
    val savedUser = config?.username.orEmpty()
    val savedPass = config?.password.orEmpty()
    var url by remember(savedUrl) { mutableStateOf(savedUrl) }
    var user by remember(savedUser) { mutableStateOf(savedUser) }
    var pass by remember(savedPass) { mutableStateOf(savedPass) }

    SettingsSection(title = "Sincronização WebDAV") {
        SettingsTextField(
            label = "URL do servidor",
            value = url,
            onValueChange = { url = it },
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingsTextField(
            label = "Usuário",
            value = user,
            onValueChange = { user = it },
        )
        Spacer(modifier = Modifier.height(8.dp))
        SettingsTextField(
            label = "Senha",
            value = pass,
            onValueChange = { pass = it },
            password = true,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ThemeOptionCard(
                label = "Guardar",
                selected = false,
                onClick = { viewModel.saveWebDavConfig(url, user, pass) },
                modifier = Modifier.weight(1f),
            )
            ThemeOptionCard(
                label = if (syncing) "A sincronizar…" else "Sincronizar agora",
                selected = false,
                onClick = { if (!syncing) viewModel.syncNow() },
                modifier = Modifier.weight(1f),
            )
        }
        val message = webDavMessage
        if (message != null) {
            SectionNote(text = message)
        }
        Spacer(modifier = Modifier.height(8.dp))
        val autoSync = config?.autoSync ?: false
        SwitchRow(
            label = "Sync automático",
            checked = autoSync,
            onCheckedChange = { viewModel.setWebDavAutoSync(it) },
            enabled = configured,
        )
        val result = syncResult
        if (result != null) {
            val resultText = if (result.error != null) {
                "Falha ao sincronizar: ${result.error}"
            } else {
                "Sincronizado: subidos ${if (result.uploaded) "sim" else "não"}, " +
                    "descarregados ${if (result.downloaded) "sim" else "não"}, " +
                    "${result.merged} mesclados."
            }
            SectionNote(text = resultText)
        }
        if (!configured) {
            SectionNote(
                text = "Sem servidor configurado: o sync guarda o progresso " +
                    "e o histórico num ficheiro no teu WebDAV.",
            )
        }
    }
}

/** Servidor OPDS (função 9): liga/desliga + URL base na rede local. */
@Composable
private fun OpdsSection(viewModel: SettingsViewModel) {
    val enabled by viewModel.opdsEnabled.collectAsStateWithLifecycle()
    val url by viewModel.opdsUrl.collectAsStateWithLifecycle()
    val error by viewModel.opdsError.collectAsStateWithLifecycle()

    SettingsSection(title = "Servidor OPDS") {
        SwitchRow(
            label = "Servidor OPDS",
            checked = enabled,
            onCheckedChange = { viewModel.setOpdsEnabled(it) },
        )
        if (enabled) {
            val serverUrl = url
            if (serverUrl != null) {
                SectionNote(text = "Catálogo em: $serverUrl/opds")
            } else {
                val errorText = error
                if (errorText != null) {
                    SectionNote(text = errorText)
                } else {
                    SectionNote(text = "A ligar o servidor…")
                }
            }
        }
        SectionNote(
            text = "Rede local, sem senha. Só publica a tua biblioteca " +
                "local — não exponhas a porta fora da rede de casa.",
        )
    }
}

/** Tradução IA (função 1): estado do modelo JA->PT + download. */
@Composable
private fun TranslationSection(viewModel: SettingsViewModel) {
    val ready by viewModel.translationReady.collectAsStateWithLifecycle()
    val progress by viewModel.translationProgress.collectAsStateWithLifecycle()
    val downloading by viewModel.downloadingModel.collectAsStateWithLifecycle()
    val error by viewModel.translationError.collectAsStateWithLifecycle()

    SettingsSection(title = "Tradução IA") {
        val readyState = ready
        val statusText = when (readyState) {
            true -> "Modelo de tradução JA→PT pronto."
            false -> "Modelo de tradução JA→PT por baixar (~30 MB)."
            null -> "A verificar o modelo de tradução…"
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(12.dp))
        ThemeOptionCard(
            label = if (downloading) "A baixar modelo…" else "Baixar modelo de tradução (JA→PT)",
            selected = false,
            onClick = { if (!downloading) viewModel.downloadTranslationModel() },
            modifier = Modifier.fillMaxWidth(),
        )
        if (downloading) {
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
            )
            SectionNote(
                text = "O ML Kit não mostra percentagem: a barra só " +
                    "mexe quando o modelo fica pronto.",
            )
        }
        val errorText = error
        if (errorText != null) {
            SectionNote(text = "Falha ao baixar o modelo: $errorText")
        }
    }
}
