// Migração de fonte em lote (função 7c da 1.4.0 — migração de fonte do
// TachiyomiSY/J2K/Komikku; ver report.md §3.1): quando uma fonte morre,
// transfere o progresso e o histórico da obra de origem para a mesma
// obra noutra fonte. O plano é calculado primeiro e só é aplicado
// depois da UI confirmar — nada é apagado sem confirmação.
package com.multifontes.leitor.teste.data.library

import com.multifontes.leitor.teste.data.repo.LibraryRepository
import com.multifontes.leitor.teste.model.SourceId
import com.multifontes.leitor.teste.model.Work
import kotlinx.coroutines.flow.first

/** O que vai ser transferido da obra de origem para a de destino. */
data class MigrationPlan(
    val fromWorkKey: String,
    val toWorkKey: String,
    val fromTitle: String,
    val toTitle: String,
    /** Último capítulo lido na origem, ou null se nunca foi lida. */
    val lastReadChapter: Float?,
    /** Último capítulo aberto na origem, ou null se não há histórico. */
    val lastHistoryChapterNumber: Float?,
    val lastHistoryChapterTitle: String?,
    val lastHistoryOpenedAtMillis: Long?,
    /**
     * A UI define: true remove a obra de origem dos favoritos depois
     * de copiar. NUNCA true por omissão — a origem só sai com
     * confirmação explícita do utilizador.
     */
    val removeSource: Boolean = false,
)

object MigrationManager {

    /**
     * Calcula o plano de migração da obra da fonte [fromSource] para
     * [toWork] (a mesma obra noutra fonte). A obra de origem é o
     * favorito da fonte [fromSource] cujo título normalizado é igual ao
     * de [toWork] — sem favorito de origem não há nada para migrar e
     * lança [IllegalArgumentException]. O progresso e o histórico vêm
     * do Room; se a origem nunca foi lida, o plano vem vazio (só com
     * os identificadores) e aplicar não copia nada.
     */
    suspend fun planMigration(
        repository: LibraryRepository,
        fromSource: SourceId,
        toWork: Work,
    ): MigrationPlan {
        val favorites = repository.favoritesFlow().first()
        val normalizedTarget = normalizeTitle(toWork.title)
        val sourceFav = favorites.firstOrNull { fav ->
            SourceId.fromName(fav.source) == fromSource &&
                normalizeTitle(fav.title) == normalizedTarget
        } ?: throw IllegalArgumentException(
            "Nenhuma obra de origem na fonte ${fromSource.name} com o título \"${toWork.title}\"",
        )
        val history = repository.historyFlow().first()
            .firstOrNull { it.workKey == sourceFav.workKey }
        val progress = repository.getProgress(sourceFav.workKey)
        return MigrationPlan(
            fromWorkKey = sourceFav.workKey,
            toWorkKey = LibraryRepository.workKey(toWork),
            fromTitle = sourceFav.title,
            toTitle = toWork.title,
            lastReadChapter = progress?.lastRead?.takeIf { it > 0f },
            lastHistoryChapterNumber = history?.chapterNumber,
            lastHistoryChapterTitle = history?.chapterTitle,
            lastHistoryOpenedAtMillis = history?.openedAt,
            removeSource = false,
        )
    }

    /**
     * Aplica o plano: copia o progresso para o destino (fica o maior
     * entre o progresso de origem e o que o destino já tiver, para não
     * andar para trás) e copia o histórico de origem (o histórico só
     * guarda UM registo por obra, por isso o registo de destino é
     * substituído quando a origem é mais recente — ou quando o destino
     * não tem histórico). Se [MigrationPlan.removeSource] for true e a
     * origem ainda estiver nos favoritos, remove-a — a origem só é
     * removida com esse flag, que a UI só põe depois de confirmação.
     */
    suspend fun applyMigration(repository: LibraryRepository, plan: MigrationPlan) {
        val sourceLast = plan.lastReadChapter
        if (sourceLast != null) {
            val destLast = repository.getProgress(plan.toWorkKey)?.lastRead ?: 0f
            repository.updateProgress(plan.toWorkKey, maxOf(sourceLast, destLast))
        }
        val historyNumber = plan.lastHistoryChapterNumber
        val historyTitle = plan.lastHistoryChapterTitle
        if (historyNumber != null && historyTitle != null) {
            val destHistory = repository.historyFlow().first()
                .firstOrNull { it.workKey == plan.toWorkKey }
            val sourceNewer = plan.lastHistoryOpenedAtMillis?.let { opened ->
                destHistory == null || opened >= destHistory.openedAt
            } ?: (destHistory == null)
            if (sourceNewer) {
                repository.recordHistory(plan.toWorkKey, historyNumber, historyTitle)
            }
        }
        if (plan.removeSource && repository.isFavorite(plan.fromWorkKey)) {
            // O repositório não tem `deleteFavorite` público; o toggle
            // com a obra já favoritada remove-a. O Work aqui é só um
            // suporte para a chave — o título vem do plano.
            val idx = plan.fromWorkKey.indexOf(':')
            require(idx > 0) { "WorkKey de origem inválida: ${plan.fromWorkKey}" }
            val source = SourceId.fromName(plan.fromWorkKey.substring(0, idx))
            val id = plan.fromWorkKey.substring(idx + 1)
            repository.toggleFavorite(
                Work(
                    id = id,
                    source = source,
                    title = plan.fromTitle,
                    coverUrl = null,
                    description = "",
                    genres = emptyList(),
                    status = "",
                    detailUrl = "",
                    extraInfo = "",
                ),
            )
        }
    }
}
