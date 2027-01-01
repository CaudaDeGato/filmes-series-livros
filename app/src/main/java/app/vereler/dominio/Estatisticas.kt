package app.vereler.dominio

import app.vereler.dados.EpisodioVisto
import app.vereler.dados.Filme
import app.vereler.dados.Formato
import app.vereler.dados.Leitura
import app.vereler.dados.Livro
import app.vereler.dados.Reacao
import app.vereler.dados.Serie
import app.vereler.dados.SituacaoLeitura
import app.vereler.dados.Visto

/** Números de filmes e séries em um ano, ou de sempre quando [ano] é nulo. */
data class NumerosFilmes(
    val ano: Int?,
    val minutos: Int,
    val filmes: Int,
    val episodios: Int,
    val reassistidos: Int,
    /** Minutos por mês; vazio quando [ano] é nulo. */
    val porMes: List<Int>,
    val seriesMaisVistas: List<Pair<Serie, Int>>,
    val filmesAmados: List<Filme>,
    val reacoes: Map<Reacao, Int>,
)

fun anosComVistos(vistos: List<Visto>) = vistos.mapNotNull { it.data?.year }.distinct().sortedDescending()
fun anosComLeituras(leituras: List<Leitura>) = leituras.concluidas().mapNotNull { it.fim?.year }.distinct().sortedDescending()

private fun List<Leitura>.concluidas() = filter { it.situacao == SituacaoLeitura.CONCLUIDA }

fun numerosFilmes(
    ano: Int?,
    vistos: List<Visto>,
    filmes: List<Filme>,
    series: List<Serie>,
    episodios: List<EpisodioVisto>,
): NumerosFilmes {
    val filmePorId = filmes.associateBy { it.id }
    val episodioPorId = episodios.associate { it.episodio.id to it.episodio }
    val seriePorId = series.associateBy { it.id }
    val noPeriodo = vistos.filter { ano == null || it.data?.year == ano }
    fun minutos(v: Visto) = filmePorId[v.filmeId]?.duracao ?: episodioPorId[v.episodioId]?.duracao ?: 0

    // A primeira vez de cada título é a mais antiga registrada; as outras são reassistidas.
    val primeiras = vistos.groupBy { it.filmeId to it.episodioId }
        .mapTo(HashSet()) { (_, v) -> v.minWith(compareBy(nullsFirst()) { x: Visto -> x.data }).id }
    val filmesVistos = noPeriodo.mapNotNull { filmePorId[it.filmeId] }.distinct()
    val episodiosVistos = noPeriodo.mapNotNull { episodioPorId[it.episodioId] }

    return NumerosFilmes(
        ano = ano,
        minutos = noPeriodo.sumOf(::minutos),
        filmes = noPeriodo.count { it.filmeId != null },
        episodios = episodiosVistos.size,
        reassistidos = noPeriodo.count { it.id !in primeiras },
        porMes = if (ano == null) emptyList() else
            (1..12).map { mes -> noPeriodo.filter { it.data?.monthValue == mes }.sumOf(::minutos) },
        seriesMaisVistas = episodiosVistos.groupingBy { it.serieId }.eachCount().entries
            .sortedByDescending { it.value }.take(5)
            .mapNotNull { (id, n) -> seriePorId[id]?.let { it to n } },
        filmesAmados = filmesVistos.filter { it.reacao == Reacao.CORACAO },
        reacoes = (filmesVistos.mapNotNull { it.reacao } + episodiosVistos.distinct().mapNotNull { it.reacao })
            .groupingBy { it }.eachCount(),
    )
}

data class NumerosLivros(
    val ano: Int?,
    val lidos: Int,
    val paginas: Int,
    val releituras: Int,
    val abandonados: Int,
    /** Livros por mês; vazio quando [ano] é nulo. */
    val porMes: List<Int>,
    val autores: List<Pair<String, Int>>,
    val amados: List<Livro>,
    val reacoes: Map<Reacao, Int>,
    val formatos: Map<Formato, Int>,
)

fun numerosLivros(ano: Int?, leituras: List<Leitura>, livros: List<Livro>): NumerosLivros {
    val livroPorId = livros.associateBy { it.id }
    val doPeriodo = leituras.filter { ano == null || it.fim?.year == ano }
    val concluidas = doPeriodo.concluidas()
    val primeiras = leituras.concluidas().groupBy { it.livroId }
        .mapTo(HashSet()) { (_, l) -> l.minWith(compareBy(nullsFirst()) { x: Leitura -> x.fim }).id }
    val lidos = concluidas.mapNotNull { livroPorId[it.livroId] }
    val distintos = lidos.distinct()
    return NumerosLivros(
        ano = ano,
        lidos = concluidas.size,
        paginas = lidos.sumOf { it.paginas ?: 0 },
        releituras = concluidas.count { it.id !in primeiras },
        abandonados = doPeriodo.count { it.situacao == SituacaoLeitura.ABANDONADA },
        porMes = if (ano == null) emptyList() else (1..12).map { mes -> concluidas.count { it.fim?.monthValue == mes } },
        autores = distintos.flatMap { it.autores.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(5),
        amados = distintos.filter { it.reacao == Reacao.CORACAO },
        reacoes = distintos.mapNotNull { it.reacao }.groupingBy { it }.eachCount(),
        formatos = concluidas.mapNotNull { it.formato }.groupingBy { it }.eachCount(),
    )
}

/** Livros terminados no ano, para a meta. Releituras contam. */
fun lidosNoAno(leituras: List<Leitura>, ano: Int) = leituras.concluidas().count { it.fim?.year == ano }
