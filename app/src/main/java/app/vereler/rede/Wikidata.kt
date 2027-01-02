package app.vereler.rede

import kotlinx.serialization.Serializable

/** Serviço de consultas do Wikidata. Ele também faz a busca por texto; a API comum limita muito os pedidos sem conta. */
class Wikidata(private val http: Http, private val endereco: String = "https://query.wikidata.org/sparql") {

    suspend fun consultar(consulta: String): List<Map<String, String>> =
        lerJson<Resposta>(http.texto(endereco, mapOf("format" to "json", "query" to consulta.trimIndent())))
            .results.bindings.map { linha -> linha.mapValues { it.value.value } }

    @Serializable private data class Resposta(val results: Linhas)
    @Serializable private data class Linhas(val bindings: List<Map<String, Valor>> = emptyList())
    @Serializable private data class Valor(val value: String)

    companion object {
        val preferencia = listOf("pt-br", "pt", "mul", "en")
        val IDIOMAS = preferencia.joinToString { "\"$it\"" }

        /** Só letras e números: aspas e operadores mudariam a consulta. */
        fun palavras(texto: String) = texto.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim()
    }
}
