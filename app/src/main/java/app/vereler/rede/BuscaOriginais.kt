package app.vereler.rede

import java.io.IOException

/** [saga] só vem quando o título adapta a saga inteira; o livro é então o primeiro dela. */
data class OriginalEncontrado(val wikidata: String, val titulo: String, val tituloIngles: String, val autores: String, val saga: String)

/** Descobre pelo Wikidata os livros em que um filme ou uma série se baseia. */
class BuscaOriginais(private val wikidata: Wikidata, private val wikipedia: Wikipedia) {

    /** [catalogoId] é o do Wikidata nos filmes e o do TVmaze nas séries. */
    suspend fun buscar(catalogoId: Int, serie: Boolean): List<OriginalEncontrado> {
        val linhas = wikidata.consultar(
            """
            SELECT DISTINCT ?obra ?livro ?campo ?valor (LANG(?valor) AS ?idioma) ?pessoa WHERE {
              hint:Query hint:optimizer "None" .
              ${if (serie) "?item wdt:P8600 \"$catalogoId\" ." else "BIND(wd:Q$catalogoId AS ?item)"}
              { ?item wdt:P144 ?obra } UNION { ?obra wdt:P4969 ?item }
              ?obra wdt:$AUTOR [] . FILTER NOT EXISTS { ?obra wdt:$DIRECAO [] }
              OPTIONAL { ?s ps:$SERIE ?obra ; pq:P1545 "1" . ?volume p:$SERIE ?s ; wdt:$AUTOR [] . FILTER NOT EXISTS { ?volume wdt:$DIRECAO [] } }
              BIND(COALESCE(?volume, ?obra) AS ?livro)
              { ?livro rdfs:label ?valor . BIND("nome" AS ?campo) }
              UNION { ?livro wdt:$AUTOR ?pessoa . ?pessoa rdfs:label ?valor . BIND("autor" AS ?campo) }
              UNION { ?obra rdfs:label ?valor . BIND("saga" AS ?campo) }
              UNION { ?a schema:about ?livro ; schema:isPartOf <https://pt.wikipedia.org/> ; schema:name ?valor . BIND("artigo" AS ?campo) }
              UNION { ?livro wikibase:sitelinks ?valor . BIND("fama" AS ?campo) }
              UNION { ?obra wdt:P31/wdt:P279* ?classe . FILTER(?classe IN (wd:$ESCRITO, wd:$COLECAO, ${FORA.joinToString { "wd:$it" }})) BIND(STR(?classe) AS ?valor) BIND("classe" AS ?campo) }
              FILTER(LANG(?valor) IN ("", ${Wikidata.IDIOMAS}))
            }
            """,
        )
        val obras = linhas.groupBy { it["obra"] }.values.mapNotNull { daObra ->
            val classes = daObra.filter { it["campo"] == "classe" }.mapTo(HashSet()) { it["valor"].orEmpty().substringAfterLast("/") }
            if (ESCRITO !in classes || FORA.any { it in classes }) return@mapNotNull null
            // Mais de um item pode dizer que é o primeiro da saga; vale o mais conhecido.
            val doLivro = daObra.groupBy { it["livro"] }.values.maxBy { l -> l.firstOrNull { it["campo"] == "fama" }?.get("valor")?.toIntOrNull() ?: 0 }
            Obra(doLivro, colecao = COLECAO in classes)
        }
        // Quando a saga e um livro dela aparecem juntos, o livro diz mais.
        val volumes = obras.filter { !it.colecao || it.temVolume }
        return volumes.ifEmpty { obras }.sortedBy { it.colecao }.distinctBy { it.livro }.mapNotNull { ler(it) }
    }

    private class Obra(val linhas: List<Map<String, String>>, val colecao: Boolean) {
        val livro = linhas.first()["livro"].orEmpty().substringAfterLast("/")
        val temVolume = linhas.first()["obra"] != linhas.first()["livro"]

        fun nome(campo: String, vararg idiomas: String) =
            idiomas.firstNotNullOfOrNull { i -> linhas.firstOrNull { it["campo"] == campo && it["idioma"] == i }?.get("valor") }
    }

    private suspend fun ler(obra: Obra): OriginalEncontrado? {
        val artigo = obra.linhas.firstOrNull { it["campo"] == "artigo" }?.get("valor")
        // O nome do Brasil é um extra: sem a Wikipédia, ficam os do Wikidata.
        val noBrasil = artigo?.let { try { wikipedia.pagina("pt", it)?.nomeNoBrasil } catch (_: IOException) { null } }
        val original = obra.nome("nome", "en", "mul")
        val traduzido = listOfNotNull(obra.nome("nome", "pt-br"), artigo, obra.nome("nome", "pt")).map { it.semParenteses() }.firstOrNull { it != original }
        val titulo = noBrasil ?: traduzido ?: original ?: return null
        val autores = obra.linhas.filter { it["campo"] == "autor" }.groupBy { it["pessoa"] }.values
            .mapNotNull { nomes -> nomes.minByOrNull { Wikidata.preferencia.indexOf(it["idioma"]) }?.get("valor") }
        return OriginalEncontrado(
            obra.livro, titulo, original ?: titulo, autores.joinToString(", "),
            if (obra.temVolume) obra.nome("saga", *Wikidata.preferencia.toTypedArray()).orEmpty() else "",
        )
    }

    private companion object {
        const val AUTOR = "P50"
        const val DIRECAO = "P57"
        const val SERIE = "P179"
        const val ESCRITO = "Q47461344"
        const val COLECAO = "Q277759"
        /** Quadrinhos, jogos e artigos de jornal também são obras escritas para o Wikidata. */
        val FORA = listOf("Q1004", "Q7889", "Q191067")
    }
}
