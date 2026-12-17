// Normalização dos ids de obra entre o backup .tachibk e as APIs.
//
// O backup guarda a URL/caminho da obra no site (campo 2 da obra), mas cada
// details() espera o id próprio da fonte — e cada fonte usa um formato
// diferente (confirmado no código e ao vivo em 14/12/2026, contra o backup
// "teste ia_sem_duplicados_2026-12-12.tachibk", 272 obras):
//   MangaFlix:  /br/manga/<hex 24>   -> <hex>
//   Manhastro:  /manga/<num>         -> <num>
//   AnimeFire:  o id opaco já é o id da API (não se toca).
//
// Há dois lados da correção e os dois usam isto:
//  - importação (BackupManager): o Work importado já nasce com o id da API
//    e detailUrl = caminho do backup (preservado);
//  - favoritos JÁ importados (com o id errado guardado): a chave guardada
//    ("FONTE:id") NÃO muda — a normalização acontece só no momento da
//    chamada à API (DetailsScreen), para não duplicar favoritos nem
//    precisar de migração de banco.
package com.multifontes.leitor.teste.data.api

import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work

object WorkIdNormalizer {

    /**
     * Id da API a partir do id guardado (id nu ou caminho/URL do site).
     * Quando o formato não é reconhecido, devolve o valor como está —
     * nunca inventa um id.
     */
    fun normalizeId(source: SourceId, rawId: String): String {
        val raw = rawId.trim()
        if (raw.isEmpty()) return raw
        val path = pathOf(raw)
        if (path.isEmpty()) return raw
        return when (source) {
            // /br/manga/<hex> — o último segmento já é o id da API.
            SourceId.MANGAFLIX -> lastSegment(path)
            // /manga/<num> — só vale quando o segmento é numérico.
            SourceId.MANHASTRO -> lastSegment(path).takeIf { it.all(Char::isDigit) } ?: raw
            // AnimeFire: o id opaco já é o id da API.
            SourceId.ANIMEFIRE -> raw
            // Extensão v1: o id já é "<extensão>::<remoto>", não se toca.
            SourceId.EXTENSION -> raw
        }
    }

    /** Work com o id normalizado para a API; detailUrl e o resto intactos. */
    fun normalizeWork(work: Work): Work {
        val normalized = normalizeId(work.source, work.id)
        return if (normalized == work.id) work else work.copy(id = normalized)
    }

    /** URL completa -> caminho (sem query/fragmento nem "/" final); caminho nu passa como está. */
    private fun pathOf(raw: String): String {
        var path = raw
        val schemeIdx = path.indexOf("://")
        if (schemeIdx >= 0) {
            val afterHost = path.substring(schemeIdx + 3).substringAfter("/", "")
            if (afterHost.isEmpty()) return ""
            path = "/$afterHost"
        }
        return path.substringBefore("?").substringBefore("#").trimEnd('/')
    }

    private fun lastSegment(path: String): String =
        path.substringAfterLast("/")
}
