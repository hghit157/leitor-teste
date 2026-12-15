// Mesclar obras duplicadas (função 7b da 1.4.0 — mesclar a mesma obra de
// várias fontes, do TachiyomiSY/Komikku; ver report.md §3.1).
//
// O Room NÃO muda: a mesclagem vive num DataStore Preferences próprio
// ("merged_works"), que guarda `canonicalWorkKey` -> lista de workKeys
// mesclados. A UI usa `canonicalFor(workKey)` para mostrar as entradas
// mescladas como uma só; favoritos, progresso e histórico continuam
// por workKey, sem migração de dados.
package com.multifontes.leitor.teste.data.library

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.multifontes.leitor.teste.db.FavoriteEntity
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Nome do DataStore Preferences das obras mescladas. */
private const val MERGED_WORKS_STORE: String = "merged_works"

/** Prefixo das chaves dentro do DataStore ("merged:<canonicalWorkKey>"). */
private const val MERGED_KEY_PREFIX: String = "merged:"

/** Separador das workKeys guardadas numa só String (workKeys nunca têm "\n"). */
private const val WORK_KEY_SEPARATOR: String = "\n"

private val Context.mergedWorksDataStore: DataStore<Preferences> by preferencesDataStore(
    name = MERGED_WORKS_STORE,
)

/**
 * Normaliza um título para comparar obras de fontes diferentes:
 * minúsculas, sem acentos, sem pontuação, sem partes entre parênteses
 * ou colchetes, e sem palavras genéricas ("capítulo", "volume"/"vol",
 * "temporada"). "Solo Leveling", "solo leveling!" e
 * "Solo Leveling (2024)" normalizam para o mesmo valor.
 * NÃO remove artigos nem "the" — dois títulos diferentes que só
 * diferem nisso não devem mesclar sozinhos; a mesclagem é sempre
 * confirmada pela UI (ver [MergeManager.merge]).
 */
fun normalizeTitle(title: String): String {
    val noAccents = Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace("\\p{M}".toRegex(), "")
    val lower = noAccents.lowercase(Locale.ROOT)
    val noBrackets = lower
        .replace("\\([^)]*\\)".toRegex(), " ")
        .replace("\\[[^]]*]".toRegex(), " ")
    val noPunctuation = noBrackets.replace("[^a-z0-9 ]".toRegex(), " ")
    val stopWords = setOf("capitulo", "volume", "vol", "temporada")
    return noPunctuation.split(" ")
        .map { it.trim() }
        .filter { it.isNotEmpty() && it !in stopWords }
        .joinToString(" ")
}

/** Grupo de favoritos que são (provavelmente) a mesma obra. */
data class DuplicateGroup(
    /** WorkKey canónico — o favorito mais antigo do grupo. */
    val canonicalWorkKey: String,
    /** Todas as workKeys do grupo, canónico primeiro. */
    val workKeys: List<String>,
    /** Título a mostrar (o título do favorito canónico). */
    val displayTitle: String,
)

/**
 * Detecta duplicadas por título normalizado e persiste os grupos
 * mesclados no DataStore "merged_works".
 */
class MergeManager(context: Context) {

    private val dataStore = context.applicationContext.mergedWorksDataStore

    /**
     * Encontra favoritos com o mesmo título normalizado em fontes
     * diferentes (ou na mesma fonte, se a obra estiver duplicada lá).
     * Só conta quando o título normalizado não está vazio. O grupo
     * canónico é o favorito mais antigo (`addedAt` menor); em empate,
     * o primeiro por `workKey`.
     */
    fun findDuplicates(favorites: List<FavoriteEntity>): List<DuplicateGroup> {
        val byNormalized = favorites
            .groupBy { fav -> normalizeTitle(fav.title) }
            .filter { group -> group.key.isNotEmpty() && group.value.size > 1 }
        return byNormalized.values.map { group ->
            val sorted = group.sortedWith(
                compareBy({ it.addedAt }, { it.workKey }),
            )
            val canonical = sorted.first()
            DuplicateGroup(
                canonicalWorkKey = canonical.workKey,
                workKeys = sorted.map { it.workKey },
                displayTitle = canonical.title,
            )
        }.sortedBy { it.displayTitle.lowercase(Locale.ROOT) }
    }

    /**
     * Mescla [others] no [canonical]: grava
     * `canonical` -> [canonical] + [others] (sem repetições). NÃO apaga
     * favoritos nem move progresso — só regista o agrupamento.
     */
    suspend fun merge(canonical: String, others: List<String>) {
        val merged = (listOf(canonical) + others).distinct()
        val key = stringPreferencesKey(MERGED_KEY_PREFIX + canonical)
        dataStore.edit { prefs ->
            prefs[key] = merged.joinToString(WORK_KEY_SEPARATOR)
        }
    }

    /**
     * Desfaz a mesclagem de [workKey]: se for o canónico, remove o grupo
     * inteiro; se for um dos outros, tira-o do grupo (e remove o grupo
     * se só sobrar o canónico).
     */
    suspend fun unmerge(workKey: String) {
        val all = allMerged()
        for (entry in all.entries) {
            val canonical = entry.key
            val members = entry.value
            if (workKey !in members) continue
            val key = stringPreferencesKey(MERGED_KEY_PREFIX + canonical)
            if (workKey == canonical) {
                dataStore.edit { prefs -> prefs.remove(key) }
            } else {
                val remaining = members - workKey
                dataStore.edit { prefs ->
                    if (remaining.size <= 1) {
                        prefs.remove(key)
                    } else {
                        prefs[key] = remaining.joinToString(WORK_KEY_SEPARATOR)
                    }
                }
            }
            return
        }
    }

    /**
     * O workKey canónico do grupo mesclado que contém [workKey], ou
     * null se a obra não está mesclada. Devolve o próprio [workKey]
     * quando ele é o canónico do grupo.
     */
    suspend fun canonicalFor(workKey: String): String? {
        val all = allMerged()
        for (entry in all.entries) {
            if (workKey in entry.value) return entry.key
        }
        return null
    }

    /** Todos os grupos mesclados: canónico -> workKeys do grupo. */
    suspend fun allMerged(): Map<String, List<String>> {
        val prefs = dataStore.data.first()
        val result = mutableMapOf<String, List<String>>()
        for (entry in prefs.asMap().entries) {
            val keyName = entry.key.name
            if (!keyName.startsWith(MERGED_KEY_PREFIX)) continue
            val canonical = keyName.removePrefix(MERGED_KEY_PREFIX)
            val stored = entry.value as? String ?: continue
            val members = stored.split(WORK_KEY_SEPARATOR).filter { it.isNotEmpty() }
            if (members.isNotEmpty()) result[canonical] = members
        }
        return result
    }

    /** Flow com os grupos mesclados, para a UI observar. */
    val mergedFlow = dataStore.data.map { prefs ->
        val result = mutableMapOf<String, List<String>>()
        for (entry in prefs.asMap().entries) {
            val keyName = entry.key.name
            if (!keyName.startsWith(MERGED_KEY_PREFIX)) continue
            val canonical = keyName.removePrefix(MERGED_KEY_PREFIX)
            val stored = entry.value as? String ?: continue
            val members = stored.split(WORK_KEY_SEPARATOR).filter { it.isNotEmpty() }
            if (members.isNotEmpty()) result[canonical] = members
        }
        result
    }
}
