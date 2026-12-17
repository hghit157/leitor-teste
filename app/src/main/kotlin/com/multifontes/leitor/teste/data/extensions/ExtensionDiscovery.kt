// Descoberta de extensões instaladas (v1) — SEM QUERY_ALL_PACKAGES.
//
// Mecanismo: a extensão declara no manifest dela um Service com um
// intent-filter de ação ExtensionManifest.ACTION_EXTENSION_SOURCE
// ("com.multifontes.leitor.teste.EXTENSION_SOURCE") e os campos do
// manifesto em meta-data (ver docs/extensions-v1.md). O host usa
// PackageManager.queryIntentServices com GET_META_DATA e lê os
// meta-data de cada ResolveInfo. A visibilidade do pacote é dada
// pelo bloco <queries> no AndroidManifest do host — é ele que torna
// estes Services visíveis a partir do Android 11 sem a permissão
// sensível QUERY_ALL_PACKAGES (que este app NÃO usa nem pede).
//
// Escolha documentada: queryIntentServices (e não
// queryIntentActivities), porque uma fonte é um serviço sem UI —
// a extensão não precisa de Activity nenhuma para ser fonte.
//
// LIMITAÇÃO DOCUMENTADA: a descoberta depende de o sistema devolver
// os meta-data do Service com a flag GET_META_DATA. Se um aparelho
// ou ROM não os devolver (metaData null ou sem as chaves), a
// extensão não aparece — este código NÃO inventa manifesto nenhum:
// entradas sem id, nome ou baseUrl válidos, ou com type diferente
// de "MANGA_API", são ignoradas em silêncio. Também só são
// descobertas extensões INSTALADAS; um APK desinstalado some da
// lista (é o comportamento esperado: desinstalar = sumir).
package com.multifontes.leitor.teste.data.extensions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle

object ExtensionDiscovery {

    /** Ação que a extensão declara (igual a ExtensionManifest.ACTION_EXTENSION_SOURCE). */
    const val ACTION_EXTENSION_SOURCE = ExtensionManifest.ACTION_EXTENSION_SOURCE

    /**
     * Descobre as extensões instaladas e devolve os manifestos
     * válidos (um por Service declarado). Lista vazia quando não há
     * nenhuma — nunca lança por falha de leitura do PackageManager.
     */
    fun discover(context: Context): List<ExtensionManifest> {
        val intent = Intent(ACTION_EXTENSION_SOURCE)
        val resolved = runCatching {
            context.packageManager.queryIntentServices(intent, PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())
        val manifests = mutableListOf<ExtensionManifest>()
        for (info in resolved) {
            val serviceInfo = info.serviceInfo ?: continue
            val meta = serviceInfo.metaData ?: continue
            val manifest = manifestFromMetaData(serviceInfo.packageName, meta) ?: continue
            manifests += manifest
        }
        // Um pacote pode declarar o Service mais do que uma vez; o id
        // da extensão é a chave — fica só a primeira ocorrência.
        val seen = HashSet<String>()
        return manifests.filter { seen.add(it.id) }
    }

    /**
     * Lê um manifesto a partir dos meta-data de um Service. Null
     * quando faltar um campo obrigatório (id, name ou baseUrl) ou o
     * type não for "MANGA_API" — a entrada é ignorada, não corrigida.
     */
    fun manifestFromMetaData(packageName: String, meta: Bundle): ExtensionManifest? {
        val id = meta.getString("ext_id")?.trim().orEmpty()
        val name = meta.getString("ext_name")?.trim().orEmpty()
        val baseUrl = meta.getString("ext_base_url")?.trim().orEmpty()
        if (id.isEmpty() || name.isEmpty() || baseUrl.isEmpty()) return null
        val type = meta.getString("ext_type")?.trim().orEmpty()
        if (type.isNotEmpty() && type != ExtensionManifest.TYPE_MANGA_API) return null
        return ExtensionManifest(
            id = id,
            name = name,
            language = meta.getString("ext_language")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "pt-BR",
            version = meta.getString("ext_version")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "1.0",
            versionCode = meta.getInt("ext_version_code", 1),
            packageName = packageName,
            type = ExtensionManifest.TYPE_MANGA_API,
            baseUrl = baseUrl,
            popularPath = meta.getString("ext_popular")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "/popular",
            latestPath = meta.getString("ext_latest")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "/latest",
            searchPath = meta.getString("ext_search")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "/search",
            detailsPath = meta.getString("ext_details")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "/details/{id}",
            pagesPath = meta.getString("ext_pages")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "/pages/{chapterId}",
        )
    }
}
