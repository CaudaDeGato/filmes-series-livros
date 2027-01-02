package app.vereler.dados

import app.vereler.dominio.SerieCompleta
import app.vereler.rede.Catalogo
import app.vereler.rede.DadosEpisodio
import app.vereler.rede.EpisodioProcurado
import app.vereler.rede.Portugues
import app.vereler.rede.Textos
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

/** O que desfaz a última marcação. */
typealias Desfazer = suspend () -> Unit

class RepositorioFilmes(
    banco: Banco,
    private val catalogo: Catalogo,
    private val capas: Capas,
    private val portugues: Portugues,
    private val tradutor: Tradutor,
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

    suspend fun adicionarFilme(catalogoId: Int, titulo: String, outroTitulo: String = "", idioma: Idioma = Idioma.PORTUGUES): Long {
        dao.filmePorCatalogo(catalogoId)?.let { return it.id }
        val f = catalogo.filme(catalogoId, idioma)
        val capa = capas.baixar(f.capaUrl)
        return dao.inserir(
            Filme(
                catalogoId = catalogoId, titulo = titulo, sinopse = f.sinopse,
                idioma = idioma, outroTitulo = outroTitulo, outraSinopse = f.outraSinopse, capa = capa?.arquivo, cor = capa?.cor, duracao = f.duracao, lancamento = f.lancamento,
                colecaoId = f.colecaoId?.let { guardarColecao(it, f.colecaoNome.orEmpty()) }, criadoEm = hoje(),
            ),
        )
    }

    private suspend fun guardarColecao(catalogoId: Int, nome: String) =
        dao.colecaoPorCatalogo(catalogoId)?.id ?: dao.inserir(Colecao(catalogoId = catalogoId, nome = nome.ifEmpty { "Série de filmes" }))

    /** Devolve quantos filmes da coleção foram acrescentados. */
    suspend fun completarColecao(colecao: Colecao): Int {
        val novos = catalogo.filmesDaColecao(colecao.catalogoId ?: return 0).filter { dao.filmePorCatalogo(it.id) == null }
        // Os filmes novos seguem o idioma dos que já estão na coleção.
        val emIngles = dao.filmes().first().filter { it.colecaoId == colecao.id }.let { f -> f.isNotEmpty() && f.all { it.idioma == Idioma.INGLES } }
        novos.forEach { if (emIngles) adicionarFilme(it.id, it.tituloIngles, it.titulo, Idioma.INGLES) else adicionarFilme(it.id, it.titulo, it.tituloIngles) }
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

    suspend fun adicionarSerie(catalogoId: Int, titulo: String, outroTitulo: String = "", idioma: Idioma = Idioma.PORTUGUES): Long {
        dao.seriePorCatalogo(catalogoId)?.let { return it.id }
        val s = catalogo.serie(catalogoId)
        val capa = capas.baixar(s.capaUrl)
        val fundo = capas.baixar(s.fundoUrl)
        val id = dao.inserir(
            Serie(
                catalogoId = catalogoId, titulo = titulo, idioma = idioma, outroTitulo = outroTitulo,
                sinopse = if (idioma == Idioma.INGLES) s.sinopseIngles else s.sinopse,
                outraSinopse = if (idioma == Idioma.INGLES) s.sinopse else s.sinopseIngles, capa = capa?.arquivo, fundo = fundo?.arquivo,
                cor = capa?.cor ?: fundo?.cor, encerrada = s.encerrada, tvdbId = s.tvdbId, criadoEm = hoje(),
            ),
        )
        dao.inserirEpisodios(s.episodios.map { it.paraEpisodio(Episodio(serieId = id, temporada = it.temporada, numero = it.numero), s.emPortugues) })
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
                sinopse = if (atual.idioma == Idioma.INGLES) atual.sinopse.ifEmpty { nova.sinopseIngles } else atual.sinopse,
                outraSinopse = if (atual.idioma == Idioma.PORTUGUES) atual.outraSinopse.ifEmpty { nova.sinopseIngles } else atual.outraSinopse,
                encerrada = nova.encerrada, tvdbId = nova.tvdbId, capa = atual.capa ?: capa?.arquivo, fundo = atual.fundo ?: fundo?.arquivo,
                cor = atual.cor ?: capa?.cor ?: fundo?.cor,
            ),
        )
        val antigos = dao.lerEpisodios(id).associateBy { it.episodio.temporada to it.episodio.numero }
        val chaves = nova.episodios.mapTo(HashSet()) { it.temporada to it.numero }
        val (existentes, novos) = nova.episodios.partition { (it.temporada to it.numero) in antigos }
        dao.atualizarEpisodios(existentes.map { it.paraEpisodio(antigos.getValue(it.temporada to it.numero).episodio, nova.emPortugues) })
        dao.inserirEpisodios(
            novos.map { it.paraEpisodio(Episodio(serieId = id, temporada = it.temporada, numero = it.numero), nova.emPortugues) },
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
        val novo = catalogo.filme(antes.catalogoId ?: return, antes.idioma)
        val capa = if (antes.capa == null) capas.baixar(novo.capaUrl) else null
        val atual = dao.lerFilme(id) ?: return
        dao.atualizar(
            atual.copy(
                sinopse = if (atual.idioma == antes.idioma) novo.sinopse.ifEmpty { atual.sinopse } else atual.sinopse,
                duracao = novo.duracao ?: atual.duracao,
                lancamento = novo.lancamento ?: atual.lancamento, capa = atual.capa ?: capa?.arquivo,
                cor = atual.cor ?: capa?.cor,
            ),
        )
    }

    private fun DadosEpisodio.paraEpisodio(atual: Episodio, emPortugues: Boolean) = atual.copy(
        titulo = titulo, sinopse = sinopse, imagem = imagem, exibicao = exibicao, duracao = duracao,
        tituloPt = if (emPortugues) titulo else atual.tituloPt,
        // A tradução é do texto antigo.
        tituloTraduzido = if (titulo == atual.titulo) atual.tituloTraduzido else "",
        sinopseTraduzida = if (sinopse == atual.sinopse) atual.sinopseTraduzida else "",
    )

    // ---- Idioma ----

    /** Falso quando o filme não tem nada no outro idioma, e então nada muda. */
    suspend fun mudarIdiomaDoFilme(id: Long, idioma: Idioma): Boolean {
        val antes = dao.lerFilme(id) ?: return false
        val achados = procurarTextos(antes.textos, antes.catalogoId, serie = false, idioma)
        val atual = dao.lerFilme(id)?.takeIf { it.idioma != idioma } ?: return true
        if (atual.outroTitulo.isEmpty() && atual.outraSinopse.isEmpty() && achados == Textos()) return false
        dao.atualizar(atual.com(idioma, atual.textos.trocar(idioma, achados)))
        return true
    }

    /** Os episódios têm os dois idiomas guardados e mudam junto. */
    suspend fun mudarIdiomaDaSerie(id: Long, idioma: Idioma) {
        val antes = dao.lerSerie(id) ?: return
        val achados = procurarTextos(antes.textos, antes.catalogoId, serie = true, idioma)
        val atual = dao.lerSerie(id)?.takeIf { it.idioma != idioma } ?: return
        dao.atualizar(atual.com(idioma, atual.textos.trocar(idioma, achados)))
    }

    /** Sem internet, a troca ainda acontece se o outro título já estiver guardado. */
    private suspend fun procurarTextos(atuais: TextosGuardados, catalogoId: Int?, serie: Boolean, idioma: Idioma): Textos {
        if (catalogoId == null || (atuais.outroTitulo.isNotEmpty() && atuais.outraSinopse.isNotEmpty())) return Textos()
        return try {
            catalogo.textos(catalogoId, serie, idioma)
        } catch (e: IOException) {
            if (atuais.outroTitulo.isEmpty()) throw e
            Textos()
        }
    }

    // ---- Episódios em português ----

    /** Procura nas fontes os nomes e resumos em português. Não avisa de falhas: o que faltar continua em inglês. */
    suspend fun buscarPortugues(id: Long) {
        // Séries adicionadas antes de o app guardar o número do TheTVDB.
        if (dao.lerSerie(id)?.tvdbId == null) try { atualizarSerie(id) } catch (_: IOException) { return }
        val serie = dao.lerSerie(id) ?: return
        if (serie.idioma == Idioma.INGLES) return
        val episodios = dao.lerEpisodios(id).map { it.episodio }
        val resultado = portugues.procurar(
            serie.catalogoId ?: return, serie.tvdbId, episodios.map { EpisodioProcurado(it.temporada, it.numero, it.titulo, it.exibicao) },
        )
        episodios.zip(resultado.episodios) { antes, novo ->
            val titulo = novo.titulo.ifEmpty { antes.tituloPt }
            val sinopse = novo.sinopse.ifEmpty { antes.sinopsePt }
            if (titulo != antes.tituloPt || sinopse != antes.sinopsePt) Triple(antes.id, titulo, sinopse) else null
        }.filterNotNull().let { dao.guardarPortugues(it) }
        if (resultado.completo) dao.portuguesProcurado(id, hoje())
    }

    /** As fontes ganham textos aos poucos, mais rápido nas séries que ainda estão no ar. */
    fun deveBuscarPortugues(s: SerieCompleta): Boolean {
        if (s.serie.catalogoId == null || s.serie.abandonada || s.serie.idioma == Idioma.INGLES || s.episodios.none { it.episodio.faltaPortugues }) return false
        val ultima = s.serie.portuguesEm ?: return true
        return ultima <= hoje().minusDays(if (s.serie.encerrada) 30 else 7)
    }

    suspend fun buscarPortuguesSeDevido(id: Long) {
        val serie = SerieCompleta(dao.lerSerie(id) ?: return, dao.lerEpisodios(id), hoje())
        if (deveBuscarPortugues(serie)) buscarPortugues(id)
    }

    suspend fun tradutorPronto() = tradutor.pronto()

    /** Traduz no aparelho o que não há em português, em um episódio ou na série toda. */
    suspend fun traduzir(serieId: Long, episodioId: Long? = null) {
        dao.lerEpisodios(serieId).map { it.episodio }
            .filter { it.faltaTraduzir && (episodioId == null || it.id == episodioId) }
            .forEach { e ->
                dao.textosTraduzidos(
                    e.id, e.tituloTraduzido.ifEmpty { if (e.tituloPt.isEmpty() && e.titulo.isNotEmpty()) tradutor.traduzir(e.titulo) else "" },
                    e.sinopseTraduzida.ifEmpty { if (e.sinopsePt.isEmpty() && e.sinopse.isNotEmpty()) tradutor.traduzir(e.sinopse) else "" },
                )
            }
    }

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
