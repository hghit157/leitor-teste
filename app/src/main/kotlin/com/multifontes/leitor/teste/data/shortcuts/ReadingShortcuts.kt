// Atalhos dinâmicos na home (função 6c da 1.4.0 — atalhos dinâmicos do
// TachiyomiJ2K; ver report.md §1.4 e §5.5): "Continuar lendo" abre o
// último capítulo lido directamente da home do Android.
//
// NÃO existe deep link no app hoje (não há `otakulifeteste://...` nem
// intent-filter na MainActivity), por isso o atalho abre a MainActivity
// com extras no Intent. A MainActivity (outro agente) tem de ler estes
// extras no `onCreate`/`onNewIntent` e navegar para
// `Routes.reader(workKey, chapterId)` — ou, quando só vier o número do
// capítulo, resolver o id via `repository.mangaDetails(work)` (capítulo
// com `number == EXTRA_CHAPTER_NUMBER`) e só depois navegar; se não
// resolver, abrir os detalhes da obra.
//
// Extras exactos (nomes a usar nos dois lados — NÃO mudar sem mudar
// aqui e na MainActivity):
// - EXTRA_WORK_KEY (String): "FONTE:id", ex. "MANGAFLIX:6513a5c4...".
// - EXTRA_CHAPTER_ID (String): id opaco do capítulo (o `Chapter.id`
//   que o `Routes.reader` espera). Só vem quando quem cria o atalho
//   conhece o id (ex.: a tela de Detalhes).
// - EXTRA_CHAPTER_NUMBER (Float): número do capítulo (ex.: 42f).
//   É o que `updateContinueShortcut(workKey, title, chapterNumber)`
//   grava — o caminho normal, porque o progresso/histórico só guardam
//   o número, não o id. Quando os dois extras existirem, o
//   EXTRA_CHAPTER_ID ganha.
package com.multifontes.leitor.teste.data.shortcuts

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import com.multifontes.leitor.teste.MainActivity

/** Chave da obra no Intent do atalho ("FONTE:id"). */
const val EXTRA_WORK_KEY: String = "com.multifontes.leitor.teste.EXTRA_WORK_KEY"

/** Id opaco do capítulo no Intent do atalho (ver cabeçalho do ficheiro). */
const val EXTRA_CHAPTER_ID: String = "com.multifontes.leitor.teste.EXTRA_CHAPTER_ID"

/** Número do capítulo no Intent do atalho (ver cabeçalho do ficheiro). */
const val EXTRA_CHAPTER_NUMBER: String = "com.multifontes.leitor.teste.EXTRA_CHAPTER_NUMBER"

/** Id único do atalho dinâmico "Continuar lendo" (só há um). */
private const val CONTINUE_SHORTCUT_ID: String = "continue_reading"

/**
 * Cria (ou substitui) o atalho dinâmico "Continuar lendo" para a obra
 * e o capítulo indicados. O número do capítulo vai em
 * [EXTRA_CHAPTER_NUMBER]; a MainActivity resolve o id do capítulo.
 * Sem ícone próprio — o launcher usa o ícone do app.
 */
fun updateContinueShortcut(
    context: Context,
    workKey: String,
    title: String,
    chapterNumber: Float,
) {
    val intent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_WORK_KEY, workKey)
        putExtra(EXTRA_CHAPTER_NUMBER, chapterNumber)
    }
    val shortcut = ShortcutInfo.Builder(context, CONTINUE_SHORTCUT_ID)
        .setShortLabel("Continuar lendo")
        .setLongLabel("Continuar: $title")
        .setIntent(intent)
        .setRank(0)
        .build()
    val shortcutManager = context.getSystemService(ShortcutManager::class.java)
    shortcutManager.dynamicShortcuts = listOf(shortcut)
}

/**
 * Variante para quem já conhece o id do capítulo (ex.: tela de
 * Detalhes): grava [EXTRA_CHAPTER_ID] em vez do número. Assinatura JVM
 * diferente da variante com `Float` — não há colisão por type erasure.
 */
fun updateContinueShortcut(
    context: Context,
    workKey: String,
    title: String,
    chapterId: String,
) {
    val intent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_WORK_KEY, workKey)
        putExtra(EXTRA_CHAPTER_ID, chapterId)
    }
    val shortcut = ShortcutInfo.Builder(context, CONTINUE_SHORTCUT_ID)
        .setShortLabel("Continuar lendo")
        .setLongLabel("Continuar: $title")
        .setIntent(intent)
        .setRank(0)
        .build()
    val shortcutManager = context.getSystemService(ShortcutManager::class.java)
    shortcutManager.dynamicShortcuts = listOf(shortcut)
}

/** Remove o atalho dinâmico "Continuar lendo", se existir. */
fun removeContinueShortcut(context: Context) {
    val shortcutManager = context.getSystemService(ShortcutManager::class.java)
    shortcutManager.removeDynamicShortcuts(listOf(CONTINUE_SHORTCUT_ID))
}
