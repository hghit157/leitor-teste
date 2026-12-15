package com.multifontes.leitor.teste

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.multifontes.leitor.teste.ui.theme.TesteTheme

/**
 * Activity única do app teste "Otaku Life Teste" (1.3.4.1).
 *
 * Aplica o locale dos Ajustes, recolhe as preferências (tema, destaque,
 * preto absoluto) e monta o NavGraph com o repositório.
 */
class MainActivity : ComponentActivity() {

    private lateinit var settingsStore: SettingsStore

    override fun attachBaseContext(newBase: Context) {
        settingsStore = SettingsStore(newBase)
        super.attachBaseContext(settingsStore.localeContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = LibraryRepository(DatabaseProvider.get(this).libraryDao())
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
                }
            }
        }
    }
}
