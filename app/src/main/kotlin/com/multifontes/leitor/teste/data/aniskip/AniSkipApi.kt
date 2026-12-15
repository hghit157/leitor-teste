// AniSkip — pular abertura/encerramento automaticamente (função 3 da 1.4.0,
// backend). API pública, sem autenticação (confirmado na documentação e
// nos clientes de referência — ver abaixo):
//   GET https://api.aniskip.com/v2/skip-times/{malId}/{episode}
//       ?types[]=op&types[]=ed&episodeLength=0
// Resposta:
//   {"found": true, "results": [
//     {"skipType": "op", "interval": {"startTime": 0.0, "endTime": 89.5},
//      "episodeLength": 1420.0}, ... ]}
// 404 = ninguém marcou tempos para esse episódio.
//
// LIMITAÇÃO CENTRAL — sem MAL id, sem AniSkip: a API é indexada pelo ID
// do MyAnimeList, e as obras do app (AnimeFire) não guardam ID AniList
// nem MAL. Por isso skipTimes() recebe malId: Long? e devolve null quando
// é null — na prática, até haver tracking, o caminho principal continua
// sendo o botão manual +85 s no player (padrão do Aniyomi). NÃO há login
// AniList/MAL neste módulo, por decisão do projeto.
//
// episodeLength=0 significa "qualquer duração": a API devolve o intervalo
// marcado sem filtrar pela duração exata do ficheiro (é o que os clientes
// de referência fazem quando não sabem a duração). Se a UI passar a
// duração real do episódio, o ideal é filtrar os resultados por ela —
// por agora o parâmetro fica em 0.
//
// Erros: 404 e found=false devolvem null (não há tempos — caso normal).
// Qualquer outro erro HTTP/rede LANÇA Exception, no padrão do ApiClient —
// nunca falha em silêncio; a UI mostra "tentar de novo".
package com.multifontes.leitor.teste.data.aniskip

import com.multifontes.leitor.teste.data.api.ApiClient
import kotlinx.serialization.Serializable

/** Intervalos de abertura/encerramento em segundos, ou null se não houver. */
data class SkipTimes(
    val opening: ClosedRange<Double>?,
    val ending: ClosedRange<Double>?,
)

@Serializable
private class AniSkipResponseDto(
    val found: Boolean = false,
    val results: List<AniSkipResultDto> = emptyList(),
)

@Serializable
private class AniSkipResultDto(
    val skipType: String = "",
    val interval: AniSkipIntervalDto = AniSkipIntervalDto(),
)

@Serializable
private class AniSkipIntervalDto(
    val startTime: Double = 0.0,
    val endTime: Double = 0.0,
)

object AniSkipApi {

    private const val BASE_URL: String = "https://api.aniskip.com/v2/skip-times"

    /**
     * Devolve os tempos de abertura/encerramento do episódio, ou null
     * quando não há MAL id, o episódio não é inteiro (a API só aceita
     * número inteiro no caminho), ninguém marcou os tempos (404 /
     * found=false) ou nenhum intervalo é válido.
     * Lança Exception em erro de rede/HTTP que não seja 404.
     */
    suspend fun skipTimes(malId: Long?, episodeNumber: Float): SkipTimes? {
        if (malId == null) return null
        val episode = episodeNumber.toInt()
        if (episode <= 0 || episodeNumber != episode.toFloat()) return null
        val url = "$BASE_URL/$malId/$episode?types[]=op&types[]=ed&episodeLength=0"
        val body = try {
            ApiClient.getJson(url)
        } catch (e: Exception) {
            // 404 = sem tempos marcados para este episódio — caso normal.
            if (e.message?.contains("HTTP 404") == true) return null
            throw e
        }
        val response = ApiClient.json.decodeFromString<AniSkipResponseDto>(body)
        if (!response.found) return null
        var opening: ClosedRange<Double>? = null
        var ending: ClosedRange<Double>? = null
        for (result in response.results) {
            val interval = result.interval
            if (interval.startTime < 0.0 || interval.endTime <= interval.startTime) continue
            val range: ClosedRange<Double> = interval.startTime..interval.endTime
            when (result.skipType) {
                "op" -> if (opening == null) opening = range
                "ed" -> if (ending == null) ending = range
            }
        }
        if (opening == null && ending == null) return null
        return SkipTimes(opening = opening, ending = ending)
    }
}
