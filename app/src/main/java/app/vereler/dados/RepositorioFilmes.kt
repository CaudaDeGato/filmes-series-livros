package app.vereler.dados

import app.vereler.dominio.SerieCompleta
import app.vereler.rede.Catalogo
import app.vereler.rede.DadosEpisodio
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/** O que desfaz a última marcação. */
typealias Desfazer = suspend () -> Unit

class RepositorioFilmes(
    banco: Banco,
    private val catalogo: Catalogo,
    private val capas: Capas,
    private val hoje: () -> LocalDate = LocalDate::now,
) {
    private val dao = banco.filmes()
    private val anotacoes = banco.anotacoes()

    val filmes = dao.filmes()
    val colecoes = dao.colecoes()
    val vistos = dao.vistos()
    val episodios = dao.episodios()
    val series: Flow<List<SerieCompleta>> = combine(dao.series(), episodios) { series, episodios ->
        val porSerie = episodios.groupBy { it.episodio.serieId }
        series.map { SerieCompleta(it, porSerie[it.id].orEmpty(), hoje()) }
    }.flowOn(Dispatchers.Default)

    fun filme(id: Long) = dao.filme(id)
    fun vistosDoFilme(id: Long) = dao.vistosDoFilme(id)
    fun vistosDoEpisodio(id: Long) = dao.vistosDoEpisodio(id)
    fun serie(id: Long): Flow<SerieCompleta?> = combine(dao.serie(id), dao.episodios(id)) { serie, episodios ->
        serie?.let { SerieCompleta(it, episodios, hoje()) }
    }

    // ---- Filmes ----

    suspend fun adicionarFilme(catalogoId: Int, titulo: String): Long {
        dao.filmePorCatalogo(catalogoId)?.let { return it.id }
        val f = catalogo.filme(catalogoId)
        val capa = capas.baixar(f.capaUrl)
        return dao.inserir(
            Filme(
                catalogoId = catalogoId, titulo = titulo, sinopse = f.sinopse, capa = capa?.arquivo, cor = capa?.cor, duracao = f.duracao, lancamento = f.lancamento,
                colecaoId = f.colecaoId?.let { guardarColecao(it, f.colecaoNome.orEmpty()) }, criadoEm = hoje(),
            ),
        )
    }

    private suspend fun guardarColecao(catalogoId: Int, nome: String) =
        dao.colecaoPorCatalogo(catalogoId)?.id ?: dao.inserir(Colecao(catalogoId = catalogoId, nome = nome.ifEmpty { "Série de filmes" }))

    /** Devolve quantos filmes da coleção foram acrescentados. */
    suspend fun completarColecao(colecao: Colecao): Int {
        val novos = catalogo.filmesDaColecao(colecao.catalogoId ?: return 0).filter { dao.filmePorCatalogo(it.id) == null }
        novos.forEach { adicionarFilme(it.id, it.titulo) }
        return novos.size
    }

    suspend fun salvarFilme(filme: Filme): Long =
        if (filme.id == 0L) dao.inserir(filme.copy(criadoEm = hoje())) else filme.id.also { dao.atualizar(filme) }

    suspend fun excluirFilme(filme: Filme) {
        dao.excluirFilme(filme.id)
        capas.apagar(filme.capa, filme.fundo)
    }

    suspend fun marcarFilme(id: Long, data: LocalDate?): Desfazer {
        val antes = dao.lerFilme(id)?.status ?: return {}
        val vistos = dao.inserirVistos(listOf(Visto(filmeId = id, data = data)))
        dao.statusFilme(id, StatusFilme.ASSISTIDO)
        return {
            dao.excluirVistos(vistos)
            dao.statusFilme(id, antes)
        }
    }

    suspend fun mudarStatus(id: Long, status: StatusFilme) {
        if (status == StatusFilme.ASSISTIDO && dao.contarVistosDoFilme(id) == 0) marcarFilme(id, hoje())
        else dao.statusFilme(id, status)
    }

    suspend fun reagirFilme(id: Long, reacao: Reacao?) = dao.reagirFilme(id, reacao)

    // ---- Séries ----

    suspend fun adicionarSerie(catalogoId: Int, titulo: String): Long {
        dao.seriePorCatalogo(catalogoId)?.let { return it.id }
        val s = catalogo.serie(catalogoId)
        val capa = capas.baixar(s.capaUrl)
        val fundo = capas.baixar(s.fundoUrl)
        val id = dao.inserir(
            Serie(
                catalogoId = catalogoId, titulo = titulo, sinopse = s.sinopse, capa = capa?.arquivo, fundo = fundo?.arquivo,
                cor = capa?.cor ?: fundo?.cor, encerrada = s.encerrada, criadoEm = hoje(),
            ),
        )
        dao.inserirEpisodios(s.episodios.map { it.paraEpisodio(Episodio(serieId = id, temporada = it.temporada, numero = it.numero)) })
        return id
    }

    /** Cria uma série à mão, com a quantidade de episódios de cada temporada. */
    suspend fun criarSerie(titulo: String, episodiosPorTemporada: List<Int>, encerrada: Boolean): Long {
        val id = dao.inserir(Serie(titulo = titulo, encerrada = encerrada, criadoEm = hoje()))
        dao.inserirEpisodios(
            episodiosPorTemporada.flatMapIndexed { t, total ->
                (1..total).map { Episodio(serieId = id, temporada = t + 1, numero = it) }
            },
        )
        return id
    }

    suspend fun acrescentarEpisodio(serieId: Long, temporada: Int) {
        val ultimo = dao.lerEpisodios(serieId).filter { it.episodio.temporada == temporada }.maxOfOrNull { it.episodio.numero } ?: 0
        dao.inserirEpisodios(listOf(Episodio(serieId = serieId, temporada = temporada, numero = ultimo + 1)))
    }

    suspend fun salvarSerie(serie: Serie) = dao.atualizar(serie)

    /** Atualiza dados e episódios sem tocar no que foi registrado. */
    suspend fun atualizarSerie(id: Long) {
        val serie = dao.lerSerie(id) ?: return
        val nova = catalogo.serie(serie.catalogoId ?: return, textos = false)
        val capa = if (serie.capa == null) capas.baixar(nova.capaUrl) else null
        val fundo = if (serie.fundo == null) capas.baixar(nova.fundoUrl) else null
        // A série é lida de novo porque pode ter mudado durante o download.
        val atual = dao.lerSerie(id) ?: return
        dao.atualizar(
            atual.copy(
                sinopse = atual.sinopse.ifEmpty { nova.sinopse },
                encerrada = nova.encerrada, capa = atual.capa ?: capa?.arquivo, fundo = atual.fundo ?: fundo?.arquivo,
                cor = atual.cor ?: capa?.cor ?: fundo?.cor,
            ),
        )
        val antigos = dao.lerEpisodios(id).associateBy { it.episodio.temporada to it.episodio.numero }
        val chaves = nova.episodios.mapTo(HashSet()) { it.temporada to it.numero }
        val (existentes, novos) = nova.episodios.partition { (it.temporada to it.numero) in antigos }
        dao.atualizarEpisodios(existentes.map { it.paraEpisodio(antigos.getValue(it.temporada to it.numero).episodio) })
        dao.inserirEpisodios(
            novos.map { it.paraEpisodio(Episodio(serieId = id, temporada = it.temporada, numero = it.numero)) },
        )
        // Episódio que sumiu do TVmaze só sai se não houver nada registrado nele.
        val anotados = anotacoes.episodiosAnotados().toSet()
        if (nova.episodios.isNotEmpty()) {
            dao.excluirEpisodios(
                antigos.filterKeys { it !in chaves }.values
                    .filter { it.vezes == 0 && it.episodio.reacao == null && it.episodio.id !in anotados }.map { it.episodio },
            )
        }
    }

    suspend fun atualizarFilme(id: Long) {
        val antes = dao.lerFilme(id) ?: return
        val novo = catalogo.filme(antes.catalogoId ?: return)
        val capa = if (antes.capa == null) capas.baixar(novo.capaUrl) else null
        val atual = dao.lerFilme(id) ?: return
        dao.atualizar(
            atual.copy(
                sinopse = novo.sinopse.ifEmpty { atual.sinopse }, duracao = novo.duracao ?: atual.duracao,
                lancamento = novo.lancamento ?: atual.lancamento, capa = atual.capa ?: capa?.arquivo,
                cor = atual.cor ?: capa?.cor,
            ),
        )
    }

    private fun DadosEpisodio.paraEpisodio(atual: Episodio) = atual.copy(
        titulo = titulo, sinopse = sinopse, imagem = imagem, exibicao = exibicao, duracao = duracao,
    )

    suspend fun excluirSerie(serie: Serie) {
        dao.excluirSerie(serie.id)
        capas.apagar(serie.capa, serie.fundo)
    }

    suspend fun marcarEpisodio(id: Long, data: LocalDate?): Desfazer {
        val episodio = dao.lerEpisodio(id) ?: return {}
        return marcarEpisodios(episodio.serieId, listOf(id), data)
    }

    /** Marca os episódios já exibidos que faltam na rodada e que passam pelo [filtro]. */
    suspend fun marcarFaltantes(serieId: Long, data: LocalDate?, filtro: (Episodio) -> Boolean): Desfazer {
        val serie = SerieCompleta(dao.lerSerie(serieId) ?: return {}, dao.lerEpisodios(serieId), hoje())
        val faltam = serie.episodios.filter { it.vezesNaRodada == 0 && serie.estaDisponivel(it) && filtro(it.episodio) }
        return marcarEpisodios(serieId, faltam.map { it.episodio.id }, data)
    }

    private suspend fun marcarEpisodios(serieId: Long, ids: List<Long>, data: LocalDate?): Desfazer {
        val serie = dao.lerSerie(serieId) ?: return {}
        val vistos = dao.inserirVistos(ids.map { Visto(episodioId = it, data = data, rodada = serie.rodada) })
        if (serie.abandonada) dao.abandonar(serieId, false)
        return {
            dao.excluirVistos(vistos)
            if (serie.abandonada) dao.abandonar(serieId, true)
        }
    }

    suspend fun reagirEpisodio(id: Long, reacao: Reacao?) = dao.reagirEpisodio(id, reacao)
    suspend fun abandonar(id: Long, abandonada: Boolean) = dao.abandonar(id, abandonada)

    suspend fun rever(serie: Serie) = dao.rodada(serie.id, serie.rodada + 1)

    /** Encerra a reassistida; o que já foi revisto continua no histórico. */
    suspend fun pararDeRever(serie: Serie) {
        if (serie.rodada == 0) return
        dao.moverRodada(serie.id, serie.rodada, serie.rodada - 1)
        dao.rodada(serie.id, serie.rodada - 1)
    }

    suspend fun salvarVisto(visto: Visto) = dao.atualizar(visto)
    suspend fun excluirVisto(visto: Visto) = dao.excluirVistos(listOf(visto.id))

    // ---- Anotações ----

    fun anotacoesDoFilme(id: Long) = anotacoes.doFilme(id)
    fun anotacoesDaSerie(id: Long) = anotacoes.daSerie(id)
    fun anotacoesDoEpisodio(id: Long) = anotacoes.doEpisodio(id)
    suspend fun salvar(anotacao: Anotacao) = anotacoes.salvar(anotacao)
    suspend fun excluir(anotacao: Anotacao) = anotacoes.excluir(anotacao)

    // ---- Rotina diária ----

    suspend fun lerSeries(): List<SerieCompleta> =
        dao.lerSeries().map { SerieCompleta(it, dao.lerEpisodios(it.id), hoje()) }

    suspend fun marcarAvisados(ids: List<Long>) = dao.marcarAvisados(ids)
}
