// Estado de uma extensão descoberta pelo host (v1).
package com.multifontes.leitor.teste.data.extensions

/**
 * Uma extensão conhecida pelo host: o manifesto declarado por ela
 * (ou um manifesto sintético, no caso das embutidas), se está
 * instalada, se está ativada e se é embutida no app.
 *
 * As embutidas (MangaFlix e Manhastro) têm [builtIn] = true e
 * [installed] = true sempre — não se desinstalam nem se desativam.
 * Uma extensão de APK tem [builtIn] = false; [installed] = true
 * significa que o PackageManager a encontrou (um APK desinstalado
 * deixa de aparecer na descoberta e, por isso, nunca chega aqui
 * como installed = false — o campo existe para a UI distinguir as
 * embutidas das de APK sem ler o manifesto).
 */
data class ExtensionInfo(
    val manifest: ExtensionManifest,
    val installed: Boolean,
    val enabled: Boolean,
    val builtIn: Boolean,
)
