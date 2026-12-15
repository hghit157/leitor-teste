// Configuração do servidor WebDAV para sincronização entre aparelhos
// (função 4 da 1.4.0). Inspirado no modelo do MihonSY (canais separados
// para progresso, histórico e bookmarks por página, via WebDAV) e no
// SyncYomi (GPL-2.0) — ver secção 3.4 do relatório de pesquisa em
// ~/workspace/research_notes/apps-leitor-manga-anime-exemplos-20261215-1628/report.md.
// Só a ideia foi copiada; nenhum código desses projetos foi reutilizado.
//
// LIMITAÇÃO DE SEGURANÇA (documentada a pedido): a senha fica guardada
// como texto simples no DataStore, igual ao padrão de preferências do
// projeto. Não há EncryptedSharedPreferences/DataStore cifrado nesta
// base. Quem usar um WebDAV público/partilhado deve criar um usuário
// só para o sync, com acesso só à pasta do ficheiro.
package com.multifontes.leitor.teste.data.sync

/** Nome do ficheiro de sync no servidor WebDAV. */
const val SYNC_FILE_NAME = "otaku-life-teste-sync.json"

/** Versão atual do formato do payload de sync. */
const val SYNC_PAYLOAD_VERSION = 1

/**
 * Configuração do WebDAV, persistida no DataStore "webdav"
 * (ver [WebDavStore]). `url` é a base do servidor, ex.:
 * "https://dav.exemplo.com/otaku-life" — o ficheiro de sync
 * ([SYNC_FILE_NAME]) fica dentro dessa pasta.
 */
data class WebDavConfig(
    val url: String,
    val username: String,
    val password: String,
    val autoSync: Boolean = false
)
