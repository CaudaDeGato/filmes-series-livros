package app.vereler.rede

import app.vereler.dominio.chaveDoTitulo
import app.vereler.dominio.normalizar
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [id] é o do TVmaze nas séries e o do Wikidata nos filmes. */
data class TituloEncontrado(
    val id: Int,
    val serie: Boolean,
    val titulo: String,
    val ano: String,
    val capaUrl: String?,
)

data class DadosFilme(
    val sinopse: String,
    val capaUrl: String?,
    val duracao: Int?,
    val lancamento: LocalDate?,
    val colecaoId: Int?,
    val colecaoNome: String?,
)

data class DadosSerie(
    val sinopse: String,
    val capaUrl: String?,
    val fundoUrl: String?,
    val encerrada: Boolean,
    /** O número da série no TheTVDB. */
    val tvdbId: Int?,
    /** Nas séries brasileiras e portuguesas, o TVmaze já dá os nomes em português. */
    val emPortugues: Boolean,
    val episodios: List<DadosEpisodio>,
)

data class DadosEpisodio(
    val temporada: Int,
    val numero: Int,
    val titulo: String,
    val sinopse: String,
    val imagem: String?,
    val exibicao: LocalDate?,
    val duracao: Int?,
)

/**
 * Filmes e séries, só com serviços abertos, sem cadastro nem chave: o Wikidata encontra os títulos e dá os dados
 * dos filmes, a Wikipédia em português dá o nome usado no Brasil, o resumo e o cartaz, e o TVmaze dá os episódios.
 */
class Catalogo(
    private val http: Http,
    private val wikidata: Wikidata = Wikidata(http),
    private val tvmaze: String = "https://api.tvmaze.com",
    private val wikipedia: (idioma: String) -> String = { "https://$it.wikipedia.org/w/api.php" },
) {
    // ---- Busca ----

    suspend fun buscar(texto: String): List<TituloEncontrado> = coroutineScope {
        val doWikidata = async { tentar { noWikidata(texto) } }
        val doTvmaze = async { tentar { noTvmaze(texto) } }
        val titulos = doWikidata.await()
        val series = doTvmaze.await()
        // Uma fonte fora do ar não impede a busca.
        if (titulos.isFailure && series.isFailure) throw titulos.exceptionOrNull()!!

        val imagens = series.getOrDefault(emptyList()).associate { it.id to it.image?.medium }
        val conhecidos = titulos.getOrDefault(emptyList()).map { (item, titulo) ->
            Candidato(titulo.copy(capaUrl = imagens[titulo.id].takeIf { titulo.serie } ?: titulo.capaUrl), item.nomes + titulo.titulo, item.fama)
        }
        val ids = conhecidos.filter { it.titulo.serie }.mapTo(HashSet()) { it.titulo.id }
        val outras = series.getOrDefault(emptyList()).filter { it.id !in ids }.map {
            Candidato(TituloEncontrado(it.id, true, it.name, it.premiered.orEmpty().take(4), it.image?.medium), listOf(it.name), 0)
        }
        ordenar(texto, conhecidos + outras)
    }

    private class Candidato(val titulo: TituloEncontrado, val nomes: List<String>, val fama: Int)

    /** Primeiro o nome igual ao procurado, depois o que contém a busca. O resto só aparece se não houver nada melhor. */
    private fun ordenar(texto: String, candidatos: List<Candidato>): List<TituloEncontrado> {
        val procurado = chaveDoTitulo(texto)
        val palavras = normalizar(texto).split(" ").filter { it.isNotEmpty() }
        val notas = candidatos.associateWith { c ->
            val nomes = c.nomes.map(::chaveDoTitulo)
            when {
                procurado in nomes -> 0
                nomes.any { nome -> palavras.all { it in nome } } -> 1
                else -> 2
            }
        }
        val limite = if (notas.values.any { it < 2 }) 1 else 2
        return candidatos.filter { notas.getValue(it) <= limite }
            .sortedWith(compareBy({ notas.getValue(it) }, { -it.fama })).map { it.titulo }.take(20)
    }

    private suspend fun noTvmaze(texto: String) =
        lerJson<List<Achado>>(http.texto("$tvmaze/search/shows", mapOf("q" to texto))).map { it.show }

    private suspend fun noWikidata(texto: String): List<Pair<Item, TituloEncontrado>> {
        val palavras = Wikidata.palavras(texto)
        if (palavras.isEmpty()) return emptyList()
        return titulos(
            lerItens(
                """
                SERVICE wikibase:mwapi {
                  bd:serviceParam wikibase:endpoint "www.wikidata.org" ; wikibase:api "Generator" ;
                    mwapi:generator "search" ; mwapi:gsrlimit "30" ;
                    mwapi:gsrsearch "$palavras haswbstatement:$DIRECAO|$TVMAZE" .
                  ?item wikibase:apiOutputItem mwapi:title .
                }
                OPTIONAL { ?item wdt:$TVMAZE ?tvmaze }
                FILTER(BOUND(?tvmaze) || EXISTS { $E_FILME })
                """,
            ),
        )
    }

    // ---- Filmes ----

    suspend fun filme(id: Int): DadosFilme {
        val linhas = wikidata.consultar(
            """
            SELECT ?dia ?lugar ?duracao ?saga ?sagaNome ?idioma ?filmes ?pt ?en WHERE {
              hint:Query hint:optimizer "None" .
              BIND(wd:Q$id AS ?item)
              { ?item p:P577 ?estreia . ?estreia psv:P577 ?valor . ?valor wikibase:timePrecision 11 ; wikibase:timeValue ?dia .
                OPTIONAL { ?estreia pq:P291 ?lugar } }
              UNION { ?item wdt:P2047 ?duracao }
              UNION { ?item wdt:$SERIE ?saga . ?saga wdt:P31/wdt:P279* wd:Q24856 ; rdfs:label ?sagaNome .
                BIND(LANG(?sagaNome) AS ?idioma) FILTER(?idioma IN (${Wikidata.IDIOMAS}))
                { SELECT ?saga (COUNT(DISTINCT ?outro) AS ?filmes) WHERE { wd:Q$id wdt:$SERIE ?saga . ?outro wdt:$SERIE ?saga ; wdt:$DIRECAO [] } GROUP BY ?saga } }
              UNION { ?a schema:about ?item ; schema:isPartOf <https://pt.wikipedia.org/> ; schema:name ?pt }
              UNION { ?a schema:about ?item ; schema:isPartOf <https://en.wikipedia.org/> ; schema:name ?en }
            }
            """,
        )
        val estreias = linhas.mapNotNull { l -> dataOuNulo(l["dia"])?.let { it to l["lugar"]?.substringAfterLast("/") } }
        // Um filme pode estar em uma trilogia e em uma franquia maior; vale a menor.
        val daSaga = linhas.filter { "saga" in it && (it["filmes"]?.toIntOrNull() ?: 0) > 1 }
            .sortedWith(compareBy({ it["filmes"]?.toIntOrNull() }, { Wikidata.preferencia.indexOf(it["idioma"]) }))
        val saga = daSaga.firstOrNull()
        val sagaId = saga?.get("saga")?.let(::numero)
        val pt = linhas.firstNotNullOfOrNull { it["pt"] }
        val en = linhas.firstNotNullOfOrNull { it["en"] }
        val pagina = pt?.let { tentar { paginas("pt", listOf(it))[it] }.getOrNull() }
        return DadosFilme(
            sinopse = pagina?.resumo.orEmpty(),
            capaUrl = pagina?.imagem ?: en?.let { tentar { paginas("en", listOf(it))[it] }.getOrNull()?.imagem },
            // Com mais de uma duração, a menor costuma ser a do cinema.
            duracao = linhas.mapNotNull { it["duracao"]?.toDoubleOrNull()?.toInt() }.filter { it in 1..1000 }.minOrNull(),
            lancamento = (estreias.filter { it.second == BRASIL }.ifEmpty { estreias }).minOfOrNull { it.first },
            colecaoId = sagaId,
            // Sem nome brasileiro no Wikidata, o começo comum dos títulos ("O Poderoso Chefão") diz mais que o de Portugal.
            colecaoNome = if (sagaId == null || saga["idioma"] == "pt-br") saga?.get("sagaNome")
            else tentar { comecoComum(filmesDaColecao(sagaId).map { it.titulo }) }.getOrNull() ?: saga["sagaNome"],
        )
    }

    suspend fun filmesDaColecao(id: Int): List<TituloEncontrado> =
        titulos(lerItens("?item wdt:$SERIE wd:Q$id . FILTER EXISTS { ?item wdt:$DIRECAO [] } FILTER EXISTS { $E_FILME }"))
            .sortedBy { (item, _) -> item.data ?: "9" }.map { it.second }

    private fun comecoComum(titulos: List<String>): String? {
        val palavras = titulos.map { it.split(" ") }
        if (palavras.size < 2) return null
        val iguais = palavras.first().indices.takeWhile { i -> palavras.all { it.getOrNull(i)?.let(::normalizar) == normalizar(palavras.first()[i]) } }
        return palavras.first().take(iguais.size).dropLastWhile { normalizar(it) in finaisSoltos }.joinToString(" ").trimEnd(':', ',', '-', '–', ' ')
            .takeIf { chaveDoTitulo(it).length >= 3 && chaveDoTitulo(it) !in finaisSoltos }
    }

    // ---- Séries ----

    /** Os [textos] vêm da Wikipédia. A atualização diária só precisa dos episódios, e passa sem eles. */
    suspend fun serie(id: Int, textos: Boolean = true): DadosSerie = coroutineScope {
        val emPortugues = async {
            if (!textos) return@async null
            tentar {
                wikidata.consultar(
                    """
                    SELECT ?pt WHERE { ?item wdt:$TVMAZE "$id" . ?a schema:about ?item ; schema:isPartOf <https://pt.wikipedia.org/> ; schema:name ?pt }
                    """,
                ).firstOrNull()?.get("pt")?.let { paginas("pt", listOf(it))[it]?.resumo }
            }.getOrNull()
        }
        val s = lerJson<Programa>(http.texto("$tvmaze/shows/$id?embed[]=episodes&embed[]=images"))
        DadosSerie(
            sinopse = emPortugues.await()?.ifEmpty { null } ?: semHtml(s.summary),
            capaUrl = s.image?.original ?: s.image?.medium,
            fundoUrl = s.extras.images.filter { it.type == "background" }.maxByOrNull { it.main }?.resolutions?.original?.url,
            encerrada = s.status == "Ended",
            tvdbId = s.externals.thetvdb,
            emPortugues = s.language == "Portuguese",
            episodios = s.extras.episodes.mapNotNull { e ->
                DadosEpisodio(
                    e.season, e.number ?: return@mapNotNull null,
                    e.name.orEmpty().takeUnless { nomeGenerico.matches(it) }.orEmpty(), semHtml(e.summary),
                    e.image?.original ?: e.image?.medium, dataOuNulo(e.airdate), e.runtime?.takeIf { it > 0 },
                )
            }.distinctBy { it.temporada to it.numero },
        )
    }

    // ---- Wikidata ----

    private class Item(
        val id: Int,
        val serie: Boolean,
        val br: String?,
        val outros: List<String>,
        val pt: String?,
        val original: String?,
        val artigoPt: String?,
        val artigoEn: String?,
        val data: String?,
        /** Em quantas Wikipédias o título aparece. */
        val fama: Int,
    ) {
        val nomes get() = listOfNotNull(br, pt, original, artigoPt?.semParenteses()) + outros
    }

    /** [onde] é o trecho da consulta que escolhe cada ?item. */
    private suspend fun lerItens(onde: String): List<Item> = wikidata.consultar(
        """
        SELECT ?item ?fama (SAMPLE(?tvmaze) AS ?serie) (MIN(?d) AS ?data) (SAMPLE(?nBr) AS ?br) (SAMPLE(?nPt) AS ?pt) (SAMPLE(?nMul) AS ?mul) (SAMPLE(?nEn) AS ?en)
          (GROUP_CONCAT(DISTINCT ?nOutro; separator="|") AS ?outros) (SAMPLE(?aPt) AS ?artigoPt) (SAMPLE(?aEn) AS ?artigoEn) WHERE {
          hint:Query hint:optimizer "None" .
          $onde
          ?item wikibase:sitelinks ?fama .
          OPTIONAL { ?item wdt:P577|wdt:P580 ?d }
          OPTIONAL { ?item rdfs:label ?nBr . FILTER(LANG(?nBr) = "pt-br") }
          OPTIONAL { ?item rdfs:label ?nPt . FILTER(LANG(?nPt) = "pt") }
          OPTIONAL { ?item rdfs:label ?nMul . FILTER(LANG(?nMul) = "mul") }
          OPTIONAL { ?item rdfs:label ?nEn . FILTER(LANG(?nEn) = "en") }
          OPTIONAL { ?item skos:altLabel ?nOutro . FILTER(LANG(?nOutro) = "pt-br") }
          OPTIONAL { ?x schema:about ?item ; schema:isPartOf <https://pt.wikipedia.org/> ; schema:name ?aPt }
          OPTIONAL { ?y schema:about ?item ; schema:isPartOf <https://en.wikipedia.org/> ; schema:name ?aEn }
        } GROUP BY ?item ?fama ORDER BY DESC(?fama) LIMIT 20
        """,
    ).mapNotNull { l ->
        val serie = l["serie"]?.toIntOrNull()
        Item(
            serie ?: l["item"]?.let(::numero) ?: return@mapNotNull null, serie != null, l["br"],
            l["outros"].orEmpty().split("|").filter { it.isNotEmpty() }, l["pt"], l["en"] ?: l["mul"],
            l["artigoPt"], l["artigoEn"], l["data"], l["fama"]?.toIntOrNull() ?: 0,
        )
    }

    private suspend fun titulos(itens: List<Item>): List<Pair<Item, TituloEncontrado>> = coroutineScope {
        // O nome e a miniatura são um extra: sem a Wikipédia, ficam os nomes do Wikidata.
        val pt = async { tentar { paginas("pt", itens.mapNotNull { it.artigoPt }) }.getOrDefault(emptyMap()) }
        val en = async { tentar { paginas("en", itens.filter { it.artigoPt == null }.mapNotNull { it.artigoEn }) }.getOrDefault(emptyMap()) }
        itens.mapNotNull { i ->
            val pagina = i.artigoPt?.let { pt.await()[it] }
            val titulo = pagina?.nomeNoBrasil
                // O nome brasileiro do Wikidata às vezes repete o original, e o traduzido fica entre os alternativos.
                ?: i.br?.takeIf { it != i.original } ?: i.outros.firstOrNull() ?: i.br
                ?: i.artigoPt?.semParenteses() ?: i.pt ?: i.original ?: return@mapNotNull null
            i to TituloEncontrado(i.id, i.serie, titulo, i.data.orEmpty().take(4), pagina?.imagem ?: i.artigoEn?.let { en.await()[it] }?.imagem)
        }
    }

    // ---- Wikipédia ----

    private class Pagina(val nomeNoBrasil: String?, val resumo: String, val imagem: String?)

    /** A Wikipédia limita os pedidos por minuto, e quem adiciona um título acabou de vê-lo na busca. */
    private val lidas = ConcurrentHashMap<String, Pagina>()

    private suspend fun paginas(idioma: String, titulos: List<String>): Map<String, Pagina> {
        val faltam = titulos.filter { !lidas.containsKey("$idioma:$it") }
        if (faltam.isNotEmpty()) pedirPaginas(idioma, faltam).forEach { (titulo, pagina) -> lidas["$idioma:$titulo"] = pagina }
        return titulos.mapNotNull { t -> lidas["$idioma:$t"]?.let { t to it } }.toMap()
    }

    private suspend fun pedirPaginas(idioma: String, titulos: List<String>): Map<String, Pagina> {
        val resposta = lerJson<RespostaWiki>(
            http.texto(
                wikipedia(idioma),
                mapOf(
                    "action" to "query", "format" to "json", "formatversion" to "2", "prop" to "extracts|pageimages",
                    "exintro" to "1", "explaintext" to "1", "exlimit" to "20",
                    "piprop" to "thumbnail", "pithumbsize" to "500", "pilimit" to "20", "pilicense" to "any",
                    "titles" to titulos.joinToString("|"),
                ),
            ),
        )
        return resposta.query.pages.associate { p ->
            val (nome, resumo) = separarNome(p.extract)
            p.title to Pagina(
                nomeNoBrasil = nome, resumo = resumo,
                imagem = p.thumbnail?.source?.substringBefore("?"),
            )
        }
    }

    private inline fun <T> tentar(bloco: () -> T): Result<T> = try {
        Result.success(bloco())
    } catch (e: IOException) {
        Result.failure(e)
    }

    private fun numero(endereco: String) = endereco.substringAfterLast("/Q").toIntOrNull()

    private fun semHtml(texto: String?) = texto.orEmpty().replace(Regex("</p>\\s*<p>"), "\n").replace(Regex("<[^>]*>"), "")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&").trim()

    @Serializable private data class Achado(val show: Programa)
    @Serializable private data class Programa(
        val id: Int,
        val name: String,
        val status: String? = null,
        val language: String? = null,
        val externals: Externos = Externos(),
        val premiered: String? = null,
        val image: Imagem? = null,
        val summary: String? = null,
        @SerialName("_embedded") val extras: Extras = Extras(),
    )
    @Serializable private data class Externos(val thetvdb: Int? = null)
    @Serializable private data class Extras(val episodes: List<Ep> = emptyList(), val images: List<Arte> = emptyList())
    @Serializable private data class Imagem(val medium: String? = null, val original: String? = null)
    @Serializable private data class Arte(val type: String? = null, val main: Boolean = false, val resolutions: Tamanhos = Tamanhos())
    @Serializable private data class Tamanhos(val original: Endereco? = null)
    @Serializable private data class Endereco(val url: String)
    @Serializable private data class Ep(
        val season: Int,
        val number: Int? = null,
        val name: String? = null,
        val summary: String? = null,
        val airdate: String? = null,
        val runtime: Int? = null,
        val image: Imagem? = null,
    )

    @Serializable private data class RespostaWiki(val query: Paginas = Paginas())
    @Serializable private data class Paginas(val pages: List<PaginaWiki> = emptyList())
    @Serializable private data class PaginaWiki(val title: String, val extract: String = "", val thumbnail: Miniatura? = null)
    @Serializable private data class Miniatura(val source: String)

    private companion object {
        const val DIRECAO = "P57"
        const val SERIE = "P179"
        const val TVMAZE = "P8600"
        const val BRASIL = "Q155"
        const val E_FILME = "?item wdt:P31/wdt:P279* wd:Q11424"
        val finaisSoltos = setOf("", "parte", "e", "o", "a", "os", "as", "um", "uma", "de", "do", "da", "dos", "das", "no", "na", "em", "the", "of", "and")
        val nomeGenerico = Regex("(Episode|Episódio|Capítulo) \\d+")

        fun String.semParenteses() = replace(Regex(" \\([^()]*\\)$"), "")
    }
}

/**
 * Tira do começo do artigo o nome usado no Brasil. A Wikipédia abre com "Fight Club (bra: Clube da Luta; prt: Clube
 * de Combate) é um filme…", mas cada artigo escreve esses parênteses de um jeito.
 */
internal fun separarNome(texto: String): Pair<String?, String> {
    val parenteses = parentesesDeNomes.find(texto)?.takeIf { achado -> texto.indexOf(" é ").let { it < 0 || achado.range.first < it } }
        ?: return null to texto.replace(espacos, " ").trim()
    val dentro = parenteses.value.trim().removeSurrounding("(", ")")
    val marca = marcaDoBrasil.find(dentro)
    val depois = marca?.let { dentro.substring(it.range.last + 1) }?.let { fimDoNome.split(it, 2).first() }?.trim(*pontas).orEmpty()
    val antes = marca?.let { dentro.substring(0, it.range.first) }?.substringAfterLast(";")?.trim(*pontas).orEmpty()
    val opcoes = depois.ifEmpty { antes }.split(" ou ")
    // "Frozen - Uma Aventura ou Frozen: Uma Aventura" são grafias; "Vivo ou Morto" é um nome só.
    val nome = if (opcoes.size > 1 && primeiraPalavra(opcoes[0]) == primeiraPalavra(opcoes[1])) opcoes[0] else opcoes.joinToString(" ou ")
    return nome.trim(*pontas).ifEmpty { null } to texto.removeRange(parenteses.range).replace(espacos, " ").trim()
}

private fun primeiraPalavra(texto: String) = normalizar(texto).substringBefore(" ")

private const val PORTUGAL = "(?:pr?t|PR?T|Portugal)"
private val espacos = Regex(" {2,}")
private val pontas = charArrayOf(' ', ',', ':', '"', '“', '”')
private val parentesesDeNomes = Regex(" ?\\((?=[^()]*\\b(?:bra?|BRA?|Brasil)\\b)(?:[^()]|\\([^()]*\\))*\\)")
/** Junta os países que dividem o mesmo nome, como em "bra/prt:" e "no Brasil e em Portugal". */
private val marcaDoBrasil = Regex("(?:\\bno )?\\b(?:bra?|BRA?|Brasil)\\b(?:\\s*/\\s*\\w+\\b)*(?:\\s+e\\s+(?:em\\s+)?Portugal\\b)?")
private val fimDoNome = Regex(";|\\s/\\s|(?:,?\\s+e)?(?:,?\\s+em)?\\s+\\b$PORTUGAL\\b")
