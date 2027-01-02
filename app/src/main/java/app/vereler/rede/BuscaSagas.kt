package app.vereler.rede

import app.vereler.dominio.chaveDoTitulo
import app.vereler.dominio.normalizar

data class SagaEncontrada(val wikidata: String, val nome: String, val volumes: List<VolumeEncontrado>)

/** [chaves] são os títulos conhecidos em português e inglês, para reconhecer o livro. */
data class VolumeEncontrado(val ordem: Int, val titulo: String, val chaves: Set<String>)

/** Descobre pelo Wikidata a saga de um livro e os volumes dela. */
class BuscaSagas(private val wikidata: Wikidata) {

    suspend fun buscar(titulo: String, autores: String): SagaEncontrada? {
        // O subtítulo atrapalha a busca; no Wikidata o nome da obra costuma vir sem ele.
        val curto = titulo.substringBefore(":").substringBefore("(").trim()
        val procurados = setOf(chaveDoTitulo(titulo), chaveDoTitulo(curto))
        val autoresProcurados = autores.split(",").map(::normalizar).filter { it.isNotEmpty() }
        val palavras = Wikidata.palavras(curto)
        if (palavras.isEmpty()) return null

        val sagas = wikidata.consultar(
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
              ?livro rdfs:label|skos:altLabel ?nome . FILTER(LANG(?nome) IN (${Wikidata.IDIOMAS}))
              ?pessoa rdfs:label|skos:altLabel ?autor . FILTER(LANG(?autor) IN (${Wikidata.IDIOMAS}))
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
        val linhas = wikidata.consultar(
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
              FILTER(LANG(?nome) IN (${Wikidata.IDIOMAS}))
            }
            """,
        )
        fun nome(itens: List<Map<String, String>>) =
            itens.filter { "outro" !in it }.minByOrNull { Wikidata.preferencia.indexOf(it["idioma"]) }?.get("nome")

        val (volumes, saga) = linhas.partition { "ordem" in it }
        val lidos = volumes.groupBy { it["livro"] }.values.mapNotNull { itens ->
            // Contos e extras têm ordem fracionada ("2.5") e ficam fora da contagem.
            val ordem = itens.first()["ordem"]?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            VolumeEncontrado(ordem, nome(itens) ?: return@mapNotNull null, itens.mapNotNull { it["nome"] }.map(::chaveDoTitulo).toSet())
        }.distinctBy { it.ordem }.sortedBy { it.ordem }
        if (lidos.size < 2) return null
        return SagaEncontrada(id, nome(saga) ?: return null, lidos)
    }

    private companion object {
        const val AUTOR = "P50"
        const val SERIE = "P179"
        // Adaptações também têm série e autor; a direção (P57) as denuncia.
        const val SEM_FILMES = "FILTER NOT EXISTS { ?livro wdt:P57 [] }"
    }
}
