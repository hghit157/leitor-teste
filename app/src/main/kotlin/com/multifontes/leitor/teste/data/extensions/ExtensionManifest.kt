// Sistema de extensões v1 — formato PRÓPRIO do Otaku Life Teste.
// NÃO é compatível com o extensions-lib do Mihon/Tachiyomi nem com
// extensões .apk do Tachiyomi/Komikku: o host nunca executa código da
// extensão. A extensão é só um APK instalado que DECLARA (no manifest
// dela) os dados de uma fonte de API genérica; o host lê essa
// declaração via PackageManager e fala com a API por HTTP, com o seu
// próprio OkHttp. Ver docs/extensions-v1.md para o formato completo.
package com.multifontes.leitor.teste.data.extensions

import kotlinx.serialization.Serializable

/**
 * Manifesto de uma fonte de extensão (formato v1).
 *
 * Campos obrigatórios: [id], [name], [packageName], [baseUrl].
 * Os caminhos de endpoint são opcionais e têm defaults documentados
 * (relativos ao [baseUrl], sem "/" final no baseUrl):
 * - [popularPath]: GET {baseUrl}/popular (default "/popular")
 * - [latestPath]: GET {baseUrl}/latest (default "/latest")
 * - [searchPath]: GET {baseUrl}/search?q={texto} (default "/search")
 * - [detailsPath]: GET {baseUrl}/details/{id} (default "/details/{id}")
 * - [pagesPath]: GET {baseUrl}/pages/{chapterId} (default "/pages/{chapterId}")
 *
 * [type] é sempre "MANGA_API" nesta v1 — não há fontes de anime por
 * extensão. [language] é o idioma do catálogo (ex. "pt-BR").
 */
@Serializable
data class ExtensionManifest(
    val id: String,
    val name: String,
    val language: String = "pt-BR",
    val version: String = "1.0",
    val versionCode: Int = 1,
    val packageName: String,
    val type: String = TYPE_MANGA_API,
    val baseUrl: String,
    val popularPath: String = "/popular",
    val latestPath: String = "/latest",
    val searchPath: String = "/search",
    val detailsPath: String = "/details/{id}",
    val pagesPath: String = "/pages/{chapterId}",
) {
    companion object {
        /** Único tipo de extensão da v1: fonte de mangá/manhwa por API. */
        const val TYPE_MANGA_API = "MANGA_API"

        /**
         * Ação do intent-filter que a extensão declara no manifest dela
         * (num Service). O host descobre extensões com
         * PackageManager.queryIntentServices — sem QUERY_ALL_PACKAGES.
         */
        const val ACTION_EXTENSION_SOURCE =
            "com.multifontes.leitor.teste.EXTENSION_SOURCE"

        /** Prefixo das chaves de meta-data no manifest da extensão. */
        const val META_PREFIX = "ext_"
    }

    /** Base sem "/" final, para os endpoints não ganharem "//". */
    fun cleanBaseUrl(): String = baseUrl.trimEnd('/')

    /** URL completa de um caminho de endpoint (ex. "/popular"). */
    fun endpointUrl(path: String): String {
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return cleanBaseUrl() + cleanPath
    }
}
