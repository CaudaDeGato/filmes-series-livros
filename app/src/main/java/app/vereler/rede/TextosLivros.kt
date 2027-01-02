package app.vereler.rede

import app.vereler.dados.Idioma
import app.vereler.dominio.chaveDoTitulo
import app.vereler.dominio.normalizar
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Título e sinopse de um livro em português ou inglês. A Open Library tem as edições de cada idioma; o Wikidata e a
 * Wikipédia completam.
 */
class TextosLivros(private val livros: BuscaLivros, private val wikidata: Wikidata, private val wikipedia: Wikipedia) {

    /** Falha só quando nenhuma fonte responde. */
    suspend fun buscar(origem: String?, isbn: String?, titulo: String, autores: String, idioma: Idioma): Textos = coroutineScope {
        val ingles = idioma == Idioma.INGLES
        val procura = if (origem?.startsWith("/works/") == true) Result.success(origem) else tentar { livros.obra(isbn, titulo, autores) }
        val obra = procura.getOrNull()
        val edicao = async { tentar { obra?.let { livros.tituloDaEdicao(it, idioma) } } }
        val item = async { tentar { noWikidata(obra, titulo, autores) } }
        val daFonte = async { tentar { if (ingles) obra?.let { livros.descricao(it) } else livros.sinopseEmPortugues(titulo, autores) } }
        val respostas = listOf(procura, edicao.await(), item.await(), daFonte.await())
        if (respostas.all { it.isFailure }) throw respostas.last().exceptionOrNull()!!

        val dados = item.await().getOrNull().orEmpty()
        val artigo = dados[if (ingles) "artigoEn" else "artigoPt"]
        val original = dados["en"] ?: dados["mul"]
        // O nome brasileiro do Wikidata às vezes só repete o original.
        val nome = if (ingles) original else dados["br"]?.takeIf { it != original }
        val sinopse = daFonte.await().getOrNull()?.takeIf { it.isNotEmpty() && pareceIngles(it) == ingles }
            ?: artigo?.let { tentar { wikipedia.pagina(idioma.codigo, it)?.resumo }.getOrNull() }
        Textos(
            nome ?: edicao.await().getOrNull() ?: artigo?.semParenteses() ?: dados["pt"]?.takeIf { !ingles } ?: "",
            sinopse.orEmpty(),
        )
    }

    private suspend fun <T> tentar(bloco: suspend () -> T): Result<T> = try {
        Result.success(bloco())
    } catch (e: IOException) {
        Result.failure(e)
    }

    /** O livro pelo número da Open Library ou, sem ele, pelo título e autor. */
    private suspend fun noWikidata(obra: String?, titulo: String, autores: String): Map<String, String>? {
        obra?.let { dados("?livro wdt:P648 \"${it.substringAfterLast("/")}\" .").firstOrNull() }?.let { return it }
        // O começo antes dos dois-pontos pode ser o nome da saga, que é outra obra; o resto pode ser o do livro.
        val semExtra = titulo.substringBefore("(").trim()
        val palavras = Wikidata.palavras(semExtra)
        val pessoas = autores.split(",").map(::normalizar).filter { it.isNotEmpty() }
        if (palavras.isEmpty() || pessoas.isEmpty()) return null
        val procurados = setOf(chaveDoTitulo(semExtra), chaveDoTitulo(semExtra.substringAfter(":")))
        return dados(
            """
            SERVICE wikibase:mwapi {
              bd:serviceParam wikibase:endpoint "www.wikidata.org" ; wikibase:api "Generator" ;
                mwapi:generator "search" ; mwapi:gsrlimit "10" ; mwapi:gsrsearch "$palavras haswbstatement:P50" .
              ?livro wikibase:apiOutputItem mwapi:title .
            }
            FILTER NOT EXISTS { ?livro wdt:P57 [] }
            """,
        ).firstOrNull { l ->
            l["nomes"].orEmpty().split("|").any { chaveDoTitulo(it) in procurados } &&
                l["autores"].orEmpty().split("|").any { normalizar(it) in pessoas }
        }
    }

    private suspend fun dados(onde: String) = wikidata.consultar(
        """
        SELECT ?livro (SAMPLE(?nBr) AS ?br) (SAMPLE(?nPt) AS ?pt) (SAMPLE(?nEn) AS ?en) (SAMPLE(?nMul) AS ?mul)
          (SAMPLE(?aPt) AS ?artigoPt) (SAMPLE(?aEn) AS ?artigoEn)
          (GROUP_CONCAT(DISTINCT ?nome; separator="|") AS ?nomes) (GROUP_CONCAT(DISTINCT ?autor; separator="|") AS ?autores) WHERE {
          hint:Query hint:optimizer "None" .
          $onde
          OPTIONAL { ?livro rdfs:label ?nBr . FILTER(LANG(?nBr) = "pt-br") }
          OPTIONAL { ?livro rdfs:label ?nPt . FILTER(LANG(?nPt) = "pt") }
          OPTIONAL { ?livro rdfs:label ?nEn . FILTER(LANG(?nEn) = "en") }
          OPTIONAL { ?livro rdfs:label ?nMul . FILTER(LANG(?nMul) = "mul") }
          OPTIONAL { ?x schema:about ?livro ; schema:isPartOf <https://pt.wikipedia.org/> ; schema:name ?aPt }
          OPTIONAL { ?y schema:about ?livro ; schema:isPartOf <https://en.wikipedia.org/> ; schema:name ?aEn }
          OPTIONAL { ?livro rdfs:label|skos:altLabel ?nome . FILTER(LANG(?nome) IN (${Wikidata.IDIOMAS})) }
          OPTIONAL { ?livro wdt:P50 ?pessoa . ?pessoa rdfs:label|skos:altLabel ?autor . FILTER(LANG(?autor) IN (${Wikidata.IDIOMAS})) }
        } GROUP BY ?livro
        """,
    )
}
