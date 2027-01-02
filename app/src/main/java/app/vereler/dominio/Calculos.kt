package app.vereler.dominio

import app.vereler.dados.Episodio
import app.vereler.dados.EpisodioVisto
import app.vereler.dados.Leitura
import app.vereler.dados.Livro
import app.vereler.dados.Original
import app.vereler.dados.OriginalCompleto
import app.vereler.dados.Reacao
import app.vereler.dados.Saga
import app.vereler.dados.Serie
import app.vereler.dados.SituacaoLeitura
import app.vereler.dados.StatusLivro
import app.vereler.dados.VolumeSaga
import java.text.Normalizer
import java.time.LocalDate

/** Resultado do ícone calculado de uma temporada, série ou série de filmes. */
sealed interface IconeCalculado {
    data class Unico(val reacao: Reacao) : IconeCalculado
    data object Divergente : IconeCalculado
}

/** Vale a primeira regra que se aplicar. Usa só inteiros, para 80% e 1/3 serem exatos. */
fun calcularIcone(reacoes: List<Reacao>): IconeCalculado? {
    val total = reacoes.size
    if (total == 0) return null
    val coracoes = reacoes.count { it == Reacao.CORACAO }
    val positivas = reacoes.filter { it == Reacao.CORACAO || it == Reacao.CIMA }
    val baixas = reacoes.count { it == Reacao.BAIXO }
    return when {
        coracoes * 5 >= total * 4 -> IconeCalculado.Unico(Reacao.CORACAO)
        positivas.size * 5 >= total * 4 -> media(positivas)
        baixas * 3 >= total && positivas.size * 3 >= total -> IconeCalculado.Divergente
        else -> media(reacoes)
    }
}

private fun media(reacoes: List<Reacao>): IconeCalculado {
    val soma = reacoes.sumOf { it.pontos }
    val arredondada = (2 * soma + reacoes.size) / (2 * reacoes.size) // meio arredonda para cima
    return IconeCalculado.Unico(Reacao.entries[arredondada - 1])
}

enum class StatusSerie(val rotulo: String) {
    QUERO("Quero ver"), VENDO("Vendo"), EM_DIA("Em dia"), ASSISTIDO("Assistido"), ABANDONADO("Abandonado")
}

fun Episodio.jaExibido(hoje: LocalDate) = exibicao != null && exibicao <= hoje

/** Série com os episódios. Status e progresso saem sempre dos episódios marcados. */
data class SerieCompleta(val serie: Serie, val episodios: List<EpisodioVisto>, val hoje: LocalDate) {
    private val regulares = episodios.filter { it.episodio.temporada > 0 }

    // Séries criadas à mão não têm datas: todo episódio conta como disponível.
    private fun disponivel(e: EpisodioVisto) =
        e.vezes > 0 || e.episodio.jaExibido(hoje) || (serie.catalogoId == null && e.episodio.exibicao == null)

    val disponiveis = regulares.filter(::disponivel)
    val vistos = disponiveis.count { it.vezesNaRodada > 0 }
    val progresso = if (disponiveis.isEmpty()) 0f else vistos.toFloat() / disponiveis.size

    /** O episódio seguinte ao último visto; se não houver, o primeiro que ficou para trás. */
    val proximo: EpisodioVisto? = run {
        val ultimo = disponiveis.indexOfLast { it.vezesNaRodada > 0 }
        disponiveis.drop(ultimo + 1).firstOrNull() ?: disponiveis.firstOrNull { it.vezesNaRodada == 0 }
    }

    val revendo = serie.rodada > 0 && proximo != null
    val status: StatusSerie = when {
        serie.abandonada -> StatusSerie.ABANDONADO
        regulares.none { it.vezes > 0 } -> StatusSerie.QUERO
        proximo != null -> StatusSerie.VENDO
        serie.encerrada -> StatusSerie.ASSISTIDO
        else -> StatusSerie.EM_DIA
    }
    val icone = calcularIcone(episodios.mapNotNull { it.episodio.reacao })
    val ultimoVisto: Long = episodios.maxOfOrNull { it.ultimoVisto ?: 0 } ?: 0

    val temporadas: List<Temporada> = episodios.groupBy { it.episodio.temporada }
        .map { (numero, lista) -> Temporada(numero, lista, lista.filter(::disponivel)) }
        .sortedBy { if (it.numero == 0) Int.MAX_VALUE else it.numero }

    fun estaDisponivel(e: EpisodioVisto) = disponivel(e)
}

data class Temporada(val numero: Int, val episodios: List<EpisodioVisto>, val disponiveis: List<EpisodioVisto>) {
    val nome get() = if (numero == 0) "Especiais" else "Temporada $numero"
    val vistos = disponiveis.count { it.vezesNaRodada > 0 }
    val completa get() = disponiveis.isNotEmpty() && vistos == disponiveis.size
    val icone = calcularIcone(episodios.mapNotNull { it.episodio.reacao })
}

fun Episodio.codigo() = if (temporada == 0) "Especial $numero" else "T$temporada · E$numero"

/** Saga com os volumes. Conta como lido o livro já terminado alguma vez, mesmo durante uma releitura. */
data class SagaCompleta(val saga: Saga, val volumes: List<Volume>) {
    val lidos = volumes.count { it.lido }
    val progresso = if (volumes.isEmpty()) 0f else lidos.toFloat() / volumes.size
}

data class Volume(val volume: VolumeSaga, val livro: Livro?, val lido: Boolean)

fun montarSagas(
    sagas: List<Saga>,
    volumes: List<VolumeSaga>,
    livros: List<Livro>,
    leituras: List<Leitura>,
): List<SagaCompleta> {
    val porId = livros.associateBy { it.id }
    val terminados = terminados(leituras)
    val porSaga = volumes.groupBy { it.sagaId }
    return sagas.map { saga ->
        SagaCompleta(
            saga,
            porSaga[saga.id].orEmpty().map { v ->
                val livro = porId[v.livroId]
                Volume(v, livro, livro.jaLido(terminados))
            },
        )
    }
}

private fun terminados(leituras: List<Leitura>) =
    leituras.filter { it.situacao == SituacaoLeitura.CONCLUIDA }.mapTo(HashSet()) { it.livroId }

private fun Livro?.jaLido(terminados: Set<Long>) = this != null && (status == StatusLivro.LIDO || id in terminados)

fun montarOriginais(originais: List<Original>, livros: List<Livro>, leituras: List<Leitura>): List<OriginalCompleto> {
    val porId = livros.associateBy { it.id }
    val terminados = terminados(leituras)
    return originais.filter { !it.dispensado }.map { o -> porId[o.livroId].let { OriginalCompleto(o, it, it.jaLido(terminados)) } }
}

/** Reconhece o livro original pelo título, em qualquer idioma guardado, e pelo sobrenome de um dos autores. */
fun Original.eh(livro: Livro): Boolean {
    fun sobrenomes(autores: String) = autores.split(",").map { normalizar(it).substringAfterLast(" ") }.filter { it.isNotEmpty() }
    val titulos = setOf(chaveDoTitulo(titulo), chaveDoTitulo(tituloIngles))
    val doLivro = listOf(livro.titulo, livro.outroTitulo).flatMap { listOf(it, it.substringBefore(":").substringBefore("(")) }.map(::chaveDoTitulo)
    return doLivro.any { it.isNotEmpty() && it in titulos } && sobrenomes(autores).any { it in sobrenomes(livro.autores) }
}

private val acentos = Regex("\\p{M}+")
private val naoLetras = Regex("[^\\p{L}\\p{N}]+")

/** Para comparar títulos e nomes sem acento, maiúscula nem pontuação. */
fun normalizar(texto: String): String =
    Normalizer.normalize(texto, Normalizer.Form.NFD).replace(acentos, "").lowercase().replace(naoLetras, " ").trim()

private val artigoInicial = Regex("^(o|a|os|as|um|uma|the|an) (?=.)")

/** Para reconhecer o mesmo título com ou sem artigo, como "Messias de Duna" e "O Messias de Duna". */
fun chaveDoTitulo(titulo: String): String = normalizar(titulo).replace(artigoInicial, "")
