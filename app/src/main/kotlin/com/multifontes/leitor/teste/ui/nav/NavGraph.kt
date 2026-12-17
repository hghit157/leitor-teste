package com.multifontes.leitor.teste.ui.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.settings.SettingsStore
import com.multifontes.leitor.teste.ui.player.PlayerScreen
import com.multifontes.leitor.teste.ui.screens.AnimeScreen
import com.multifontes.leitor.teste.ui.screens.DetailsScreen
import com.multifontes.leitor.teste.ui.screens.ExtensionsScreen
import com.multifontes.leitor.teste.ui.screens.FeedScreen
import com.multifontes.leitor.teste.ui.screens.HomeScreen
import com.multifontes.leitor.teste.ui.screens.LibraryScreen
import com.multifontes.leitor.teste.ui.screens.LibraryToolsScreen
import com.multifontes.leitor.teste.ui.screens.ReaderScreen
import com.multifontes.leitor.teste.ui.screens.RecentsScreen
import com.multifontes.leitor.teste.ui.screens.SearchScreen
import com.multifontes.leitor.teste.ui.screens.SettingsScreen
import com.multifontes.leitor.teste.ui.screens.StatsScreen
import com.multifontes.leitor.teste.ui.viewmodel.parseWorkKey
import com.multifontes.leitor.teste.ui.viewmodel.placeholderWork
import java.net.URLDecoder
import java.net.URLEncoder

/** Rotas do app. Os ids vão codificados (podem conter "/" ou ":"). */
object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val FEED = "feed"
    const val ANIME = "anime"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val RECENTS = "recents"
    const val TOOLS = "library_tools"
    const val EXTENSIONS = "extensions"
    const val DETAILS = "details/{workKey}"
    const val READER = "reader/{workKey}/{chapterId}"
    const val PLAYER = "player/{workKey}/{episodeId}"

    fun details(workKey: String): String =
        "details/${encode(workKey)}"

    fun reader(workKey: String, chapterId: String): String =
        "reader/${encode(workKey)}/${encode(chapterId)}"

    fun player(workKey: String, episodeId: String): String =
        "player/${encode(workKey)}/${encode(episodeId)}"

    fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    fun decode(value: String): String = runCatching {
        URLDecoder.decode(value, Charsets.UTF_8.name())
    }.getOrDefault(value)
}

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val BOTTOM_TABS = listOf(
    BottomTab(Routes.HOME, "Início", Icons.Default.Home),
    BottomTab(Routes.SEARCH, "Buscar", Icons.Default.Search),
    BottomTab(Routes.LIBRARY, "Biblioteca", Icons.Default.LibraryBooks),
    BottomTab(Routes.FEED, "Feed", Icons.Default.RssFeed),
    BottomTab(Routes.ANIME, "Anime", Icons.Default.PlayArrow),
    BottomTab(Routes.SETTINGS, "Ajustes", Icons.Default.Settings),
)

/**
 * Navegação do app: 6 abas na barra inferior (Início, Buscar,
 * Biblioteca, Feed, Anime, Ajustes) + Detalhes, Leitor e Player sem
 * barra; Estatísticas, Recentes e Ferramentas abrem a partir da
 * Biblioteca, também sem barra.
 */
@Composable
fun NavGraph(
    navController: NavHostController,
    repository: LibraryRepository,
    settingsStore: SettingsStore,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = BOTTOM_TABS.any { it.route == currentRoute }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    BOTTOM_TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
                            label = { Text(text = tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    repository = repository,
                    onWorkClick = { work ->
                        navController.navigate(Routes.details(LibraryRepository.workKey(work)))
                    },
                    onChapterClick = { work, chapterNumber ->
                        // "Continuar lendo": abre os detalhes; o capítulo
                        // exato é escolhido lá (próximo não lido).
                        navController.navigate(Routes.details(LibraryRepository.workKey(work)))
                    },
                )
            }
            composable(Routes.SEARCH) {
                SearchScreen(
                    repository = repository,
                    onWorkClick = { work ->
                        navController.navigate(Routes.details(LibraryRepository.workKey(work)))
                    },
                )
            }
            composable(Routes.LIBRARY) {
                LibraryScreen(
                    repository = repository,
                    onWorkClick = { workKey ->
                        navController.navigate(Routes.details(workKey))
                    },
                    onStatsClick = { navController.navigate(Routes.STATS) },
                    onRecentsClick = { navController.navigate(Routes.RECENTS) },
                    onToolsClick = { navController.navigate(Routes.TOOLS) },
                )
            }
            composable(Routes.FEED) {
                FeedScreen(
                    repository = repository,
                    onWorkClick = { work ->
                        navController.navigate(Routes.details(LibraryRepository.workKey(work)))
                    },
                )
            }
            composable(Routes.STATS) {
                StatsScreen(
                    repository = repository,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.RECENTS) {
                RecentsScreen(
                    repository = repository,
                    onWorkClick = { workKey ->
                        navController.navigate(Routes.details(workKey))
                    },
                    onChapterClick = { workKey, chapterId ->
                        navController.navigate(Routes.reader(workKey, chapterId))
                    },
                    onEpisodeClick = { workKey, episodeId ->
                        navController.navigate(Routes.player(workKey, episodeId))
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.TOOLS) {
                LibraryToolsScreen(
                    repository = repository,
                    onWorkClick = { workKey ->
                        navController.navigate(Routes.details(workKey))
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.ANIME) {
                AnimeScreen(
                    repository = repository,
                    onWorkClick = { work ->
                        navController.navigate(Routes.details(LibraryRepository.workKey(work)))
                    },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    repository = repository,
                    settingsStore = settingsStore,
                    onExtensionsClick = { navController.navigate(Routes.EXTENSIONS) },
                )
            }
            composable(Routes.EXTENSIONS) {
                ExtensionsScreen(
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = Routes.DETAILS,
                arguments = listOf(navArgument("workKey") { type = NavType.StringType }),
            ) { entry ->
                val workKey = Routes.decode(entry.arguments?.getString("workKey").orEmpty())
                DetailsScreen(
                    workKey = workKey,
                    repository = repository,
                    onBack = { navController.popBackStack() },
                    onChapterClick = { key, chapter ->
                        navController.navigate(Routes.reader(key, chapter.id))
                    },
                    onEpisodeClick = { key, episode ->
                        navController.navigate(Routes.player(key, episode.id))
                    },
                )
            }
            composable(
                route = Routes.READER,
                arguments = listOf(
                    navArgument("workKey") { type = NavType.StringType },
                    navArgument("chapterId") { type = NavType.StringType },
                ),
            ) { entry ->
                val workKey = Routes.decode(entry.arguments?.getString("workKey").orEmpty())
                val chapterId = Routes.decode(entry.arguments?.getString("chapterId").orEmpty())
                ReaderScreen(
                    workKey = workKey,
                    chapterId = chapterId,
                    repository = repository,
                    settingsStore = settingsStore,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = Routes.PLAYER,
                arguments = listOf(
                    navArgument("workKey") { type = NavType.StringType },
                    navArgument("episodeId") { type = NavType.StringType },
                ),
            ) { entry ->
                val workKey = Routes.decode(entry.arguments?.getString("workKey").orEmpty())
                val episodeId = Routes.decode(entry.arguments?.getString("episodeId").orEmpty())
                PlayerDestination(
                    workKey = workKey,
                    episodeId = episodeId,
                    repository = repository,
                    onBack = { navController.popBackStack() },
                    onEpisodeChange = { episode ->
                        navController.navigate(Routes.player(workKey, episode.id)) {
                            popUpTo(Routes.PLAYER) { inclusive = true }
                        }
                    },
                )
            }
        }
    }
}

/**
 * Rota do player: resolve a obra e a lista de episódios via
 * repository.animeDetails(work) e delega para o PlayerScreen
 * (ui/player/PlayerScreen, construído por outro agente).
 */
@Composable
private fun PlayerDestination(
    workKey: String,
    episodeId: String,
    repository: LibraryRepository,
    onBack: () -> Unit,
    onEpisodeChange: (com.multifontes.leitor.teste.model.Episode) -> Unit,
) {
    var work by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<com.multifontes.leitor.teste.model.Work?>(null) }
    var episodes by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<com.multifontes.leitor.teste.model.Episode>>(emptyList()) }
    var error by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var reloadTick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }

    androidx.compose.runtime.LaunchedEffect(workKey, reloadTick) {
        error = null
        runCatching {
            val (source, id) = parseWorkKey(workKey)
            repository.animeDetails(placeholderWork(source, id))
        }.onSuccess { (full, list) ->
            work = full
            episodes = list
        }.onFailure { e ->
            error = e.message ?: "Falha ao carregar o anime."
        }
    }

    val currentWork = work
    val currentEpisode = episodes.firstOrNull { it.id == episodeId }
    when {
        error != null -> com.multifontes.leitor.teste.ui.components.ErrorState(
            message = "Não foi possível carregar o episódio: $error",
            onRetry = { reloadTick++ },
            modifier = Modifier.padding(16.dp),
        )
        currentWork != null && currentEpisode != null -> PlayerScreen(
            work = currentWork,
            episode = currentEpisode,
            episodes = episodes,
            repository = repository,
            onBack = onBack,
            onEpisodeChange = onEpisodeChange,
        )
        else -> com.multifontes.leitor.teste.ui.components.LoadingState()
    }
}
