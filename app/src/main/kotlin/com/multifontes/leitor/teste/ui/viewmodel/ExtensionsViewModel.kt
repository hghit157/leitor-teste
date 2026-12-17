// Tela de Extensões (1.5.0) — ViewModel.
//
// Contratos reais do backend (data/extensions):
// - ExtensionStore(context): reposFlow (Flow<List<ExtensionRepo>>),
//   addRepo(ExtensionRepo(url, name)), removeRepo(url),
//   setEnabled(packageName, enabled).
// - ExtensionRegistry.extensionInfos(context): List<ExtensionInfo> —
//   suspend, já inclui as embutidas (builtIn = true) primeiro.
// - ExtensionInfo(manifest, installed, enabled, builtIn); o manifesto
//   traz name, packageName, version, language.
// - ExtensionRegistry.refresh(context): reativa as fontes após mudar
//   uma extensão (chamado aqui depois de cada toggle).
// - ExtensionIntents.uninstallIntent(packageName) /
//   installApkIntent(uri) — usados na tela, não aqui.
// Nada de +18: extensões só listam fontes de mangá e anime; o filtro
// de conteúdo adulto continua no repositório.
package com.multifontes.leitor.teste.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multifontes.leitor.teste.data.extensions.ExtensionInfo
import com.multifontes.leitor.teste.data.extensions.ExtensionRegistry
import com.multifontes.leitor.teste.data.extensions.ExtensionRepo
import com.multifontes.leitor.teste.data.extensions.ExtensionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado da tela de Extensões: a carregar, com dados ou erro com retry. */
sealed interface ExtensionsState {
    data object Loading : ExtensionsState
    data class Data(
        val extensions: List<ExtensionInfo>,
        val repositories: List<ExtensionRepo>,
    ) : ExtensionsState
    data class Error(val message: String) : ExtensionsState
}

class ExtensionsViewModel(context: Context) : ViewModel() {

    private val appContext: Context = context.applicationContext

    // Criação protegida (padrão da 1.4.2 nos Ajustes): se o Store não
    // nascer, a tela abre na mesma e mostra o erro em vez de fechar o app.
    private val store: ExtensionStore? =
        runCatching { ExtensionStore(appContext) }.getOrNull()

    private val _state = MutableStateFlow<ExtensionsState>(ExtensionsState.Loading)
    val state: StateFlow<ExtensionsState> = _state.asStateFlow()

    /** Extensão à espera de confirmação de confiança antes de ativar. */
    private val _pendingTrust = MutableStateFlow<ExtensionInfo?>(null)
    val pendingTrust: StateFlow<ExtensionInfo?> = _pendingTrust.asStateFlow()

    /** Mensagem curta (snackbar) do último erro/ação. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.value = ExtensionsState.Loading
            _state.value = try {
                val infos = withContext(Dispatchers.IO) {
                    ExtensionRegistry.extensionInfos(appContext)
                }
                val repos = runCatching {
                    store?.reposFlow?.first().orEmpty()
                }.getOrDefault(emptyList())
                ExtensionsState.Data(infos, repos)
            } catch (e: Exception) {
                ExtensionsState.Error(errorMessage(e))
            }
        }
    }

    /**
     * Liga/desliga uma extensão. Ativar uma extensão de fora pede
     * primeiro a confirmação de confiança (diálogo na tela); desativar
     * é direto. Embutidas não se desligam (a tela nem mostra o toggle).
     */
    fun setEnabled(info: ExtensionInfo, enabled: Boolean) {
        if (info.builtIn) return
        if (enabled) {
            _pendingTrust.value = info
            return
        }
        applyEnabled(info, false)
    }

    /** Confirmar no diálogo de confiança: ativa a extensão pendente. */
    fun confirmTrust() {
        val info = _pendingTrust.value ?: return
        _pendingTrust.value = null
        applyEnabled(info, true)
    }

    /** Cancelar no diálogo de confiança: não ativa nada. */
    fun cancelTrust() {
        _pendingTrust.value = null
    }

    private fun applyEnabled(info: ExtensionInfo, enabled: Boolean) {
        val extStore = store
        if (extStore == null) {
            _message.value = "Extensões indisponíveis neste aparelho."
            return
        }
        viewModelScope.launch {
            runCatching {
                extStore.setEnabled(info.manifest.packageName, enabled)
                ExtensionRegistry.refresh(appContext)
            }
                .onSuccess { refresh() }
                .onFailure { e ->
                    _message.value = "Falha ao ${if (enabled) "ativar" else "desativar"}: ${errorMessage(e)}"
                }
        }
    }

    /**
     * Adiciona um repositório (só http/https; vazio ou inválido recusa).
     * O nome a mostrar é o host da URL — o Store guarda url + nome.
     */
    fun addRepository(url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) {
            _message.value = "Informe a URL do repositório."
            return
        }
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            _message.value = "URL inválida: use http:// ou https://."
            return
        }
        val extStore = store
        if (extStore == null) {
            _message.value = "Extensões indisponíveis neste aparelho."
            return
        }
        val name = runCatching { Uri.parse(clean).host }.getOrNull()
            .orEmpty().ifEmpty { clean }
        viewModelScope.launch {
            runCatching { extStore.addRepo(ExtensionRepo(url = clean, name = name)) }
                .onSuccess { refresh() }
                .onFailure { e ->
                    _message.value = "Falha ao adicionar o repositório: ${errorMessage(e)}"
                }
        }
    }

    fun removeRepository(url: String) {
        val extStore = store
        if (extStore == null) {
            _message.value = "Extensões indisponíveis neste aparelho."
            return
        }
        viewModelScope.launch {
            runCatching { extStore.removeRepo(url) }
                .onSuccess { refresh() }
                .onFailure { e ->
                    _message.value = "Falha ao remover o repositório: ${errorMessage(e)}"
                }
        }
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }
}
