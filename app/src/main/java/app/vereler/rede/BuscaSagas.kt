package app.vereler.rede

import app.vereler.dominio.normalizar
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Cada volume traz os títulos conhecidos em português, inglês e no idioma original, para reconhecer o livro. */
data class SagaEncontrada(val wikidata: String, val nome: String, val volumes: List<VolumeEncontrado>)

data class VolumeEncontrado(val ordem: Int, val titulo: String, val outrosTitulos: Set<String>)

/** Descobre pelo Wikidata a saga de um livro e os volumes dela. */
class BuscaSagas(
    private val http: Http,
    private val api: String = "https://www.wikidata.org/w/api.php",
    private val consultas: String = "https://query.wikidata.org/sparql",
) {
    suspend fun buscar(titulo: String, autores: String): SagaEncontrada? {
        // O subtítulo atrapalha a busca; no Wikidata o nome da obra costuma vir sem ele.
        val curto = titulo.substringBefore(":").substringBefore("(").trim()
        val achados = lerJson<Busca>(
            http.texto(
                api,
                mapOf(
                    "action" to "query", "list" to "search", "format" to "json", "srlimit" to "10",
                    "srsearch" to "$curto haswbstatement:P179 haswbstatement:P50",
                ),
            ),
        ).query?.search.orEmpty().map { it.title }
        if (achados.isEmpty()) return null

        val obras = entidades(achados, "labels|aliases|claims")
        val procurados = setOf(normalizar(titulo), normalizar(curto))
        val candidatas = achados.mapNotNull { obras[it] }.filter { obra -> obra.nomes().any { normalizar(it) in procurados } }
        if (candidatas.isEmpty()) return null

        val nomesAutores = entidades(candidatas.flatMap { it.itens(AUTOR) }.distinct().take(50), "labels|aliases")
        val autoresProcurados = autores.split(",").map(::normalizar).filter { it.isNotEmpty() }
        val obra = candidatas.firstOrNull { c ->
            autoresProcurados.isEmpty() || c.itens(AUTOR).any { id ->
                nomesAutores[id]?.nomes().orEmpty().any { normalizar(it) in autoresProcurados }
            }
        } ?: return null
        // Um livro pode estar em mais de uma série (a saga e um universo maior); vale a menor com ordem.
        return obra.itens(SERIE).take(3).mapNotNull { lerSaga(it) }.filter { it.volumes.size > 1 }
            .minByOrNull { it.volumes.size }
    }

    private suspend fun lerSaga(id: String): SagaEncontrada? {
        val resposta = lerJson<Sparql>(
            http.texto(
                consultas,
                mapOf(
                    "format" to "json",
                    "query" to """
                        SELECT ?livro ?ordem WHERE {
                          ?livro p:P179 ?s . ?s ps:P179 wd:$id ; pq:P1545 ?ordem .
                          ?livro wdt:P50 ?autor .
                        } LIMIT 200
                    """.trimIndent(),
                ),
            ),
        ).results.bindings
        val ordens = resposta.mapNotNull { linha ->
            val livro = linha["livro"]?.value?.substringAfterLast("/") ?: return@mapNotNull null
            // Contos e extras têm ordem fracionada ("2.5") e ficam fora da contagem.
            linha["ordem"]?.value?.toIntOrNull()?.takeIf { it > 0 }?.let { livro to it }
        }.distinctBy { it.second }.sortedBy { it.second }
        if (ordens.isEmpty()) return null
        val nomes = entidades(ordens.map { it.first } + id, "labels|aliases")
        return SagaEncontrada(
            wikidata = id,
            nome = nomes[id]?.nome() ?: return null,
            volumes = ordens.mapNotNull { (livro, ordem) ->
                val e = nomes[livro] ?: return@mapNotNull null
                VolumeEncontrado(ordem, e.nome() ?: return@mapNotNull null, e.nomes().map(::normalizar).toSet())
            },
        )
    }

    private suspend fun entidades(ids: List<String>, campos: String): Map<String, Entidade> =
        ids.distinct().chunked(50).fold(emptyMap()) { mapa, lote ->
            mapa + lerJson<Entidades>(
                http.texto(
                    api,
                    mapOf(
                        "action" to "wbgetentities", "format" to "json", "props" to campos,
                        "ids" to lote.joinToString("|"),
                    ),
                ),
            ).entities
        }

    @Serializable private data class Busca(val query: Resultados? = null)
    @Serializable private data class Resultados(val search: List<Achado> = emptyList())
    @Serializable private data class Achado(val title: String)
    @Serializable private data class Sparql(val results: Linhas)
    @Serializable private data class Linhas(val bindings: List<Map<String, Valor>> = emptyList())
    @Serializable private data class Valor(val value: String)
    @Serializable private data class Entidades(val entities: Map<String, Entidade> = emptyMap())

    @Serializable
    private data class Entidade(
        // O Wikidata manda [] no lugar de {} quando o campo está vazio.
        val labels: JsonElement? = null,
        val aliases: JsonElement? = null,
        val claims: JsonElement? = null,
    ) {
        private fun rotulo(idioma: String) =
            (((labels as? JsonObject)?.get(idioma) as? JsonObject)?.get("value") as? JsonPrimitive)?.content

        fun nome() = IDIOMAS.firstNotNullOfOrNull(::rotulo)
            ?: (labels as? JsonObject)?.keys?.firstNotNullOfOrNull(::rotulo)

        fun nomes(): List<String> = (labels as? JsonObject)?.keys.orEmpty().mapNotNull(::rotulo) +
            (aliases as? JsonObject)?.values.orEmpty().filterIsInstance<kotlinx.serialization.json.JsonArray>()
                .flatten().mapNotNull { ((it as? JsonObject)?.get("value") as? JsonPrimitive)?.content }

        fun itens(propriedade: String): List<String> {
            val lista = (claims as? JsonObject)?.get(propriedade) as? kotlinx.serialization.json.JsonArray
            return lista.orEmpty().mapNotNull { json.decodeFromJsonElement(Declaracao.serializer(), it).id() }
        }
    }

    @Serializable private data class Declaracao(@SerialName("mainsnak") val valor: Snak? = null) {
        fun id() = ((((valor?.datavalue)?.get("value")) as? JsonObject)?.get("id") as? JsonPrimitive)?.content
    }
    @Serializable private data class Snak(val datavalue: JsonObject? = null)

    private companion object {
        const val AUTOR = "P50"
        const val SERIE = "P179"
        val IDIOMAS = listOf("pt-br", "pt", "mul", "en")
    }
}
