// Ajustes (1.4.0) — ViewModel das telas de Ajustes.
//
// NOTA DE MIGRAÇÃO: esta classe vivia em ui/viewmodel/ViewModels.kt.
// Foi movida para este ficheiro para crescer com as secções da 1.4.0
// (WebDAV, OPDS, tradução IA). A cópia antiga em ViewModels.kt TEM de
// ser apagada — duas classes com o mesmo nome no mesmo pacote não
// compilam ("Redeclaration"). Este ficheiro já traz TODOS os métodos
// antigos (tema, idioma, leitor, backup), por isso apagar a cópia
// antiga é um corte limpo, sem perder comportamento.
//
// Dependências novas que este ficheiro usa e que ainda NÃO estão no
// build.gradle (ver relatório da tarefa): NanoHTTPD (OpdsServer) e
// ML Kit Translate/Text (ModelDownloader/MlKitTranslator). Sem essas
// dependências o build falha — não é um problema deste ficheiro.
package com.multifontes.leitor.teste.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multifontes.leitor.teste.data.backup.BackupManager
import com.multifontes.leitor.teste.data.download.DownloadManager
import com.multifontes.leitor.teste.data.opds.OpdsServer
import com.multifontes.leitor.teste.data.opds.OpdsStore
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.settings.Settings
import com.multifontes.leitor.teste.data.settings.SettingsStore
import com.multifontes.leitor.teste.data.sync.SyncResult
import com.multifontes.leitor.teste.data.sync.WebDavConfig
import com.multifontes.leitor.teste.data.sync.WebDavSync
import com.multifontes.leitor.teste.data.translation.MlKitTranslator
import com.multifontes.leitor.teste.data.translation.ModelDownloader
import com.multifontes.leitor.teste.db.DatabaseProvider
import com.multifontes.leitor.teste.ui.settings.Accent
import com.multifontes.leitor.teste.ui.settings.AppLanguage
import com.multifontes.leitor.teste.ui.settings.ReadingDirection
import com.multifontes.leitor.teste.ui.settings.ReadingLayout
import com.multifontes.leitor.teste.ui.settings.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Guarda a única instância do [OpdsServer] do processo.
 *
 * O servidor tem de sobreviver à tela de Ajustes (e à recriação do
 * ViewModel): se cada ViewModel criasse o seu, o segundo não conseguia
 * ligar a porta 8080 — o primeiro servidor ficava órfão a escutar e o
 * novo devolvia null. Uma instância por processo resolve isto; o
 * [OpdsServer.start] já devolve a URL atual quando o servidor está
 * ligado, sem reiniciar.
 */
private object OpdsServerHolder {
    var server: OpdsServer? = null
}

class SettingsViewModel(
    context: Context,
    private val repository: LibraryRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val appContext: Context = context.applicationContext

    // ------------------------------------------------------------------
    // Ajustes base (tema, idioma, leitor) + backup — como antes.
    // ------------------------------------------------------------------

    val settings: StateFlow<Settings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Settings())

    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage.asStateFlow()

    private fun launchUpdate(block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() } }
    }

    fun setThemeMode(mode: ThemeMode) = launchUpdate { settingsStore.updateThemeMode(mode.name) }
    fun setAccent(accent: Accent) = launchUpdate { settingsStore.updateAccent(accent.name) }
    fun setPureBlack(enabled: Boolean) = launchUpdate { settingsStore.updatePureBlack(enabled) }
    fun setLanguage(language: AppLanguage) = launchUpdate { settingsStore.updateLanguage(language.code) }
    fun setReadingLayout(layout: ReadingLayout) =
        launchUpdate { settingsStore.updateReaderLayout(layout.name) }
    fun setReadingDirection(direction: ReadingDirection) =
        launchUpdate { settingsStore.updateReadingDirection(direction.name) }
    fun setKeepScreenOn(enabled: Boolean) =
        launchUpdate { settingsStore.updateKeepScreenOn(enabled) }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }

    /** Exporta o backup (.tachibk) e devolve o JSON para gravar no ficheiro. */
    fun exportBackup(onJson: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val manager = BackupManager(repository)
                manager.exportBackup()
            }.onSuccess { json ->
                onJson(json)
                _backupMessage.value = "Backup exportado."
            }.onFailure { e ->
                _backupMessage.value = "Falha ao exportar: ${errorMessage(e)}"
            }
        }
    }

    /** Importa um backup (.tachibk real do Komikku ou JSON do app) a partir dos bytes do ficheiro. */
    fun importBackup(bytes: ByteArray) {
        viewModelScope.launch {
            runCatching {
                val manager = BackupManager(repository)
                manager.importBackup(bytes)
            }.onSuccess { result ->
                val parts = buildList {
                    if (result.imported > 0) add("${result.imported} importados")
                    if (result.skipped > 0) add("${result.skipped} ignorados")
                    if (result.blockedAdult > 0) add("${result.blockedAdult} adultos bloqueados")
                    if (result.errors.isNotEmpty()) add("${result.errors.size} erros")
                }
                _backupMessage.value = if (parts.isEmpty()) {
                    "Nada para importar."
                } else {
                    "Backup importado: ${parts.joinToString(", ")}."
                }
            }.onFailure { e ->
                _backupMessage.value = "Falha ao importar: ${errorMessage(e)}"
            }
        }
    }

    // ------------------------------------------------------------------
    // Sincronização WebDAV (função 4 da 1.4.0).
    //
    // 1.4.2: criação protegida — abrir os Ajustes fechava o app na
    // 1.4.0 (vídeo 15/12 ~15:14: tocar na engrenagem fecha o app sem
    // mostrar nada). O suspeito é um dos três subsistemas novos que
    // nascem no construtor deste ViewModel (WebDAV, OPDS, ML Kit):
    // se um deles rebentar ao nascer (ex.: RemoteModelManager do ML
    // Kit sem Play Services, NanoHTTPD, DataStore), o ViewModel
    // morre e a tela nunca aparece. Cada um nasce agora dentro de
    // runCatching e vira null; a tela mostra o aviso e o resto
    // continua a funcionar.
    // ------------------------------------------------------------------

    private val webDavSync: WebDavSync? =
        runCatching { WebDavSync(appContext) }.getOrNull()

    /** Configuração atual (null quando nunca foi guardada). */
    val webDavConfig: StateFlow<WebDavConfig?> = (webDavSync?.configFlow() ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** true quando há URL de WebDAV guardada. */
    val webDavConfigured: StateFlow<Boolean> = (webDavSync?.isConfigured() ?: flowOf(false))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** Resultado do último syncNow (null até o primeiro sync). */
    private val _syncResult = MutableStateFlow<SyncResult?>(null)
    val syncResult: StateFlow<SyncResult?> = _syncResult.asStateFlow()

    /** Mensagem curta do último "Guardar" (null = nada a mostrar). */
    private val _webDavMessage = MutableStateFlow<String?>(null)
    val webDavMessage: StateFlow<String?> = _webDavMessage.asStateFlow()

    /** Guarda URL, usuário e senha do servidor WebDAV. */
    fun saveWebDavConfig(url: String, user: String, pass: String) {
        val sync = webDavSync
        if (sync == null) {
            _webDavMessage.value = "Sincronização indisponível neste aparelho."
            return
        }
        viewModelScope.launch {
            runCatching { sync.saveConfig(url, user, pass) }
                .onSuccess { _webDavMessage.value = "Configuração WebDAV guardada." }
                .onFailure { e ->
                    _webDavMessage.value = "Falha ao guardar: ${errorMessage(e)}"
                }
        }
    }

    /** Liga/desliga o upload automático ao marcar um capítulo como lido. */
    fun setWebDavAutoSync(enabled: Boolean) {
        val sync = webDavSync ?: return
        viewModelScope.launch {
            runCatching { sync.setAutoSync(enabled) }
        }
    }

    /** Sincronização completa agora; o resultado fica em [syncResult]. */
    fun syncNow() {
        val sync = webDavSync
        if (sync == null) {
            _syncResult.value = SyncResult(
                uploaded = false,
                downloaded = false,
                merged = 0,
                error = "Sincronização indisponível neste aparelho.",
            )
            return
        }
        if (_syncing.value) return
        viewModelScope.launch {
            _syncing.value = true
            _syncResult.value = runCatching { sync.syncNow(repository) }
                .getOrElse { e ->
                    SyncResult(
                        uploaded = false,
                        downloaded = false,
                        merged = 0,
                        error = errorMessage(e),
                    )
                }
            _syncing.value = false
        }
    }

    fun clearWebDavMessage() {
        _webDavMessage.value = null
    }

    fun clearSyncResult() {
        _syncResult.value = null
    }

    // ------------------------------------------------------------------
    // Servidor OPDS (função 9 da 1.4.0).
    // ------------------------------------------------------------------

    private val opdsStore = OpdsStore(appContext)

    /**
     * O DownloadManager não tem instância partilhada no app — cria-se
     * aqui com o mesmo caminho da MainActivity: o DAO vem do
     * [DatabaseProvider] (singleton) com o contexto da aplicação.
     * O OpdsServer atual nem usa o DownloadManager (só o guarda), mas
     * o construtor exige um.
     *
     * 1.4.2: criação protegida (ver nota do WebDAV acima) — se o
     * servidor não nascer, a tela abre na mesma e a secção OPDS
     * mostra o erro em vez de fechar o app.
     */
    private val opdsServer: OpdsServer? =
        runCatching {
            OpdsServerHolder.server ?: OpdsServer(
                appContext,
                repository,
                DownloadManager(appContext, DatabaseProvider.get(appContext).libraryDao()),
            ).also { OpdsServerHolder.server = it }
        }.getOrNull()

    /** true quando o servidor OPDS deve ficar ligado. */
    val opdsEnabled: StateFlow<Boolean> = opdsStore.enabledFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** URL base do servidor ("http://<ip-local>:8080"), ou null. */
    private val _opdsUrl = MutableStateFlow<String?>(null)
    val opdsUrl: StateFlow<String?> = _opdsUrl.asStateFlow()

    /** Erro do último arranque falhado (null = sem erro). */
    private val _opdsError = MutableStateFlow<String?>(null)
    val opdsError: StateFlow<String?> = _opdsError.asStateFlow()

    /** Aviso quando um subsistema novo não nasceu (1.4.2): null = tudo ok. */
    private val _initWarning = MutableStateFlow<String?>(null)
    val initWarning: StateFlow<String?> = _initWarning.asStateFlow()

    /** Liga ou desliga o servidor OPDS (o arranque/paragem corre no init). */
    fun setOpdsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { opdsStore.setEnabled(enabled) }
        }
    }

    // ------------------------------------------------------------------
    // Tradução IA (função 1 da 1.4.0): modelo JA -> PT do ML Kit.
    // ------------------------------------------------------------------

    private val modelDownloader: ModelDownloader? =
        runCatching { ModelDownloader(appContext) }.getOrNull()
    private val translator: MlKitTranslator? =
        modelDownloader?.let { MlKitTranslator(it) }

    /**
     * Progresso do download do modelo de tradução do par atual: 0f
     * enquanto baixa, 1f quando pronto. O ML Kit não expõe progresso
     * em bytes, por isso não há valores intermédios.
     */
    val translationProgress: StateFlow<Float> =
        modelDownloader?.translationProgress ?: MutableStateFlow(0f)

    /** true = modelo JA->PT pronto; false = por baixar; null = a verificar. */
    private val _translationReady = MutableStateFlow<Boolean?>(null)
    val translationReady: StateFlow<Boolean?> = _translationReady.asStateFlow()

    private val _downloadingModel = MutableStateFlow(false)
    val downloadingModel: StateFlow<Boolean> = _downloadingModel.asStateFlow()

    /** Erro do último download falhado (null = sem erro). */
    private val _translationError = MutableStateFlow<String?>(null)
    val translationError: StateFlow<String?> = _translationError.asStateFlow()

    /** Revalida se o modelo JA->PT já está baixado no aparelho. */
    fun refreshTranslationReady() {
        val t = translator
        if (t == null) {
            _translationReady.value = false
            _translationError.value = "Tradução IA indisponível neste aparelho."
            return
        }
        viewModelScope.launch {
            _translationReady.value =
                runCatching { t.isModelReady() }.getOrNull()
        }
    }

    /** Baixa o modelo de tradução JA->PT (via Play Services, ~30 MB). */
    fun downloadTranslationModel() {
        if (_downloadingModel.value) return
        val downloader = modelDownloader
        if (downloader == null) {
            _translationError.value = "Tradução IA indisponível neste aparelho."
            return
        }
        viewModelScope.launch {
            _downloadingModel.value = true
            _translationError.value = null
            runCatching {
                downloader.ensureTranslateModel("ja", "pt")
            }.onSuccess {
                _translationReady.value = true
            }.onFailure { e ->
                _translationError.value = errorMessage(e)
                refreshTranslationReady()
            }
            _downloadingModel.value = false
        }
    }

    fun clearTranslationError() {
        _translationError.value = null
    }

    // O init fica no FIM da classe de propósito: as propriedades dos
    // três subsistemas (WebDAV, OPDS, ML Kit) têm de nascer antes
    // dele — em Kotlin, inits e inicializadores correm na ordem em
    // que aparecem, e ler `modelDownloader`/`translator` antes de
    // nascerem devolve null e marcava a tradução como falhada sempre
    // (foi o que a 1.4.0 fazia no primeiro refreshTranslationReady).
    init {
        val failed = buildList {
            if (webDavSync == null) add("sincronização WebDAV")
            if (opdsServer == null) add("servidor OPDS")
            if (modelDownloader == null) add("tradução IA")
        }
        if (failed.isNotEmpty()) {
            _initWarning.value =
                "Não foi possível iniciar: ${failed.joinToString(", ")}. " +
                    "O resto dos ajustes funciona."
        }
        viewModelScope.launch {
            opdsEnabled.collect { enabled ->
                val server = opdsServer
                if (server == null) {
                    _opdsUrl.value = null
                    _opdsError.value = "Servidor OPDS indisponível neste aparelho."
                } else if (enabled) {
                    // Ligar o socket fora da thread principal.
                    val url = withContext(Dispatchers.IO) { server.start() }
                    if (url != null) {
                        _opdsUrl.value = url
                        _opdsError.value = null
                    } else {
                        _opdsUrl.value = null
                        _opdsError.value =
                            "Não foi possível ligar o servidor OPDS (porta ocupada ou sem rede)."
                    }
                } else {
                    withContext(Dispatchers.IO) { server.stop() }
                    _opdsUrl.value = null
                    _opdsError.value = null
                }
            }
        }
        refreshTranslationReady()
    }
}
