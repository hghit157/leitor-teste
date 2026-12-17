package com.multifontes.leitor.teste

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.multifontes.leitor.teste.data.extensions.ExtensionRegistry
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.data.settings.Settings
import com.multifontes.leitor.teste.data.settings.SettingsStore
import com.multifontes.leitor.teste.ui.settings.ThemeMode
import com.multifontes.leitor.teste.ui.settings.accentEnum
import com.multifontes.leitor.teste.ui.settings.themeModeEnum
import com.multifontes.leitor.teste.db.DatabaseProvider
import com.multifontes.leitor.teste.ui.nav.NavGraph
import com.multifontes.leitor.teste.ui.nav.Routes
import com.multifontes.leitor.teste.ui.theme.TesteTheme
import com.multifontes.leitor.teste.ui.viewmodel.parseWorkKey
import com.multifontes.leitor.teste.ui.viewmodel.placeholderWork

/**
 * Activity única do app teste "Otaku Life Teste" (1.4.0).
 *
 * Aplica o locale dos Ajustes, recolhe as preferências (tema, destaque,
 * preto absoluto) e monta o NavGraph com o repositório.
 *
 * Atalho "Continuar lendo" (1.4.0, função 6): o atalho dinâmico abre o
 * app com extras no Intent de arranque —
 * [EXTRA_WORK_KEY] ("FONTE:id"), [EXTRA_CHAPTER_ID] (id opaco do
 * capítulo) e [EXTRA_CHAPTER_NUMBER] (Float). Se vier o id do capítulo,
 * ele ganha e navega direto para o leitor; se vier só o número, o id é
 * resolvido via `repository.mangaDetails` (capítulo com
 * `number == EXTRA_CHAPTER_NUMBER`); se não resolver, abre os detalhes
 * da obra; sem extras, abre a tela inicial normal.
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_WORK_KEY = "com.multifontes.leitor.teste.EXTRA_WORK_KEY"
        const val EXTRA_CHAPTER_ID = "com.multifontes.leitor.teste.EXTRA_CHAPTER_ID"
        const val EXTRA_CHAPTER_NUMBER = "com.multifontes.leitor.teste.EXTRA_CHAPTER_NUMBER"
    }

    private lateinit var settingsStore: SettingsStore

    override fun attachBaseContext(newBase: Context) {
        settingsStore = SettingsStore(newBase)
        super.attachBaseContext(settingsStore.localeContext(newBase))
    }

    override fun onResume() {
        super.onResume()
        // 1.5.0: redescobrir as extensões sempre que o app volta ao
        // primeiro plano — apanha instalações/desinstalações feitas
        // no instalador do sistema enquanto o app estava em segundo
        // plano. Sem isto as extensões só entravam nas listas depois
        // de um toggle na tela de Extensões. Falha silenciosa: o app
        // continua só com as fontes embutidas.
        lifecycleScope.launch {
            runCatching { ExtensionRegistry.refresh(applicationContext) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = LibraryRepository(DatabaseProvider.get(this).libraryDao())
        val shortcutWorkKey = intent.getStringExtra(EXTRA_WORK_KEY)
        val shortcutChapterId = intent.getStringExtra(EXTRA_CHAPTER_ID)
        val shortcutChapterNumber =
            if (intent.hasExtra(EXTRA_CHAPTER_NUMBER)) {
                intent.getFloatExtra(EXTRA_CHAPTER_NUMBER, Float.NaN)
            } else {
                null
            }
        setContent {
            val settings by settingsStore.settings.collectAsState(initial = Settings())
            val darkTheme = when (settings.themeModeEnum) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            TesteTheme(
                darkTheme = darkTheme,
                pureBlack = settings.pureBlack,
                accent = settings.accentEnum,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val navController = rememberNavController()
                    NavGraph(
                        navController = navController,
                        repository = repository,
                        settingsStore = settingsStore,
                    )
                    // Atalho "Continuar lendo": navega depois da primeira
                    // composição, quando o NavHost já existe. Sem extras,
                    // não faz nada — fica na tela inicial.
                    LaunchedEffect(Unit) {
                        val workKey = shortcutWorkKey
                        if (workKey.isNullOrBlank()) return@LaunchedEffect
                        if (!shortcutChapterId.isNullOrBlank()) {
                            navController.navigate(Routes.reader(workKey, shortcutChapterId))
                            return@LaunchedEffect
                        }
                        val number = shortcutChapterNumber
                        if (number != null && !number.isNaN()) {
                            val resolvedId = runCatching {
                                val (source, id) = parseWorkKey(workKey)
                                val (_, chapters) = repository.mangaDetails(placeholderWork(source, id))
                                chapters.firstOrNull { it.number == number }?.id
                            }.getOrNull()
                            if (resolvedId != null) {
                                navController.navigate(Routes.reader(workKey, resolvedId))
                            } else {
                                navController.navigate(Routes.details(workKey))
                            }
                        } else {
                            navController.navigate(Routes.details(workKey))
                        }
                    }
                }
            }
        }
    }
}
