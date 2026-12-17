// Intents do sistema para instalar/desinstalar extensões (v1).
//
// Desinstalar é abrir o desinstalador do sistema — o host nunca
// apaga um APK sozinho. Instalar é abrir o instalador do sistema
// a partir de um APK escolhido/baixado (ACTION_VIEW com o MIME de
// pacote). O utilizador confirma tudo no sistema; o host só abre
// a tela certa.
//
// LIMITAÇÃO DOCUMENTADA: o FileProvider NÃO está configurado nesta
// v1. Um Uri `file://` não passa no instalador a partir do Android
// 7; a UI deve entregar aqui um Uri `content://` — na prática, o
// Uri devolvido pelo seletor de ficheiros do sistema
// (ACTION_GET_CONTENT / Storage Access Framework) quando o
// utilizador escolhe o APK. Se um dia for preciso instalar a
// partir de um ficheiro interno do app, é preciso declarar o
// FileProvider no manifest e trocar o Uri — ver docs/extensions-v1.md.
package com.multifontes.leitor.teste.data.extensions

import android.content.Intent
import android.net.Uri

object ExtensionIntents {

    /** Intent para o desinstalador do sistema de um pacote instalado. */
    fun uninstallIntent(packageName: String): Intent =
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))

    /**
     * Intent para o instalador do sistema a partir de um APK.
     * O [apkUri] tem de ser um Uri `content://` (ex. do seletor de
     * ficheiros do sistema) — ver o comentário no topo do ficheiro.
     */
    fun installApkIntent(apkUri: Uri): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
