package com.multifontes.leitor.teste.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multifontes.leitor.teste.data.download.DownloadManager
import com.multifontes.leitor.teste.data.library.LibraryUpdate
import com.multifontes.leitor.teste.data.library.LibraryUpdateChecker
import com.multifontes.leitor.teste.data.tracker.TrackerStore
import com.multifontes.leitor.teste.data.tracker.anilistUrl
import com.multifontes.leitor.teste.data.tracker.malUrl
import com.multifontes.leitor.teste.data.feed.FeedData
import com.multifontes.leitor.teste.data.feed.FeedRepository
import com.multifontes.leitor.teste.data.feed.SavedSearch
import com.multifontes.leitor.teste.data.feed.SavedSearchesStore
import com.multifontes.leitor.teste.data.feed.recommend
import com.multifontes.leitor.teste.data.library.DuplicateGroup
import com.multifontes.leitor.teste.data.library.DynamicCategories
import com.multifontes.leitor.teste.data.library.DynamicCategory
import com.multifontes.leitor.teste.data.library.MergeManager
import com.multifontes.leitor.teste.data.library.MigrationManager
import com.multifontes.leitor.teste.data.library.MigrationPlan
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.shortcuts.updateContinueShortcut
import com.multifontes.leitor.teste.data.stats.ReadingStats
import com.multifontes.leitor.teste.data.stats.RecentContinue
import com.multifontes.leitor.teste.data.stats.RecentsData
import com.multifontes.leitor.teste.data.stats.RecentsRepository
import com.multifontes.leitor.teste.data.stats.StatsRepository
import com.multifontes.leitor.teste.data.settings.Settings
import com.multifontes.leitor.teste.data.settings.SettingsStore
import com.multifontes.leitor.teste.db.FavoriteEntity
import com.multifontes.leitor.teste.db.HistoryEntity
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.Episode
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** Estado de uma lista vinda da rede: carregar, mostrar ou erro com retry. */
sealed interface ListState<out T> {
    data object Loading : ListState<Nothing>
    data class Data<T>(val items: List<T>) : ListState<T>
    data class Error(val message: String) : ListState<Nothing>
}

/** "FONTE:id" -> (fonte, id). */
fun parseWorkKey(workKey: String): Pair<SourceId, String> {
    val idx = workKey.indexOf(':')
    if (idx < 0) return SourceId.MANGAFLIX to workKey
    return SourceId.fromName(workKey.substring(0, idx)) to workKey.substring(idx + 1)
}

/** Obra mínima só com fonte+id, para o repositório buscar os detalhes. */
fun placeholderWork(source: SourceId, id: String): Work = Work(
    id = id,
    source = source,
    title = "",
    coverUrl = null,
    description = "",
    genres = emptyList(),
    status = "",
    detailUrl = "",
    extraInfo = "",
)

/** Mensagem curta de erro a partir de uma exceção. */
fun errorMessage(e: Throwable): String =
    e.message?.takeIf { it.isNotBlank() } ?: "Falha ao carregar. Verifique a conexão."

// ---------------------------------------------------------------------------
// Início
// ---------------------------------------------------------------------------

data class ContinueItem(
    val work: Work,
    val chapterNumber: Float,
    val chapterTitle: String,
    val progressFraction: Float?,
)

class HomeViewModel(private val repository: LibraryRepository) : ViewModel() {

    private val _popular = MutableStateFlow<ListState<Work>>(ListState.Loading)
    val popular: StateFlow<ListState<Work>> = _popular.asStateFlow()

    private val _latest = MutableStateFlow<ListState<Work>>(ListState.Loading)
    val latest: StateFlow<ListState<Work>> = _latest.asStateFlow()

    private val _continueReading = MutableStateFlow<List<ContinueItem>>(emptyList())
    val continueReading: StateFlow<List<ContinueItem>> = _continueReading.asStateFlow()

    init {
        loadPopular()
        loadLatest()
        loadContinueReading()
    }

    fun loadPopular() {
        viewModelScope.launch {
            _popular.value = ListState.Loading
            _popular.value = try {
                ListState.Data(repository.popularManga(1))
            } catch (e: Exception) {
                ListState.Error(errorMessage(e))
            }
        }
    }

    fun loadLatest() {
        viewModelScope.launch {
            _latest.value = ListState.Loading
            _latest.value = try {
                ListState.Data(repository.latestManga(1))
            } catch (e: Exception) {
                ListState.Error(errorMessage(e))
            }
        }
    }

    /** Histórico recente resolvido para obra (título/capa), no máximo 5. */
    fun loadContinueReading() {
        viewModelScope.launch {
            val history = try {
                repository.historyFlow().first().take(5)
            } catch (e: Exception) {
                emptyList()
            }
            if (history.isEmpty()) {
                _continueReading.value = emptyList()
                return@launch
            }
            val items = supervisorScope {
                history.map { entry ->
                    async {
                        runCatching {
                            val (source, id) = parseWorkKey(entry.workKey)
                            val work = placeholderWork(source, id)
                            val (full, _) = if (source == SourceId.ANIMEFIRE) {
                                val (w, eps) = repository.animeDetails(work)
                                w to eps.map { it.number }
                            } else {
                                val (w, chs) = repository.mangaDetails(work)
                                w to chs.map { it.number }
                            }
                            val total = (full.totalChapters.takeIf { it > 0 }
                                ?: 0).toFloat()
                            val fraction = if (total > 0f) {
                                (entry.chapterNumber / total).coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            ContinueItem(
                                work = full,
                                chapterNumber = entry.chapterNumber,
                                chapterTitle = entry.chapterTitle,
                                progressFraction = fraction,
                            )
                        }.getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }
            _continueReading.value = items
        }
    }
}

// ---------------------------------------------------------------------------
// Buscar
// ---------------------------------------------------------------------------

enum class SearchTab { ALL, MANGA, ANIME }

class SearchViewModel(
    private val repository: LibraryRepository,
    private val savedSearchesStore: SavedSearchesStore,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _tab = MutableStateFlow(SearchTab.ALL)
    val tab: StateFlow<SearchTab> = _tab.asStateFlow()

    /** Buscas guardadas, da mais recente à mais antiga. */
    val savedSearches: StateFlow<List<SavedSearch>> =
        savedSearchesStore.savedSearchesFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _results = MutableStateFlow<ListState<Work>>(ListState.Loading)
    val results: StateFlow<ListState<Work>> = _results.asStateFlow()

    /** Géneros presentes nos resultados (ordem alfabética, determinística). */
    private val _genres = MutableStateFlow<List<String>>(emptyList())
    val genres: StateFlow<List<String>> = _genres.asStateFlow()

    private val _selectedGenre = MutableStateFlow<String?>(null)
    val selectedGenre: StateFlow<String?> = _selectedGenre.asStateFlow()

    init {
        loadLatest()
    }

    fun setQuery(value: String) {
        _query.value = value
        _selectedGenre.value = null
        if (value.isBlank()) {
            loadLatest()
        } else {
            search(value)
        }
    }

    fun setTab(tab: SearchTab) {
        _tab.value = tab
        _selectedGenre.value = null
        val currentQuery = _query.value
        if (currentQuery.isBlank()) loadLatest() else search(currentQuery)
    }

    fun setGenre(genre: String?) {
        _selectedGenre.value = genre
    }

    fun retry() {
        val currentQuery = _query.value
        if (currentQuery.isBlank()) loadLatest() else search(currentQuery)
    }

    /** Re-executa uma busca guardada (aba + texto). */
    fun runSavedSearch(search: SavedSearch) {
        _tab.value = if (search.anime) SearchTab.ANIME else SearchTab.MANGA
        setQuery(search.query)
    }

    /**
     * Guarda a busca actual (texto + aba). Nada quando o texto está
     * vazio. A aba "Todas" guarda-se como busca de mangá (o modelo só
     * distingue mangá/anime).
     */
    fun saveCurrentSearch() {
        val currentQuery = _query.value
        if (currentQuery.isBlank()) return
        viewModelScope.launch {
            savedSearchesStore.saveSearch(currentQuery, _tab.value == SearchTab.ANIME)
        }
    }

    fun removeSavedSearch(search: SavedSearch) {
        viewModelScope.launch {
            savedSearchesStore.removeSearch(search.query, search.anime)
        }
    }

    /** Sem texto: últimos lançamentos de mangá + anime. */
    private fun loadLatest() {
        viewModelScope.launch {
            _results.value = ListState.Loading
            _results.value = try {
                val manga = async { repository.latestManga(1) }
                val anime = async { repository.latestAnime(1) }
                val combined = when (_tab.value) {
                    SearchTab.MANGA -> manga.await()
                    SearchTab.ANIME -> anime.await()
                    SearchTab.ALL -> manga.await() + anime.await()
                }
                updateGenres(combined)
                ListState.Data(combined)
            } catch (e: Exception) {
                ListState.Error(errorMessage(e))
            }
        }
    }

    private fun search(query: String) {
        viewModelScope.launch {
            _results.value = ListState.Loading
            _results.value = try {
                // Busca global (1.5.0): searchAllManga agrega TODAS as
                // fontes de mangá ativas, incluindo extensões; o anime
                // continua a vir do searchAnime. A aba "Todas" soma os dois.
                val manga = async { repository.searchAllManga(query, 1) }
                val anime = async { repository.searchAnime(query, 1) }
                val combined = when (_tab.value) {
                    SearchTab.MANGA -> manga.await()
                    SearchTab.ANIME -> anime.await()
                    SearchTab.ALL -> manga.await() + anime.await()
                }
                updateGenres(combined)
                ListState.Data(combined)
            } catch (e: Exception) {
                ListState.Error(errorMessage(e))
            }
        }
    }

    private fun updateGenres(works: List<Work>) {
        _genres.value = works.flatMap { it.genres }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }
}

// ---------------------------------------------------------------------------
// Biblioteca
// ---------------------------------------------------------------------------

data class LibraryStats(
    val total: Int = 0,
    val reading: Int = 0,
    val completed: Int = 0,
    val notStarted: Int = 0,
    val animeCount: Int = 0,
)

enum class LibraryFilter { ALL, MANGA, ANIME }

/**
 * Estado do "Atualizar tudo" da Biblioteca (1.5.0). O progresso é o
 * total de obras a verificar — o [LibraryUpdateChecker] é em lote e
 * não devolve progresso por obra, por isso a tela mostra "A atualizar
 * N obras…" com barra indeterminada até ao fim.
 */
sealed interface UpdateAllState {
    data object Idle : UpdateAllState
    data class Checking(val total: Int) : UpdateAllState
    data class Done(val updates: List<LibraryUpdate>) : UpdateAllState
    data class Error(val message: String) : UpdateAllState
}

class LibraryViewModel(private val repository: LibraryRepository) : ViewModel() {

    val favorites: StateFlow<List<FavoriteEntity>> =
        repository.favoritesFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> =
        repository.historyFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _progressByWork = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progressByWork: StateFlow<Map<String, Float>> = _progressByWork.asStateFlow()

    /** Géneros resolvidos via detalhes (a entidade de favorito não os traz). */
    private val _genresByWork = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val genresByWork: StateFlow<Map<String, List<String>>> = _genresByWork.asStateFlow()

    /** Categorias dinâmicas (tipo → fonte → status → género). */
    private val _categories = MutableStateFlow<List<DynamicCategory>>(emptyList())
    val categories: StateFlow<List<DynamicCategory>> = _categories.asStateFlow()

    private val _filter = MutableStateFlow(LibraryFilter.ALL)
    val filter: StateFlow<LibraryFilter> = _filter.asStateFlow()

    private val _selectedGenre = MutableStateFlow<String?>(null)
    val selectedGenre: StateFlow<String?> = _selectedGenre.asStateFlow()

    private val _showHistory = MutableStateFlow(false)
    val showHistory: StateFlow<Boolean> = _showHistory.asStateFlow()

    val stats: StateFlow<LibraryStats> = combine(favorites, _progressByWork) { favs, progress ->
        var reading = 0
        var completed = 0
        var notStarted = 0
        for (fav in favs) {
            val last = progress[fav.workKey]
            when {
                last == null || last <= 0f -> notStarted++
                fav.totalChapters > 0 && last >= fav.totalChapters -> completed++
                else -> reading++
            }
        }
        LibraryStats(
            total = favs.size,
            reading = reading,
            completed = completed,
            notStarted = notStarted,
            animeCount = favs.count { it.isAnime },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryStats())

    /** Géneros conhecidos, em ordem alfabética determinística. */
    val allGenres: StateFlow<List<String>> = _genresByWork
        .map { genresByWork -> genresByWork.values.flatten().distinct().sorted() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            favorites.collect { favs ->
                refreshProgress(favs)
                resolveGenres(favs)
            }
        }
        viewModelScope.launch {
            combine(favorites, _genresByWork) { _, genres -> genres }
                .collect { genres ->
                    _categories.value = runCatching {
                        DynamicCategories.group(repository, genres)
                    }.getOrDefault(emptyList())
                }
        }
    }

    fun setFilter(filter: LibraryFilter) {
        _filter.value = filter
    }

    fun setGenre(genre: String?) {
        _selectedGenre.value = genre
    }

    fun setShowHistory(show: Boolean) {
        _showHistory.value = show
    }

    // ---------- Atualizar tudo (1.5.0) ----------

    private val _updateState = MutableStateFlow<UpdateAllState>(UpdateAllState.Idle)
    val updateState: StateFlow<UpdateAllState> = _updateState.asStateFlow()

    /** workKey -> capítulos novos (só obras com novidades). */
    private val _updatesByWork = MutableStateFlow<Map<String, Int>>(emptyMap())
    val updatesByWork: StateFlow<Map<String, Int>> = _updatesByWork.asStateFlow()

    /** Verifica capítulos novos em todos os favoritos, via LibraryUpdateChecker. */
    fun checkAllUpdates() {
        val currentUpdate = _updateState.value
        if (currentUpdate is UpdateAllState.Checking) return
        viewModelScope.launch {
            val favs = runCatching {
                repository.favoritesFlow().first()
            }.getOrDefault(emptyList())
            if (favs.isEmpty()) {
                _updatesByWork.value = emptyMap()
                _updateState.value = UpdateAllState.Done(emptyList())
                return@launch
            }
            _updateState.value = UpdateAllState.Checking(favs.size)
            _updateState.value = runCatching {
                LibraryUpdateChecker().checkUpdates(repository)
            }.onSuccess { updates ->
                _updatesByWork.value = updates
                    .filter { it.newChapters > 0 }
                    .associate { LibraryRepository.workKey(it.work) to it.newChapters }
            }.fold(
                onSuccess = { UpdateAllState.Done(it) },
                onFailure = { e -> UpdateAllState.Error(errorMessage(e)) },
            )
        }
    }

    fun clearUpdateState() {
        _updateState.value = UpdateAllState.Idle
    }

    private suspend fun refreshProgress(favs: List<FavoriteEntity>) {
        if (favs.isEmpty()) {
            _progressByWork.value = emptyMap()
            return
        }
        val map = supervisorScope {
            favs.map { fav ->
                async {
                    val progress = runCatching {
                        repository.getProgress(fav.workKey)?.lastRead
                    }.getOrNull()
                    fav.workKey to (progress ?: 0f)
                }
            }.awaitAll().toMap()
        }
        _progressByWork.value = map
    }

    /**
     * Resolve os géneros dos favoritos mais recentes (no máximo 30) para
     * os chips de género — a entidade de favorito não guarda géneros.
     * Falhas de rede são ignoradas aqui; os chips aparecem à medida que
     * os géneros são conhecidos.
     */
    private suspend fun resolveGenres(favs: List<FavoriteEntity>) {
        val pending = favs.take(30).filter { it.workKey !in _genresByWork.value }
        if (pending.isEmpty()) return
        supervisorScope {
            pending.map { fav ->
                async {
                    runCatching {
                        val (source, id) = parseWorkKey(fav.workKey)
                        val work = placeholderWork(source, id)
                        val (full, _) = if (source == SourceId.ANIMEFIRE) {
                            repository.animeDetails(work)
                        } else {
                            repository.mangaDetails(work)
                        }
                        fav.workKey to full.genres
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull().toMap().let { found ->
                if (found.isNotEmpty()) {
                    _genresByWork.value = _genresByWork.value + found
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Anime
// ---------------------------------------------------------------------------

class AnimeViewModel(private val repository: LibraryRepository) : ViewModel() {

    private val _popular = MutableStateFlow<ListState<Work>>(ListState.Loading)
    val popular: StateFlow<ListState<Work>> = _popular.asStateFlow()

    private val _latest = MutableStateFlow<ListState<Work>>(ListState.Loading)
    val latest: StateFlow<ListState<Work>> = _latest.asStateFlow()

    val animeFavorites: StateFlow<List<FavoriteEntity>> =
        repository.animeFavoritesFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _progressByWork = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progressByWork: StateFlow<Map<String, Float>> = _progressByWork.asStateFlow()

    init {
        loadPopular()
        loadLatest()
        viewModelScope.launch {
            animeFavorites.collect { favs ->
                _progressByWork.value = supervisorScope {
                    favs.map { fav ->
                        async {
                            val progress = runCatching {
                                repository.getProgress(fav.workKey)?.lastRead
                            }.getOrNull()
                            fav.workKey to (progress ?: 0f)
                        }
                    }.awaitAll().toMap()
                }
            }
        }
    }

    fun loadPopular() {
        viewModelScope.launch {
            _popular.value = ListState.Loading
            _popular.value = try {
                ListState.Data(repository.popularAnime(1))
            } catch (e: Exception) {
                ListState.Error(errorMessage(e))
            }
        }
    }

    fun loadLatest() {
        viewModelScope.launch {
            _latest.value = ListState.Loading
            _latest.value = try {
                ListState.Data(repository.latestAnime(1))
            } catch (e: Exception) {
                ListState.Error(errorMessage(e))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Detalhes
// ---------------------------------------------------------------------------

sealed interface DetailsState {
    data object Loading : DetailsState
    data class Manga(val work: Work, val chapters: List<Chapter>) : DetailsState
    data class Anime(val work: Work, val episodes: List<Episode>) : DetailsState
    data class Error(val message: String) : DetailsState
    /** O repositório bloqueou conteúdo adulto. */
    data object Blocked : DetailsState
}

class DetailsViewModel(
    private val repository: LibraryRepository,
    private val trackerStore: TrackerStore? = null,
    private val downloadManager: DownloadManager? = null,
) : ViewModel() {

    private val _state = MutableStateFlow<DetailsState>(DetailsState.Loading)
    val state: StateFlow<DetailsState> = _state.asStateFlow()

    private val _isFavorite = MutableStateFlow(false)
    val isFavorite: StateFlow<Boolean> = _isFavorite.asStateFlow()

    private val _progress = MutableStateFlow<Float?>(null)
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    /** "Notificar" é só um toggle local — não há backend de notificações. */
    private val _notifyEnabled = MutableStateFlow(false)
    val notifyEnabled: StateFlow<Boolean> = _notifyEnabled.asStateFlow()

    // ---------- Tracker simples (1.5.0): só IDs + links, sem login ----------

    private val _malId = MutableStateFlow("")
    val malId: StateFlow<String> = _malId.asStateFlow()

    private val _anilistId = MutableStateFlow("")
    val anilistId: StateFlow<String> = _anilistId.asStateFlow()

    /** URL do MAL para o ID atual (null sem ID). Função pura do TrackerStore. */
    val malUrl: StateFlow<String?> = _malId
        .map { id ->
            val clean = id.trim()
            if (clean.isEmpty()) null else malUrl(clean)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** URL do AniList para o ID atual (null sem ID). */
    val anilistUrl: StateFlow<String?> = _anilistId
        .map { id ->
            val clean = id.trim()
            if (clean.isEmpty()) null else anilistUrl(clean)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // ---------- Baixar próximo capítulo (1.5.0) ----------

    /** Mensagem curta do último "Baixar próximo capítulo" (null = nada). */
    private val _downloadMessage = MutableStateFlow<String?>(null)
    val downloadMessage: StateFlow<String?> = _downloadMessage.asStateFlow()

    private var currentWorkKey: String = ""

    fun load(workKey: String) {
        currentWorkKey = workKey
        viewModelScope.launch {
            _state.value = DetailsState.Loading
            _isFavorite.value = runCatching { repository.isFavorite(workKey) }.getOrDefault(false)
            _progress.value = runCatching { repository.getProgress(workKey)?.lastRead }.getOrNull()
            val store = trackerStore
            if (store != null) {
                val ids = runCatching { store.getTrackerIds(workKey) }.getOrNull()
                _malId.value = ids?.malId.orEmpty()
                _anilistId.value = ids?.anilistId.orEmpty()
            }
            _state.value = try {
                val (source, id) = parseWorkKey(workKey)
                val work = placeholderWork(source, id)
                if (source == SourceId.ANIMEFIRE) {
                    val (full, episodes) = repository.animeDetails(work)
                    DetailsState.Anime(full, episodes)
                } else {
                    val (full, chapters) = repository.mangaDetails(work)
                    DetailsState.Manga(full, chapters)
                }
            } catch (e: Exception) {
                if (e.message?.contains("adulto", ignoreCase = true) == true) {
                    DetailsState.Blocked
                } else {
                    DetailsState.Error(errorMessage(e))
                }
            }
        }
    }

    fun toggleFavorite() {
        val currentState = _state.value
        val work = when (currentState) {
            is DetailsState.Manga -> currentState.work
            is DetailsState.Anime -> currentState.work
            else -> return
        }
        viewModelScope.launch {
            val nowFavorite = runCatching { repository.toggleFavorite(work) }.getOrNull()
            if (nowFavorite != null) _isFavorite.value = nowFavorite
        }
    }

    fun toggleNotify() {
        _notifyEnabled.value = !_notifyEnabled.value
    }

    /** Guarda o ID do MyAnimeList desta obra (via TrackerStore; vazio limpa). */
    fun setMalId(value: String) {
        _malId.value = value
        val key = currentWorkKey
        if (key.isEmpty()) return
        viewModelScope.launch {
            runCatching { trackerStore?.setMalId(key, value.trim().ifEmpty { null }) }
        }
    }

    /** Guarda o ID do AniList desta obra (via TrackerStore; vazio limpa). */
    fun setAnilistId(value: String) {
        _anilistId.value = value
        val key = currentWorkKey
        if (key.isEmpty()) return
        viewModelScope.launch {
            runCatching { trackerStore?.setAnilistId(key, value.trim().ifEmpty { null }) }
        }
    }

    /**
     * Põe o próximo capítulo não lido na fila de download, via
     * DownloadManager.enqueueNextChapter(work, chapters, current).
     * Só mangá — o estado Anime não tem capítulos.
     */
    fun downloadNextChapter() {
        val currentState = _state.value
        if (currentState !is DetailsState.Manga) return
        val manager = downloadManager
        if (manager == null) {
            _downloadMessage.value = "Download indisponível neste aparelho."
            return
        }
        val next = nextUnreadChapter()
        if (next == null) {
            _downloadMessage.value = "Não há próximo capítulo para baixar."
            return
        }
        viewModelScope.launch {
            _downloadMessage.value = "A baixar o próximo capítulo…"
            val queued = runCatching {
                // 1.5.0 (integração): NÃO passar `next` como `current` a
                // enqueueNextChapter — esse método baixa o capítulo A
                // SEGUIR ao current, por isso saltava um capítulo.
                // Baixa-se o `next` diretamente.
                if (manager.isDownloaded(manager.chapterKey(currentState.work, next))) {
                    false
                } else {
                    val pages = repository.chapterPages(next)
                    if (pages.isEmpty()) {
                        false
                    } else {
                        manager.enqueueChapter(currentState.work, next, pages)
                        true
                    }
                }
            }.getOrDefault(false)
            _downloadMessage.value = if (queued) {
                "Próximo capítulo na fila de download."
            } else {
                "Não foi possível baixar o próximo capítulo."
            }
        }
    }

    fun clearDownloadMessage() {
        _downloadMessage.value = null
    }

    /** Próximo capítulo/episódio não lido — nunca o já lido. */
    fun nextUnreadChapter(): Chapter? {
        val currentState = _state.value
        if (currentState !is DetailsState.Manga) return null
        val last = _progress.value ?: 0f
        return currentState.chapters
            .filter { it.number > last }
            .minByOrNull { it.number }
            ?: currentState.chapters.maxByOrNull { it.number }
    }

    fun nextUnreadEpisode(): Episode? {
        val currentState = _state.value
        if (currentState !is DetailsState.Anime) return null
        val last = _progress.value ?: 0f
        return currentState.episodes
            .filter { it.number > last }
            .minByOrNull { it.number }
            ?: currentState.episodes.maxByOrNull { it.number }
    }
}

// ---------------------------------------------------------------------------
// Leitor
// ---------------------------------------------------------------------------

sealed interface ReaderState {
    data object Loading : ReaderState
    data class Ready(
        val work: Work,
        val chapters: List<Chapter>,
        val chapter: Chapter,
        val pages: List<String>,
    ) : ReaderState
    data class Error(val message: String) : ReaderState
}

class ReaderViewModel(
    private val repository: LibraryRepository,
    private val settingsStore: SettingsStore,
    /**
     * Context da app para o atalho "Continuar lendo" (opcional: a
     * ReaderScreen ainda não o passa — ver [updateShortcut]. Sem ele
     * o atalho é actualizado pela tela de Detalhes).
     */
    private val appContext: Context? = null,
) : ViewModel() {

    private val _state = MutableStateFlow<ReaderState>(ReaderState.Loading)
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    val settings: StateFlow<Settings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Settings())

    private var currentWorkKey: String = ""
    private var currentChapterId: String = ""
    private var currentTitle: String = ""

    fun load(workKey: String, chapterId: String) {
        currentWorkKey = workKey
        currentChapterId = chapterId
        viewModelScope.launch {
            _state.value = ReaderState.Loading
            _state.value = try {
                val (source, id) = parseWorkKey(workKey)
                val work = placeholderWork(source, id)
                val (full, chapters) = repository.mangaDetails(work)
                val chapter = chapters.firstOrNull { it.id == chapterId }
                    ?: chapters.firstOrNull()
                    ?: throw IllegalStateException("Capítulo não encontrado")
                val pages = repository.chapterPages(chapter)
                repository.updateProgress(workKey, chapter.number)
                repository.recordHistory(workKey, chapter.number, chapter.name)
                currentTitle = full.title
                updateShortcut(chapter)
                ReaderState.Ready(full, chapters, chapter, pages)
            } catch (e: Exception) {
                ReaderState.Error(errorMessage(e))
            }
        }
    }

    fun openChapter(chapter: Chapter) {
        load(currentWorkKey, chapter.id)
    }

    /** Guarda o progresso ao trocar de capítulo dentro do leitor. */
    fun markChapterRead(chapter: Chapter) {
        viewModelScope.launch {
            runCatching {
                repository.updateProgress(currentWorkKey, chapter.number)
                repository.recordHistory(currentWorkKey, chapter.number, chapter.name)
                updateShortcut(chapter)
            }
        }
    }

    /**
     * Actualiza o atalho dinâmico "Continuar lendo" para o capítulo
     * acabado de ler. Sem [appContext] não faz nada — a ReaderScreen
     * precisa de construir o ViewModel com
     * `ReaderViewModel(repository, settingsStore, context.applicationContext)`
     * para isto funcionar dentro do leitor; até lá, o atalho é
     * actualizado na tela de Detalhes ao tocar num capítulo.
     */
    private fun updateShortcut(chapter: Chapter) {
        val context = appContext ?: return
        val title = currentTitle
        if (title.isBlank()) return
        runCatching {
            updateContinueShortcut(context, currentWorkKey, title, chapter.number)
        }
    }
}

// ---------------------------------------------------------------------------
// Feed
// ---------------------------------------------------------------------------

sealed interface FeedState {
    data object Loading : FeedState
    data class Data(val feed: FeedData, val recommendations: List<Work>) : FeedState
    data class Error(val message: String) : FeedState
}

class FeedViewModel(private val repository: LibraryRepository) : ViewModel() {

    private val _state = MutableStateFlow<FeedState>(FeedState.Loading)
    val state: StateFlow<FeedState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = FeedState.Loading
            _state.value = try {
                val feed = FeedRepository().loadFeed(repository)
                val favorites = repository.favoritesFlow().first()
                val favoriteWorks = favorites.map { fav ->
                    val (source, id) = parseWorkKey(fav.workKey)
                    placeholderWork(source, id).copy(title = fav.title, coverUrl = fav.coverUrl)
                }
                val recommendations = recommend(repository, favoriteWorks)
                FeedState.Data(feed, recommendations)
            } catch (e: Exception) {
                FeedState.Error(errorMessage(e))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Estatísticas
// ---------------------------------------------------------------------------

sealed interface StatsState {
    data object Loading : StatsState
    data class Data(val stats: ReadingStats) : StatsState
    data class Error(val message: String) : StatsState
}

class StatsViewModel(private val repository: LibraryRepository) : ViewModel() {

    private val _state = MutableStateFlow<StatsState>(StatsState.Loading)
    val state: StateFlow<StatsState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = StatsState.Loading
            _state.value = try {
                StatsState.Data(StatsRepository.compute(repository))
            } catch (e: Exception) {
                StatsState.Error(errorMessage(e))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Recentes
// ---------------------------------------------------------------------------

sealed interface RecentsState {
    data object Loading : RecentsState
    data class Data(val data: RecentsData) : RecentsState
    data class Error(val message: String) : RecentsState
}

class RecentsViewModel(private val repository: LibraryRepository) : ViewModel() {

    private val _state = MutableStateFlow<RecentsState>(RecentsState.Loading)
    val state: StateFlow<RecentsState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = RecentsState.Loading
            _state.value = try {
                RecentsState.Data(RecentsRepository.recents(repository))
            } catch (e: Exception) {
                RecentsState.Error(errorMessage(e))
            }
        }
    }

    /**
     * Abre o próximo capítulo/episódio de [item]: resolve o id pelo
     * número e chama [onChapter]/[onEpisode]; sem número, sem
     * correspondência ou com falha de rede, abre os detalhes
     * ([onDetails]) — o leitor resolve o próximo não lido lá.
     */
    fun openContinue(
        item: RecentContinue,
        onChapter: (String, String) -> Unit,
        onEpisode: (String, String) -> Unit,
        onDetails: (String) -> Unit,
    ) {
        val target = item.nextChapterNumber
        if (target == null) {
            onDetails(item.workKey)
            return
        }
        viewModelScope.launch {
            val opened = runCatching {
                val (source, id) = parseWorkKey(item.workKey)
                val work = placeholderWork(source, id)
                if (item.isAnime) {
                    val (_, episodes) = repository.animeDetails(work)
                    val episode = episodes.firstOrNull { it.number == target }
                        ?: episodes.filter { it.number > item.lastChapterNumber }
                            .minByOrNull { it.number }
                    if (episode != null) {
                        onEpisode(item.workKey, episode.id)
                        true
                    } else {
                        false
                    }
                } else {
                    val (_, chapters) = repository.mangaDetails(work)
                    val chapter = chapters.firstOrNull { it.number == target }
                        ?: chapters.filter { it.number > item.lastChapterNumber }
                            .minByOrNull { it.number }
                    if (chapter != null) {
                        onChapter(item.workKey, chapter.id)
                        true
                    } else {
                        false
                    }
                }
            }.getOrDefault(false)
            if (!opened) onDetails(item.workKey)
        }
    }
}

// ---------------------------------------------------------------------------
// Ferramentas da biblioteca (mesclar duplicadas + migração de fonte)
// ---------------------------------------------------------------------------

class LibraryToolsViewModel(
    private val repository: LibraryRepository,
    private val mergeManager: MergeManager,
) : ViewModel() {

    /** Favoritos por workKey, para mostrar títulos/fontes nos grupos. */
    private val _favoritesByKey = MutableStateFlow<Map<String, FavoriteEntity>>(emptyMap())
    val favoritesByKey: StateFlow<Map<String, FavoriteEntity>> = _favoritesByKey.asStateFlow()

    private val _duplicates = MutableStateFlow<List<DuplicateGroup>>(emptyList())
    val duplicates: StateFlow<List<DuplicateGroup>> = _duplicates.asStateFlow()

    /** Grupos já mesclados: canónico -> workKeys. */
    val mergedGroups: StateFlow<Map<String, List<String>>> =
        mergeManager.mergedFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // ---------- Migração ----------

    private val _fromSource = MutableStateFlow(SourceId.MANGAFLIX)
    val fromSource: StateFlow<SourceId> = _fromSource.asStateFlow()

    private val _destQuery = MutableStateFlow("")
    val destQuery: StateFlow<String> = _destQuery.asStateFlow()

    private val _destResults = MutableStateFlow<ListState<Work>>(ListState.Data(emptyList()))
    val destResults: StateFlow<ListState<Work>> = _destResults.asStateFlow()

    private val _plan = MutableStateFlow<MigrationPlan?>(null)
    val plan: StateFlow<MigrationPlan?> = _plan.asStateFlow()

    private val _planError = MutableStateFlow<String?>(null)
    val planError: StateFlow<String?> = _planError.asStateFlow()

    private val _migrationMessage = MutableStateFlow<String?>(null)
    val migrationMessage: StateFlow<String?> = _migrationMessage.asStateFlow()

    init {
        refreshDuplicates()
    }

    fun refreshDuplicates() {
        viewModelScope.launch {
            val favorites = runCatching {
                repository.favoritesFlow().first()
            }.getOrDefault(emptyList())
            _favoritesByKey.value = favorites.associateBy { it.workKey }
            _duplicates.value = mergeManager.findDuplicates(favorites)
        }
    }

    fun mergeGroup(group: DuplicateGroup) {
        viewModelScope.launch {
            runCatching {
                mergeManager.merge(group.canonicalWorkKey, group.workKeys - group.canonicalWorkKey)
            }
            refreshDuplicates()
        }
    }

    fun unmerge(workKey: String) {
        viewModelScope.launch {
            runCatching { mergeManager.unmerge(workKey) }
            refreshDuplicates()
        }
    }

    fun setFromSource(source: SourceId) {
        _fromSource.value = source
        _plan.value = null
        _planError.value = null
    }

    fun setDestQuery(value: String) {
        _destQuery.value = value
    }

    /** Busca a obra de destino nas fontes diferentes da origem. */
    fun searchDestination() {
        val query = _destQuery.value
        if (query.isBlank()) return
        val source = _fromSource.value
        viewModelScope.launch {
            _destResults.value = ListState.Loading
            _destResults.value = try {
                val manga = async { repository.searchManga(query, 1) }
                val anime = async { repository.searchAnime(query, 1) }
                val combined = (manga.await() + anime.await())
                    .filter { it.source != source }
                ListState.Data(combined)
            } catch (e: Exception) {
                ListState.Error(errorMessage(e))
            }
        }
    }

    /** Calcula o plano de migração para a obra de destino escolhida. */
    fun selectDestination(work: Work) {
        viewModelScope.launch {
            _planError.value = null
            _plan.value = runCatching {
                MigrationManager.planMigration(repository, _fromSource.value, work)
            }.onFailure { e ->
                _planError.value = errorMessage(e)
            }.getOrNull()
        }
    }

    fun clearPlan() {
        _plan.value = null
        _planError.value = null
    }

    fun clearMigrationMessage() {
        _migrationMessage.value = null
    }

    /**
     * Aplica o plano: copia progresso/histórico e, se [removeSource]
     * for true, remove a origem dos favoritos via
     * [LibraryRepository.removeFavorite]. O `applyMigration` recebe o
     * plano com `removeSource = false` — a remoção é feita aqui para
     * não depender do `toggleFavorite`.
     */
    fun applyMigration(removeSource: Boolean) {
        val currentPlan = _plan.value ?: return
        viewModelScope.launch {
            runCatching {
                MigrationManager.applyMigration(repository, currentPlan.copy(removeSource = false))
                if (removeSource) repository.removeFavorite(currentPlan.fromWorkKey)
            }.onSuccess {
                _migrationMessage.value = if (removeSource) {
                    "Migração aplicada e origem removida dos favoritos."
                } else {
                    "Migração aplicada. A origem continua nos favoritos."
                }
                _plan.value = null
                refreshDuplicates()
            }.onFailure { e ->
                _migrationMessage.value = "Falha ao migrar: ${errorMessage(e)}"
            }
        }
    }
}
