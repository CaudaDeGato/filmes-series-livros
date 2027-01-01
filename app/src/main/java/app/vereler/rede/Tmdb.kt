package app.vereler.rede

import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

data class TituloEncontrado(
    val tmdbId: Int,
    val serie: Boolean,
    val titulo: String,
    val ano: String,
    val capaUrl: String?,
)

data class FilmeTmdb(
    val tmdbId: Int,
    val titulo: String,
    val sinopse: String,
    val capaUrl: String?,
    val fundoUrl: String?,
    val duracao: Int?,
    val lancamento: LocalDate?,
    val colecaoId: Int?,
    val colecaoNome: String?,
)

data class SerieTmdb(
    val tmdbId: Int,
    val titulo: String,
    val sinopse: String,
    val capaUrl: String?,
    val fundoUrl: String?,
    val encerrada: Boolean,
    val episodios: List<EpisodioTmdb>,
)

data class EpisodioTmdb(
    val temporada: Int,
    val numero: Int,
    val titulo: String,
    val sinopse: String,
    val imagem: String?,
    val exibicao: LocalDate?,
    val duracao: Int?,
)

class Tmdb(
    private val http: Http,
    private val base: String = "https://api.themoviedb.org/3",
    private val chave: suspend () -> String,
) {
    suspend fun buscar(texto: String): List<TituloEncontrado> =
        lerJson<Pagina>(pedir("search/multi", "query" to texto, "include_adult" to "false")).results.mapNotNull {
            if (it.tipo != "movie" && it.tipo != "tv") return@mapNotNull null
            TituloEncontrado(
                tmdbId = it.id,
                serie = it.tipo == "tv",
                titulo = it.title ?: it.name ?: return@mapNotNull null,
                ano = (it.lancamento ?: it.estreia).orEmpty().take(4),
                capaUrl = imagem(it.capa, "w185"),
            )
        }

    suspend fun filme(id: Int): FilmeTmdb {
        val f = lerJson<Detalhe>(pedir("movie/$id", "append_to_response" to "release_dates"))
        return FilmeTmdb(
            tmdbId = f.id,
            titulo = f.title.orEmpty(),
            sinopse = f.overview.orEmpty(),
            capaUrl = imagem(f.capa, "w500"),
            fundoUrl = imagem(f.fundo, "w780"),
            duracao = f.runtime?.takeIf { it > 0 },
            lancamento = f.datas?.noBrasil() ?: data(f.lancamento),
            colecaoId = f.colecao?.id,
            colecaoNome = f.colecao?.name,
        )
    }

    suspend fun filmesDaColecao(id: Int): List<Int> =
        lerJson<ColecaoTmdb>(pedir("collection/$id")).parts.sortedBy { it.lancamento ?: "9" }.map { it.id }

    suspend fun serie(id: Int): SerieTmdb {
        val s = lerJson<Detalhe>(pedir("tv/$id"))
        // O TMDB aceita até 20 temporadas por pedido.
        val episodios = s.seasons.map { it.numero }.chunked(20).flatMap { numeros ->
            val nomes = numeros.map { "season/$it" }
            val resposta = lerJson<JsonObject>(pedir("tv/$id", "append_to_response" to nomes.joinToString(",")))
            nomes.mapNotNull { resposta[it] }.flatMap { json.decodeFromJsonElement<TemporadaTmdb>(it).episodes }
        }
        return SerieTmdb(
            tmdbId = s.id,
            titulo = s.name.orEmpty(),
            sinopse = s.overview.orEmpty(),
            capaUrl = imagem(s.capa, "w500"),
            fundoUrl = imagem(s.fundo, "w780"),
            encerrada = s.status == "Ended" || s.status == "Canceled",
            episodios = episodios.map {
                EpisodioTmdb(
                    it.temporada, it.numero, it.name.orEmpty(), it.overview.orEmpty(),
                    imagem(it.still, "w500"), data(it.exibicao), it.runtime?.takeIf { m -> m > 0 },
                )
            }.distinctBy { it.temporada to it.numero },
        )
    }

    private suspend fun pedir(caminho: String, vararg parametros: Pair<String, String>): String {
        val chave = chave().trim()
        if (chave.isEmpty()) throw SemChaveTmdb()
        // A chave curta (v3) vai no endereço; o token longo (v4), no cabeçalho.
        val curta = chave.length <= 40
        return http.texto(
            "$base/$caminho",
            buildMap {
                put("language", "pt-BR")
                putAll(parametros)
                if (curta) put("api_key", chave)
            },
            if (curta) emptyMap() else mapOf("Authorization" to "Bearer $chave"),
        )
    }

    private fun imagem(caminho: String?, tamanho: String) = caminho?.let { "https://image.tmdb.org/t/p/$tamanho$it" }

    private fun data(texto: String?): LocalDate? = try {
        texto?.takeIf { it.length >= 10 }?.let { LocalDate.parse(it.take(10)) }
    } catch (_: DateTimeParseException) {
        null
    }

    /** Estreia nos cinemas do Brasil ou, na falta, no streaming. */
    private fun Datas.noBrasil(): LocalDate? {
        val datas = results.firstOrNull { it.pais == "BR" }?.datas.orEmpty()
        return listOf(3, 4).firstNotNullOfOrNull { tipo ->
            datas.filter { it.type == tipo }.mapNotNull { data(it.data) }.minOrNull()
        }
    }

    @Serializable
    private data class Pagina(val results: List<Detalhe> = emptyList())

    @Serializable
    private data class Detalhe(
        val id: Int,
        @SerialName("media_type") val tipo: String? = null,
        val title: String? = null,
        val name: String? = null,
        val overview: String? = null,
        val status: String? = null,
        val runtime: Int? = null,
        @SerialName("poster_path") val capa: String? = null,
        @SerialName("backdrop_path") val fundo: String? = null,
        @SerialName("release_date") val lancamento: String? = null,
        @SerialName("first_air_date") val estreia: String? = null,
        @SerialName("release_dates") val datas: Datas? = null,
        @SerialName("belongs_to_collection") val colecao: Referencia? = null,
        val seasons: List<ResumoTemporada> = emptyList(),
    )

    @Serializable private data class Referencia(val id: Int, val name: String? = null)
    @Serializable private data class ResumoTemporada(@SerialName("season_number") val numero: Int)
    @Serializable private data class ColecaoTmdb(val parts: List<Detalhe> = emptyList())
    @Serializable private data class Datas(val results: List<DatasPais> = emptyList())
    @Serializable private data class DatasPais(
        @SerialName("iso_3166_1") val pais: String,
        @SerialName("release_dates") val datas: List<DataTipo> = emptyList(),
    )
    @Serializable private data class DataTipo(@SerialName("release_date") val data: String? = null, val type: Int = 0)
    @Serializable private data class TemporadaTmdb(val episodes: List<Ep> = emptyList())
    @Serializable private data class Ep(
        @SerialName("season_number") val temporada: Int,
        @SerialName("episode_number") val numero: Int,
        val name: String? = null,
        val overview: String? = null,
        val runtime: Int? = null,
        @SerialName("still_path") val still: String? = null,
        @SerialName("air_date") val exibicao: String? = null,
    )
}

class SemChaveTmdb : java.io.IOException("Falta a chave do TMDB. Coloque nos ajustes.")
