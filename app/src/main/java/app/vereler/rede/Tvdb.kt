package app.vereler.rede

import kotlinx.serialization.Serializable

/**
 * Nomes e resumos de episódios do TheTVDB. A chave gratuita é de quem usa o app, fica só no aparelho, e sem ela
 * esta fonte é pulada.
 */
class Tvdb(
    private val http: Http,
    private val chave: suspend () -> String,
    private val endereco: String = "https://api4.thetvdb.com/v4",
) {
    /** Vale por um mês; guardada com a chave que a criou, para uma troca de chave não usar a antiga. */
    private var entrada: Pair<String, String>? = null

    /** Confere a [chave] com o serviço. */
    suspend fun entrar(chave: String): String = try {
        val corpo = json.encodeToString(Chave(chave))
        lerJson<Entrada>(http.texto("$endereco/login", corpo = corpo)).data.token.also { entrada = chave to it }
    } catch (e: ErroRede) {
        if (e.codigo == 401) throw ErroRede("O TheTVDB não aceitou esta chave.", e, 401)
        throw e
    }

    /** Nulo quando não há chave cadastrada. */
    suspend fun episodios(serie: Int): List<EpisodioAchado>? {
        val chave = chave().ifEmpty { return null }
        // No TheTVDB, "pt" é o português do Brasil e "por" é o de Portugal.
        val doBrasil = noIdioma(chave, serie, "pt")
        if (doBrasil.isNotEmpty() && doBrasil.all { it.titulo.isNotEmpty() }) return doBrasil
        val dePortugal = noIdioma(chave, serie, "por")
        val outros = dePortugal.associateBy { it.temporada to it.numero }
        return doBrasil.map { e ->
            val outro = outros[e.temporada to e.numero]
            e.copy(titulo = e.titulo.ifEmpty { outro?.titulo.orEmpty() }, sinopse = e.sinopse.ifEmpty { outro?.sinopse.orEmpty() })
        }.ifEmpty { dePortugal }
    }

    private suspend fun noIdioma(chave: String, serie: Int, idioma: String): List<EpisodioAchado> {
        val lidos = mutableListOf<Ep>()
        try {
            for (pagina in 0 until 20) {
                val resposta = pedir(chave, "$endereco/series/$serie/episodes/default/$idioma", pagina)
                lidos += resposta.data.episodes
                if (resposta.links?.next.isNullOrEmpty() || resposta.data.episodes.isEmpty()) break
            }
        } catch (e: ErroRede) {
            if (e.codigo != 400 && e.codigo != 404) throw e // sem tradução para este idioma
        }
        return lidos.mapNotNull { e ->
            EpisodioAchado(
                e.seasonNumber ?: return@mapNotNull null, e.number ?: return@mapNotNull null,
                dia = dataOuNulo(e.aired), titulo = e.name.orEmpty().trim(), sinopse = e.overview.orEmpty().trim(),
            )
        }
    }

    private suspend fun pedir(chave: String, url: String, pagina: Int): Resposta {
        suspend fun com(token: String) =
            lerJson<Resposta>(http.texto(url, mapOf("page" to "$pagina"), mapOf("Authorization" to "Bearer $token")))
        val guardada = entrada?.takeIf { it.first == chave }?.second
        return try {
            com(guardada ?: entrar(chave))
        } catch (e: ErroRede) {
            if (e.codigo != 401 || guardada == null) throw e
            com(entrar(chave)) // a entrada guardada venceu
        }
    }

    @Serializable private data class Chave(val apikey: String)
    @Serializable private data class Entrada(val data: Token)
    @Serializable private data class Token(val token: String)
    @Serializable private data class Resposta(val data: Dados = Dados(), val links: Paginas? = null)
    @Serializable private data class Dados(val episodes: List<Ep> = emptyList())
    @Serializable private data class Paginas(val next: String? = null)
    @Serializable private data class Ep(
        val seasonNumber: Int? = null,
        val number: Int? = null,
        val name: String? = null,
        val overview: String? = null,
        val aired: String? = null,
    )
}
