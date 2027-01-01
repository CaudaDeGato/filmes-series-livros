package app.vereler.rede

import app.vereler.dominio.normalizar
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

data class LivroEncontrado(
    val origem: String,
    val titulo: String,
    val autores: String,
    val ano: Int? = null,
    val paginas: Int? = null,
    val isbn: String? = null,
    val sinopse: String = "",
    val capaUrl: String? = null,
)

/**
 * Busca no Google Books e na Open Library ao mesmo tempo. A cota anônima do Google acaba com frequência,
 * então basta uma das duas responder.
 */
class BuscaLivros(
    private val http: Http,
    private val google: String = "https://www.googleapis.com/books/v1",
    private val openLibrary: String = "https://openlibrary.org",
) {
    suspend fun buscar(texto: String): List<LivroEncontrado> = coroutineScope {
        val digitos = texto.filter { it.isDigit() || it in "xX" }
        val isbn = digitos.takeIf { texto.none { c -> c.isLetter() && c !in "xX" } && it.length in listOf(10, 13) }
        val consulta = isbn?.let { "isbn:$it" } ?: texto
        val noGoogle = async { tentar { noGoogle(consulta) } }
        val naOpenLibrary = async { tentar { naOpenLibrary(consulta) } }
        val respostas = listOf(noGoogle.await(), naOpenLibrary.await())
        if (respostas.all { it.isFailure }) throw respostas[1].exceptionOrNull()!!
        respostas.flatMap { it.getOrDefault(emptyList()) }
            .distinctBy { normalizar(it.titulo) + "|" + normalizar(it.autores.substringBefore(",")) }
    }

    private suspend fun tentar(bloco: suspend () -> List<LivroEncontrado>) = try {
        Result.success(bloco())
    } catch (e: IOException) {
        Result.failure(e)
    }

    /** A Open Library só informa a sinopse na página da obra. */
    suspend fun sinopse(livro: LivroEncontrado): String {
        if (livro.sinopse.isNotEmpty() || !livro.origem.startsWith("/works/")) return livro.sinopse
        return try {
            val obra = lerJson<kotlinx.serialization.json.JsonObject>(http.texto("$openLibrary${livro.origem}.json"))
            when (val d = obra["description"]) {
                is kotlinx.serialization.json.JsonPrimitive -> d.content
                is kotlinx.serialization.json.JsonObject ->
                    (d["value"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                else -> ""
            }
        } catch (_: IOException) {
            ""
        }
    }

    private suspend fun noGoogle(consulta: String): List<LivroEncontrado> = lerJson<VolumesGoogle>(
        http.texto(
            "$google/volumes",
            mapOf("q" to consulta, "maxResults" to "20", "printType" to "books", "country" to "BR"),
        ),
    ).items.mapNotNull { item ->
        val v = item.info
        LivroEncontrado(
            origem = "google:${item.id}",
            titulo = listOfNotNull(v.title, v.subtitle).joinToString(": ").ifEmpty { return@mapNotNull null },
            autores = v.authors.joinToString(", "),
            ano = v.publicado?.take(4)?.toIntOrNull(),
            paginas = v.paginas?.takeIf { it > 0 },
            isbn = v.codigos.sortedBy { it.type != "ISBN_13" }.firstOrNull { it.type.startsWith("ISBN") }?.codigo,
            sinopse = v.description.orEmpty(),
            capaUrl = v.imagens?.thumbnail?.replace("http://", "https://")?.replace("&edge=curl", ""),
        )
    }

    private suspend fun naOpenLibrary(consulta: String): List<LivroEncontrado> = lerJson<PaginaOpenLibrary>(
        http.texto(
            "$openLibrary/search.json",
            mapOf(
                "q" to consulta, "lang" to "pt", "limit" to "20",
                "fields" to "key,title,author_name,first_publish_year,cover_i,number_of_pages_median," +
                    "editions,editions.title,editions.isbn,editions.cover_i",
            ),
        ),
    ).docs.map { obra ->
        val edicao = obra.editions?.docs?.firstOrNull()
        LivroEncontrado(
            origem = obra.key,
            titulo = edicao?.title ?: obra.title,
            autores = obra.autores.joinToString(", "),
            ano = obra.ano,
            paginas = obra.paginas,
            isbn = edicao?.isbn?.maxByOrNull { it.length },
            capaUrl = (edicao?.capa ?: obra.capa)?.takeIf { it > 0 }
                ?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" },
        )
    }

    @Serializable private data class VolumesGoogle(val items: List<VolumeGoogle> = emptyList())
    @Serializable private data class VolumeGoogle(val id: String, @SerialName("volumeInfo") val info: InfoGoogle)
    @Serializable private data class InfoGoogle(
        val title: String? = null,
        val subtitle: String? = null,
        val authors: List<String> = emptyList(),
        val description: String? = null,
        @SerialName("publishedDate") val publicado: String? = null,
        @SerialName("pageCount") val paginas: Int? = null,
        @SerialName("industryIdentifiers") val codigos: List<CodigoGoogle> = emptyList(),
        @SerialName("imageLinks") val imagens: ImagensGoogle? = null,
    )
    @Serializable private data class CodigoGoogle(val type: String = "", @SerialName("identifier") val codigo: String = "")
    @Serializable private data class ImagensGoogle(val thumbnail: String? = null)

    @Serializable private data class PaginaOpenLibrary(val docs: List<Obra> = emptyList())
    @Serializable private data class Obra(
        val key: String,
        val title: String = "",
        @SerialName("author_name") val autores: List<String> = emptyList(),
        @SerialName("first_publish_year") val ano: Int? = null,
        @SerialName("number_of_pages_median") val paginas: Int? = null,
        @SerialName("cover_i") val capa: Long? = null,
        val editions: Edicoes? = null,
    )
    @Serializable private data class Edicoes(val docs: List<Edicao> = emptyList())
    @Serializable private data class Edicao(
        val title: String? = null,
        val isbn: List<String> = emptyList(),
        @SerialName("cover_i") val capa: Long? = null,
    )
}
