package app.vereler.rede

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.Serializable

/** Título e resumo em um idioma. Vazio é o que não foi encontrado. */
data class Textos(val titulo: String = "", val sinopse: String = "")

/** O começo e a imagem dos artigos da Wikipédia em cada idioma. */
class Wikipedia(private val http: Http, private val endereco: (idioma: String) -> String = { "https://$it.wikipedia.org/w/api.php" }) {

    class Pagina(val nomeNoBrasil: String?, val resumo: String, val imagem: String?)

    /** A Wikipédia limita os pedidos por minuto, e quem adiciona um título acabou de vê-lo na busca. */
    private val lidas = ConcurrentHashMap<String, Pagina>()

    suspend fun pagina(idioma: String, titulo: String) = paginas(idioma, listOf(titulo))[titulo]

    suspend fun paginas(idioma: String, titulos: List<String>): Map<String, Pagina> {
        val faltam = titulos.filter { !lidas.containsKey("$idioma:$it") }
        if (faltam.isNotEmpty()) pedir(idioma, faltam).forEach { (titulo, pagina) -> lidas["$idioma:$titulo"] = pagina }
        return titulos.mapNotNull { t -> lidas["$idioma:$t"]?.let { t to it } }.toMap()
    }

    private suspend fun pedir(idioma: String, titulos: List<String>): Map<String, Pagina> {
        val resposta = lerJson<Resposta>(
            http.texto(
                endereco(idioma),
                mapOf(
                    "action" to "query", "format" to "json", "formatversion" to "2", "prop" to "extracts|pageimages",
                    "exintro" to "1", "explaintext" to "1", "exlimit" to "20",
                    "piprop" to "thumbnail", "pithumbsize" to "500", "pilimit" to "20", "pilicense" to "any",
                    "titles" to titulos.joinToString("|"),
                ),
            ),
        )
        return resposta.query.pages.associate { p ->
            val (nome, resumo) = separarNome(if (idioma == "en") p.extract.replace(nomeOriginal, "$1") else p.extract)
            p.title to Pagina(nomeNoBrasil = nome, resumo = resumo, imagem = p.thumbnail?.source?.substringBefore("?"))
        }
    }

    private companion object {
        /** "Money Heist (Spanish: La casa de papel, …) is a…": o nome original e a pronúncia só atrapalham o resumo. */
        val nomeOriginal = Regex("^([^.(]{1,120}) \\((?:[^()]|\\([^()]*\\))*\\)(?=,? (?:is|was|are)\\b)")
    }

    @Serializable private data class Resposta(val query: Paginas = Paginas())
    @Serializable private data class Paginas(val pages: List<PaginaWiki> = emptyList())
    @Serializable private data class PaginaWiki(val title: String, val extract: String = "", val thumbnail: Miniatura? = null)
    @Serializable private data class Miniatura(val source: String)
}

/** "Duna (livro)" vira "Duna". */
internal fun String.semParenteses() = replace(Regex(" \\([^()]*\\)$"), "")
