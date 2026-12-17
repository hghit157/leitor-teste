// Registo das fontes de mangá ativas (v1): embutidas + extensões.
//
// Junta as fontes embutidas (MangaFlix e Manhastro, sempre ativas,
// marcadas builtIn e não desinstaláveis) com as GenericApiSource
// das extensões ATIVADAS. O mapa em memória é preenchido por
// [refresh] (a UI chama-o ao arrancar e quando o utilizador muda as
// extensões); enquanto não for chamado, só existem as embutidas —
// o repositório nunca fica sem fontes por a UI ainda não ter
// refrescado. As fontes embutidas ficam sempre PRIMEIRO nas listas.
//
// O LibraryRepository lê este registo (sem Context): é assim que
// popular/latest/search incluem as extensões e details()/pages()
// resolvem uma obra/capítulo de extensão. Se uma extensão for
// desinstalada ou desativada depois de refrescado, o mapa fica
// desatualizado até ao próximo refresh — a UI deve chamar refresh
// ao voltar às telas de catálogo (e o repositório trata a fonte em
// falta como erro claro, não como crash).
package com.multifontes.leitor.teste.data.extensions

import android.content.Context
import com.multifontes.leitor.teste.data.api.MangaSource
import com.multifontes.leitor.teste.data.api.Sources
import com.multifontes.leitor.teste.model.Chapter
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work

object ExtensionRegistry {

    /**
     * Fontes de extensão ativas em memória (chave: id da extensão).
     * Trocado por inteiro em [refresh], por isso a leitura é segura
     * sem sincronização extra.
     */
    @Volatile
    private var extensionSources: Map<String, GenericApiSource> = emptyMap()

    /** Fontes de extensão ativas (sem as embutidas). */
    fun activeExtensionSources(): List<MangaSource> =
        extensionSources.values.toList()

    /** Todas as fontes de mangá ativas: embutidas primeiro, extensões depois. */
    fun activeMangaSources(): List<MangaSource> =
        Sources.mangaSources + activeExtensionSources()

    /** Fonte de uma extensão pelo id dela (null quando não está ativa). */
    fun sourceForExtensionId(extensionId: String): GenericApiSource? =
        extensionSources[extensionId]

    /** Fonte de uma obra de extensão (pelo prefixo "<extensão>::" do Work.id). */
    fun sourceForWork(work: Work): GenericApiSource? {
        if (work.source != SourceId.EXTENSION) return null
        val extensionId = GenericApiSource.extensionIdOf(work.id)
        if (extensionId.isEmpty()) return null
        return extensionSources[extensionId]
    }

    /** Fonte de um capítulo de extensão (pelo Work.id composto em Chapter.workId). */
    fun sourceForChapter(chapter: Chapter): GenericApiSource? {
        if (chapter.source != SourceId.EXTENSION) return null
        val extensionId = GenericApiSource.extensionIdOf(chapter.workId)
        if (extensionId.isEmpty()) return null
        return extensionSources[extensionId]
    }

    /**
     * Redescobre as extensões instaladas e reativa só as que estão
     * ativadas no ExtensionStore. A UI chama isto ao arrancar o app
     * e depois de ativar/desativar/instalar/desinstalar uma extensão.
     * Nunca lança: sem extensões, o mapa fica vazio e as embutidas
     * continuam a funcionar.
     */
    suspend fun refresh(context: Context) {
        val store = ExtensionStore(context)
        val enabled = runCatching { store.enabledPackagesNow() }
            .getOrDefault(emptySet())
        val discovered = runCatching { ExtensionDiscovery.discover(context) }
            .getOrDefault(emptyList())
        val active = mutableMapOf<String, GenericApiSource>()
        for (manifest in discovered) {
            if (manifest.packageName !in enabled) continue
            if (manifest.id in active) continue
            active[manifest.id] = GenericApiSource(manifest)
        }
        extensionSources = active
    }

    /**
     * Estado de todas as extensões conhecidas: embutidas primeiro,
     * depois as de APK descobertas (instaladas). Uma extensão
     * desativada aparece com enabled = false; uma desinstalada não
     * aparece (a descoberta só vê o que está instalado).
     */
    suspend fun extensionInfos(context: Context): List<ExtensionInfo> {
        val store = ExtensionStore(context)
        val enabled = runCatching { store.enabledPackagesNow() }
            .getOrDefault(emptySet())
        val discovered = runCatching { ExtensionDiscovery.discover(context) }
            .getOrDefault(emptyList())
        val infos = builtInInfos().toMutableList()
        val seen = HashSet<String>()
        for (manifest in discovered) {
            if (!seen.add(manifest.id)) continue
            infos += ExtensionInfo(
                manifest = manifest,
                installed = true,
                enabled = manifest.packageName in enabled,
                builtIn = false,
            )
        }
        return infos
    }

    /** Infos das fontes embutidas (manifestos sintéticos, sempre ativas). */
    fun builtInInfos(): List<ExtensionInfo> = listOf(
        ExtensionInfo(
            manifest = ExtensionManifest(
                id = "mangaflix",
                name = "MangaFlix",
                language = "pt-BR",
                version = "embutida",
                versionCode = 1,
                packageName = "com.multifontes.leitor.teste",
                baseUrl = "https://api.mangaflix.net/v1",
            ),
            installed = true,
            enabled = true,
            builtIn = true,
        ),
        ExtensionInfo(
            manifest = ExtensionManifest(
                id = "manhastro",
                name = "Manhastro",
                language = "pt-BR",
                version = "embutida",
                versionCode = 1,
                packageName = "com.multifontes.leitor.teste",
                baseUrl = "https://api.manhastro.net",
            ),
            installed = true,
            enabled = true,
            builtIn = true,
        ),
    )
}
