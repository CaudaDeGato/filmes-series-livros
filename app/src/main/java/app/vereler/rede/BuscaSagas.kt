package app.vereler.rede

import app.vereler.dominio.chaveDoTitulo
import app.vereler.dominio.normalizar
import kotlinx.serialization.Serializable

data class SagaEncontrada(val wikidata: String, val nome: String, val volumes: List<VolumeEncontrado>)

/** [chaves] são os títulos conhecidos em português e inglês, para reconhecer o livro. */
data class VolumeEncontrado(val ordem: Int, val titulo: String, val chaves: Set<String>)

/**
 * Descobre pelo Wikidata a saga de um livro e os volumes dela. Usa só o serviço de consultas: ele faz a busca
 * por texto do lado de lá, e a API comum limita muito os pedidos sem conta.
 */
class BuscaSagas(private val http: Http, private val endereco: String = "https://query.wikidata.org/sparql") {

    suspend fun buscar(titulo: String, autores: String): SagaEncontrada? {
        // O subtítulo atrapalha a busca; no Wikidata o nome da obra costuma vir sem ele.
        val curto = titulo.substringBefore(":").substringBefore("(").trim()
        val procurados = setOf(chaveDoTitulo(titulo), chaveDoTitulo(curto))
        val autoresProcurados = autores.split(",").map(::normalizar).filter { it.isNotEmpty() }
        // Só letras e números: aspas e operadores mudariam a consulta.
        val palavras = curto.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim()
        if (palavras.isEmpty()) return null

        val sagas = consultar(
            """
            SELECT ?livro ?saga ?nome ?autor WHERE {
              hint:Query hint:optimizer "None" .
              SERVICE wikibase:mwapi {
                bd:serviceParam wikibase:endpoint "www.wikidata.org" ; wikibase:api "Generator" ;
                  mwapi:generator "search" ; mwapi:gsrlimit "10" ;
                  mwapi:gsrsearch "$palavras haswbstatement:$SERIE haswbstatement:$AUTOR" .
                ?livro wikibase:apiOutputItem mwapi:title .
              }
              ?livro wdt:$SERIE ?saga ; wdt:$AUTOR ?pessoa . $SEM_FILMES
              ?livro rdfs:label|skos:altLabel ?nome . FILTER(LANG(?nome) IN ($IDIOMAS))
              ?pessoa rdfs:label|skos:altLabel ?autor . FILTER(LANG(?autor) IN ($IDIOMAS))
            }
            """,
        ).filter { linha ->
            chaveDoTitulo(linha["nome"].orEmpty()) in procurados &&
                (autoresProcurados.isEmpty() || normalizar(linha["autor"].orEmpty()) in autoresProcurados)
        }.mapNotNull { it["saga"]?.substringAfterLast("/") }.distinct()
        // Um livro pode estar em mais de uma série (a saga e um universo maior); vale a menor com ordem.
        return sagas.take(3).mapNotNull { lerSaga(it) }.minByOrNull { it.volumes.size }
    }

    private suspend fun lerSaga(id: String): SagaEncontrada? {
        val linhas = consultar(
            """
            SELECT ?livro ?ordem ?nome ?outro (LANG(?nome) AS ?idioma) WHERE {
              hint:Query hint:optimizer "None" .
              {
                ?s ps:$SERIE wd:$id ; pq:P1545 ?ordem . ?livro p:$SERIE ?s .
                FILTER EXISTS { ?livro wdt:$AUTOR [] } $SEM_FILMES
                { ?livro rdfs:label ?nome } UNION { ?livro skos:altLabel ?nome BIND(true AS ?outro) }
              } UNION {
                BIND(wd:$id AS ?livro) ?livro rdfs:label ?nome .
              }
              FILTER(LANG(?nome) IN ($IDIOMAS))
            }
            """,
        )
        fun nome(itens: List<Map<String, String>>) =
            itens.filter { "outro" !in it }.minByOrNull { preferencia.indexOf(it["idioma"]) }?.get("nome")

        val (volumes, saga) = linhas.partition { "ordem" in it }
        val lidos = volumes.groupBy { it["livro"] }.values.mapNotNull { itens ->
            // Contos e extras têm ordem fracionada ("2.5") e ficam fora da contagem.
            val ordem = itens.first()["ordem"]?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            VolumeEncontrado(ordem, nome(itens) ?: return@mapNotNull null, itens.mapNotNull { it["nome"] }.map(::chaveDoTitulo).toSet())
        }.distinctBy { it.ordem }.sortedBy { it.ordem }
        if (lidos.size < 2) return null
        return SagaEncontrada(id, nome(saga) ?: return null, lidos)
    }

    private suspend fun consultar(consulta: String): List<Map<String, String>> =
        lerJson<Resposta>(http.texto(endereco, mapOf("format" to "json", "query" to consulta.trimIndent())))
            .results.bindings.map { linha -> linha.mapValues { it.value.value } }

    @Serializable private data class Resposta(val results: Linhas)
    @Serializable private data class Linhas(val bindings: List<Map<String, Valor>> = emptyList())
    @Serializable private data class Valor(val value: String)

    private companion object {
        const val AUTOR = "P50"
        const val SERIE = "P179"
        // Adaptações também têm série e autor; a direção (P57) as denuncia.
        const val SEM_FILMES = "FILTER NOT EXISTS { ?livro wdt:P57 [] }"
        val preferencia = listOf("pt-br", "pt", "mul", "en")
        val IDIOMAS = preferencia.joinToString { "\"$it\"" }
    }
}
