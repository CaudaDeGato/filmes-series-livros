package app.vereler.rede

import app.vereler.dominio.chaveDoTitulo
import app.vereler.dominio.normalizar
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.serialization.Serializable

/** Episódio registrado que procura nome ([titulo]) e resumo em português. [original] é o nome que o TVmaze dá. */
data class EpisodioProcurado(
    val temporada: Int,
    val numero: Int,
    val original: String,
    val exibicao: LocalDate?,
    val titulo: String = "",
    val sinopse: String = "",
)

/** Episódio como está em uma das fontes em português. */
data class EpisodioAchado(
    val temporada: Int? = null,
    val numero: Int? = null,
    val original: String = "",
    val dia: LocalDate? = null,
    val titulo: String = "",
    val sinopse: String = "",
)

/** Procura os nomes e resumos dos episódios em português: TheTVDB, depois Wikipédia, depois Wikidata. */
class Portugues(
    private val http: Http,
    private val wikidata: Wikidata,
    private val tvdb: Tvdb,
    private val wikipedia: String = "https://pt.wikipedia.org/w/api.php",
) {
    /** [completo] é falso quando alguma fonte não respondeu, e vale a pena tentar de novo logo. */
    class Resultado(val episodios: List<EpisodioProcurado>, val completo: Boolean)

    suspend fun procurar(tvmazeId: Int, tvdbId: Int?, episodios: List<EpisodioProcurado>): Resultado {
        var atuais = episodios
        var completo = true
        suspend fun fonte(buscar: suspend () -> List<EpisodioAchado>) {
            // Cada fonte só completa o que faltou na anterior.
            if (atuais.none { it.titulo.isEmpty() || it.sinopse.isEmpty() }) return
            try {
                atuais = completar(atuais, buscar())
            } catch (e: IOException) {
                // Com a chave errada, insistir não adianta: as outras fontes seguem.
                if ((e as? ErroRede)?.codigo != 401) completo = false
            }
        }
        if (tvdbId != null) fonte { tvdb.episodios(tvdbId).orEmpty() }
        fonte { naWikipedia(tvmazeId, tvdbId) }
        if (atuais.any { it.titulo.isEmpty() && it.original.isNotEmpty() }) fonte { noWikidata(tvmazeId, tvdbId) }
        return Resultado(atuais, completo)
    }

    private fun serie(tvmazeId: Int, tvdbId: Int?) =
        "{ ?s wdt:P8600 \"$tvmazeId\" }" + if (tvdbId == null) "" else " UNION { ?s wdt:P4835 \"$tvdbId\" }"

    private suspend fun naWikipedia(tvmazeId: Int, tvdbId: Int?): List<EpisodioAchado> {
        val artigos = wikidata.consultar(
            """
            SELECT DISTINCT ?daSerie ?nome WHERE {
              hint:Query hint:optimizer "None" .
              ${serie(tvmazeId, tvdbId)}
              { ?artigo schema:about ?s ; $NOME . BIND(true AS ?daSerie) }
              UNION { ?s wdt:P1811 ?x . ?artigo schema:about ?x ; $NOME }
              UNION { ?x wdt:P179 ?s ; wdt:P31 wd:Q3464665 . ?artigo schema:about ?x ; $NOME }
            }
            """,
        )
        if (artigos.isEmpty()) return emptyList()
        val daSerie = artigos.firstOrNull { "daSerie" in it }?.getValue("nome")
        // Nem toda lista de episódios está ligada à série no Wikidata, mas o nome do artigo segue um padrão.
        val lista = daSerie?.let { "Lista de episódios de " + it.replace(Regex(" \\([^()]*\\)$"), "") }
        val lidos = wikitextos((artigos.map { it.getValue("nome") } + listOfNotNull(lista)).distinct())
        val incluidos = lidos.values.flatMap(::artigosIncluidos).distinct() - lidos.keys
        return (lidos + wikitextos(incluidos)).flatMap { (artigo, texto) -> episodiosDoArtigo(artigo, texto) }
    }

    private suspend fun wikitextos(titulos: List<String>): Map<String, String> = titulos.chunked(10).flatMap { grupo ->
        lerJson<Resposta>(
            http.texto(
                wikipedia,
                mapOf(
                    "action" to "query", "format" to "json", "formatversion" to "2", "redirects" to "1", "prop" to "revisions",
                    "rvprop" to "content", "rvslots" to "main", "titles" to grupo.joinToString("|"),
                ),
            ),
        ).query.pages.mapNotNull { p -> p.revisions.firstOrNull()?.slots?.main?.content?.let { p.title to it } }
    }.toMap()

    private suspend fun noWikidata(tvmazeId: Int, tvdbId: Int?): List<EpisodioAchado> = wikidata.consultar(
        """
        SELECT ?temporada ?numero (SAMPLE(?nEn) AS ?en) (SAMPLE(?nBr) AS ?br) (SAMPLE(?nPt) AS ?pt) WHERE {
          hint:Query hint:optimizer "None" .
          ${serie(tvmazeId, tvdbId)}
          ?daSerie ps:P179 ?s ; pq:P1545 ?temporada . ?t p:P179 ?daSerie .
          ?daTemporada ps:P4908 ?t ; pq:P1545 ?numero . ?x p:P4908 ?daTemporada .
          OPTIONAL { ?x rdfs:label ?nBr . FILTER(LANG(?nBr) = "pt-br") }
          OPTIONAL { ?x rdfs:label ?nPt . FILTER(LANG(?nPt) = "pt") }
          FILTER(BOUND(?nBr) || BOUND(?nPt))
          OPTIONAL { ?x rdfs:label ?nEn . FILTER(LANG(?nEn) = "en") }
        } GROUP BY ?x ?temporada ?numero
        """,
    ).map { l ->
        val original = l["en"].orEmpty()
        // Muitos rótulos "em português" só repetem o nome em inglês.
        val nome = listOfNotNull(l["br"], l["pt"]).firstOrNull { chaveDoTitulo(it) != chaveDoTitulo(original) }.orEmpty()
        EpisodioAchado(l["temporada"]?.toIntOrNull(), l["numero"]?.toIntOrNull(), original, titulo = nome.replace(Regex(" \\([^()]*\\)$"), ""))
    }

    private companion object {
        const val NOME = "schema:isPartOf <https://pt.wikipedia.org/> ; schema:name ?nome"
    }

    @Serializable private data class Resposta(val query: Paginas = Paginas())
    @Serializable private data class Paginas(val pages: List<Pagina> = emptyList())
    @Serializable private data class Pagina(val title: String, val revisions: List<Revisao> = emptyList())
    @Serializable private data class Revisao(val slots: Partes = Partes())
    @Serializable private data class Partes(val main: Texto = Texto())
    @Serializable private data class Texto(val content: String = "")
}

private fun completar(episodios: List<EpisodioProcurado>, achados: List<EpisodioAchado>): List<EpisodioProcurado> {
    val pares = casar(episodios, achados)
    return episodios.mapIndexed { i, e ->
        val a = pares[i] ?: return@mapIndexed e
        e.copy(
            titulo = e.titulo.ifEmpty { nomeEmPortugues(e.original, a) },
            sinopse = e.sinopse.ifEmpty { a.sinopse.takeUnless(::pareceIngles).orEmpty() },
        )
    }
}

private fun nomeEmPortugues(original: String, achado: EpisodioAchado): String {
    val chave = chaveDoTitulo(original)
    return when {
        chaveDoTitulo(achado.titulo) != chave -> achado.titulo.takeUnless(::pareceIngles).orEmpty()
        // Alguns artigos trocam os campos: o nome em português vem primeiro, e o original como alternativo.
        chave.isNotEmpty() && chaveDoTitulo(achado.original) != chave -> achado.original
        else -> "" // a fonte só repete o nome original
    }
}

/**
 * Descobre qual achado corresponde a cada episódio. As fontes nem sempre dividem as temporadas do mesmo jeito, então o
 * nome original vale mais que o número, e o número só vale se a data não o desmentir.
 */
internal fun casar(episodios: List<EpisodioProcurado>, achados: List<EpisodioAchado>): Map<Int, EpisodioAchado> {
    val pares = HashMap<Int, EpisodioAchado>()
    val livres = achados.indices.toMutableSet()
    fun juntar(i: Int, j: Int) { pares[i] = achados[j]; livres -= j }
    fun faltam() = episodios.indices.filter { it !in pares }

    val porNome = livres.groupBy { chaveDoTitulo(achados[it].original) }
    faltam().groupBy { chaveDoTitulo(episodios[it].original) }.forEach { (nome, iguais) ->
        val outros = porNome[nome].orEmpty()
        if (nome.isNotEmpty() && iguais.size == 1 && outros.size == 1) juntar(iguais.single(), outros.single())
    }
    val porNumero = livres.groupBy { achados[it].temporada to achados[it].numero }
    for (i in faltam()) {
        val e = episodios[i]
        porNumero[e.temporada to e.numero]?.firstOrNull { it in livres && combinam(e, achados[it]) }?.let { juntar(i, it) }
    }
    // Temporadas divididas de outro jeito: se o dia tem a mesma quantidade de episódios, vale a posição nele.
    val porDia = achados.indices.groupBy { achados[it].dia }
    episodios.indices.groupBy { episodios[it].exibicao }.forEach { (dia, doDia) ->
        val outros = porDia[dia].orEmpty()
        if (dia != null && outros.size == doDia.size) doDia.zip(outros).forEach { (i, j) -> if (i !in pares && j in livres) juntar(i, j) }
    }
    return pares
}

private fun combinam(e: EpisodioProcurado, a: EpisodioAchado): Boolean {
    if (e.exibicao != null && a.dia != null) return abs(ChronoUnit.DAYS.between(e.exibicao, a.dia)) <= 2 // fuso e pré-estreia
    if (e.original.isEmpty() || a.original.isEmpty()) return true
    val palavras = normalizar(e.original).split(" ").toSet()
    return normalizar("${a.original} ${a.titulo}").split(" ").any { it.length > 2 && it in palavras }
}

/** Há resumos em inglês nos campos em português. Na dúvida, o texto é aceito. */
internal fun pareceIngles(texto: String): Boolean {
    val palavras = normalizar(texto).split(" ")
    return palavras.count { it in doIngles } > palavras.count { it in doPortugues }
}

private val doIngles = setOf("the", "and", "of", "with", "his", "her", "is", "to", "in", "for", "from", "their", "they", "he", "she", "at", "on", "an", "by")
private val doPortugues = setOf("de", "que", "um", "uma", "com", "para", "em", "na", "no", "do", "da", "os", "as", "e", "o", "seu", "sua", "por", "ao", "nao", "se")

internal fun dataOuNulo(texto: String?): LocalDate? = try {
    texto?.takeIf { it.length >= 10 }?.let { LocalDate.parse(it.take(10)) }
} catch (_: DateTimeParseException) {
    null
}
