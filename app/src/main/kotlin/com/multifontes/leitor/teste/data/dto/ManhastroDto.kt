// Manhastro — DTOs da API própria do site (https://api.manhastro.net).
// Campos observados ao vivo em 13/12/2026 nas respostas reais da API.
// Adaptado dos DTOs da extensão (mesma API, mesmos nomes de campo).
package com.multifontes.leitor.teste.data.dto

import kotlinx.serialization.Serializable

@Serializable
class ManhastroCatalogResponseDto(
    val success: Boolean = false,
    val data: List<ManhastroMangaDto> = emptyList(),
    val meta: ManhastroMetaDto? = null,
)

@Serializable
class ManhastroMetaDto(
    val current_page: Int = 1,
    val last_page: Int = 1,
    val has_more: Boolean = false,
    val total: Int = 0,
)

@Serializable
class ManhastroMangaDto(
    val manga_id: Int,
    val titulo: String = "",
    val titulo_brasil: String? = null,
    val descricao: String? = null,
    val descricao_brasil: String? = null,
    val imagem: String? = null,
    val capa: String? = null,
    val generos: List<String> = emptyList(),
    val status: String? = null,
    val qnt_capitulo: Int? = null,
    val scan_atual: String? = null,
    val adulta: Boolean = false,
)

@Serializable
class ManhastroChaptersResponseDto(
    val success: Boolean = false,
    val data: List<ManhastroChapterDto> = emptyList(),
)

@Serializable
class ManhastroChapterDto(
    val capitulo_id: Int,
    val capitulo_nome: String = "",
    val capitulo_data: String? = null,
)

@Serializable
class ManhastroPagesResponseDto(
    val success: Boolean = false,
    val data: ManhastroPagesDataDto? = null,
)

@Serializable
class ManhastroPagesDataDto(
    val text: Boolean = false,
    val chapter: ManhastroChapterPagesDto? = null,
)

@Serializable
class ManhastroChapterPagesDto(
    val baseUrl: String = "",
    val hash: String = "",
    val data: List<String> = emptyList(),
)
