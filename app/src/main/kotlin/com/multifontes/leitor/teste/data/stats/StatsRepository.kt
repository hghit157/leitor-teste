// Estatísticas de leitura (função 6a da 1.4.0 — ideia do TachiyomiJ2K,
// "Stats Page"; ver report.md §3.1 e §5.5).
//
// Agrega SÓ o que já existe no Room — nenhum schema novo, nenhuma tabela
// nova. Limitações documentadas junto a cada campo, porque o banco atual
// guarda pouco: o progresso é só o último capítulo lido por obra e o
// histórico é só o último capítulo aberto por obra (um registo por obra).
package com.multifontes.leitor.teste.data.stats

import com.multifontes.leitor.teste.data.repo.LibraryRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope

/**
 * Estatísticas de leitura, todas derivadas dos favoritos, do progresso
 * e do histórico que já existem no Room.
 *
 * - [chaptersReadApprox]: soma de `progress.lastRead` por obra. É
 *   APROXIMADO: `lastRead` é o número do último capítulo lido, não uma
 *   contagem de capítulos — uma obra lida até o cap. 40 conta 40 mesmo
 *   que o leitor tenha saltado capítulos, e capítulos 0.x contam como
 *   fracção (ex.: 0.5). Nunca apresentar como número exacto.
 * - [estimatedMinutesRead]: [chaptersReadApprox] × 4 minutos.
 *   SUPOSIÇÃO: um capítulo de mangá/manhwa demora em média 4 minutos
 *   a ler; não é medido. Para anime o número não faz sentido — os
 *   episódios contam como capítulos na mesma soma.
 * - [readsByDay]: nº de obras tocadas por dia (chave = dia da época,
 *   `openedAt / 86_400_000`, UTC). APROXIMADO: o histórico tem UM
 *   registo por obra, por isso um dia só conta cada obra uma vez mesmo
 *   que tenham sido lidos vários capítulos dela nesse dia — e uma obra
 *   lida em vários dias só aparece no dia do último capítulo aberto.
 *   Sem histórico por capítulo não há como fazer melhor sem schema novo.
 * - [lastActivityAtMillis]: null quando nunca houve leitura.
 */
data class ReadingStats(
    val totalWorks: Int = 0,
    val chaptersReadApprox: Int = 0,
    val reading: Int = 0,
    val completed: Int = 0,
    val notStarted: Int = 0,
    val animeCount: Int = 0,
    val mangaCount: Int = 0,
    val lastActivityAtMillis: Long? = null,
    val estimatedMinutesRead: Int = 0,
    val activeDaysLast7Days: Int = 0,
    val readsByDay: Map<Long, Int> = emptyMap(),
)

/** Milissegundos num dia; usado para agrupar `openedAt` por dia. */
private const val DAY_MILLIS: Long = 86_400_000L

object StatsRepository {

    /**
     * Calcula as estatísticas a partir dos favoritos, do progresso e do
     * histórico actuais. A classificação lendo/concluído/não iniciado é
     * a mesma do `LibraryViewModel.stats`: concluído quando
     * `lastRead >= totalChapters` (e `totalChapters > 0`).
     */
    suspend fun compute(repository: LibraryRepository): ReadingStats {
        val favorites = repository.favoritesFlow().first()
        val history = repository.historyFlow().first()
        if (favorites.isEmpty()) return ReadingStats()

        val progressByWork = supervisorScope {
            favorites.map { fav ->
                async {
                    val last = runCatching {
                        repository.getProgress(fav.workKey)?.lastRead
                    }.getOrNull() ?: 0f
                    fav.workKey to last
                }
            }.awaitAll().toMap()
        }

        var reading = 0
        var completed = 0
        var notStarted = 0
        var chaptersSum = 0f
        for (fav in favorites) {
            val last = progressByWork[fav.workKey] ?: 0f
            chaptersSum += last
            when {
                last <= 0f -> notStarted++
                fav.totalChapters > 0 && last >= fav.totalChapters -> completed++
                else -> reading++
            }
        }

        val now = System.currentTimeMillis()
        val weekAgo = now - 7L * DAY_MILLIS
        val readsByDay = history
            .groupBy { entry -> entry.openedAt / DAY_MILLIS }
            .mapValues { group -> group.value.size }
        val activeDays = readsByDay.keys.count { day -> day * DAY_MILLIS >= weekAgo }
        val chaptersRead = chaptersSum.toInt().coerceAtLeast(0)

        return ReadingStats(
            totalWorks = favorites.size,
            chaptersReadApprox = chaptersRead,
            reading = reading,
            completed = completed,
            notStarted = notStarted,
            animeCount = favorites.count { it.isAnime },
            mangaCount = favorites.count { !it.isAnime },
            lastActivityAtMillis = history.maxOfOrNull { it.openedAt },
            // Suposição: 4 minutos por capítulo (ver KDoc da classe).
            estimatedMinutesRead = chaptersRead * 4,
            activeDaysLast7Days = activeDays,
            readsByDay = readsByDay,
        )
    }
}
