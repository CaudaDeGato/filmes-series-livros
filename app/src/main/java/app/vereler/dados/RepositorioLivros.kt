package app.vereler.dados

import app.vereler.dominio.chaveDoTitulo
import app.vereler.dominio.eh
import app.vereler.dominio.montarSagas
import app.vereler.dominio.normalizar
import app.vereler.rede.BuscaLivros
import app.vereler.rede.BuscaSagas
import app.vereler.rede.LivroEncontrado
import app.vereler.rede.Textos
import app.vereler.rede.TextosLivros
import app.vereler.rede.pareceIngles
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

class RepositorioLivros(
    banco: Banco,
    private val busca: BuscaLivros,
    private val buscaSagas: BuscaSagas,
    private val textos: TextosLivros,
    private val capas: Capas,
    private val hoje: () -> LocalDate = LocalDate::now,
) {
    private val dao = banco.livros()
    private val originais = banco.originais()
    private val anotacoes = banco.anotacoes()

    val livros = dao.livros()
    val leituras = dao.leituras()
    val listas = dao.listas()
    val livrosNasListas = dao.livrosNasListas()
    val emprestimos = dao.emprestimos()
    val metas = dao.metas()
    val sagas = combine(dao.sagas(), dao.volumes(), livros, leituras, ::montarSagas).flowOn(Dispatchers.Default)

    fun livro(id: Long) = dao.livro(id)
    fun leituras(id: Long) = dao.leituras(id)
    fun personagens(id: Long) = dao.personagens(id)
    fun citacoes(id: Long) = dao.citacoes(id)
    fun anotacoes(id: Long) = anotacoes.doLivro(id)

    // ---- Livros ----

    /** Acrescenta o livro; em [volumeId] ou [originalId], liga ao volume da saga ou à adaptação de onde a busca partiu. */
    suspend fun adicionar(encontrado: LivroEncontrado, volumeId: Long? = null, idioma: Idioma = Idioma.PORTUGUES, originalId: Long? = null): Long {
        val existente = dao.porOrigem(encontrado.origem)?.id
        val id = existente ?: run {
            val capa = capas.baixar(encontrado.capaUrl)
            val sinopse = busca.sinopse(encontrado)
            // As fontes misturam os idiomas.
            val trocada = sinopse.isNotEmpty() && pareceIngles(sinopse) != (idioma == Idioma.INGLES)
            dao.inserir(
                Livro(
                    origem = encontrado.origem, titulo = encontrado.titulo, autores = encontrado.autores,
                    idioma = idioma,
                    sinopse = if (trocada) "" else sinopse, outraSinopse = if (trocada) sinopse else "", isbn = encontrado.isbn, paginas = encontrado.paginas,
                    ano = encontrado.ano, capa = capa?.arquivo, cor = capa?.cor, criadoEm = hoje(),
                ),
            )
        }
        ligarASagas(id, volumeId)
        ligarAdaptacoes(id, originalId)
        return id
    }

    suspend fun salvar(livro: Livro, volumeId: Long? = null, originalId: Long? = null): Long {
        if (livro.id != 0L) return livro.id.also { dao.atualizar(livro) }
        return dao.inserir(livro.copy(criadoEm = hoje())).also { ligarASagas(it, volumeId); ligarAdaptacoes(it, originalId) }
    }

    /** Falso quando não há nada no outro idioma, e então nada muda. */
    suspend fun mudarIdioma(id: Long, idioma: Idioma): Boolean {
        val antes = dao.lerLivro(id) ?: return false
        val achados = if (antes.outroTitulo.isNotEmpty() && antes.outraSinopse.isNotEmpty()) Textos() else try {
            textos.buscar(antes.origem, antes.isbn, antes.titulo, antes.autores, idioma)
        } catch (e: IOException) {
            // Sem internet, ainda dá para trocar se o outro título já estiver guardado.
            if (antes.outroTitulo.isEmpty()) throw e
            Textos()
        }
        val atual = dao.lerLivro(id)?.takeIf { it.idioma != idioma } ?: return true
        if (atual.outroTitulo.isEmpty() && atual.outraSinopse.isEmpty() && achados == Textos()) return false
        dao.atualizar(atual.com(idioma, atual.textos.trocar(idioma, achados)))
        return true
    }

    suspend fun excluir(livro: Livro) {
        dao.excluirLivro(livro.id)
        capas.apagar(livro.capa)
    }

    suspend fun reagir(id: Long, reacao: Reacao?) = dao.reagir(id, reacao)
    suspend fun estante(id: Long, tenho: Boolean) = dao.estante(id, tenho)

    /** Muda o status e ajusta as leituras para combinarem com ele. */
    suspend fun mudarStatus(id: Long, status: StatusLivro, data: LocalDate? = hoje()): Desfazer {
        val livro = dao.lerLivro(id) ?: return {}
        val antes = dao.lerLeituras(id)
        val aberta = antes.lastOrNull { it.situacao == SituacaoLeitura.ABERTA }
        when (status) {
            StatusLivro.LENDO -> if (aberta == null) dao.salvar(Leitura(livroId = id, inicio = data))
            StatusLivro.LIDO -> if (aberta != null || livro.status != StatusLivro.LIDO) {
                dao.salvar((aberta ?: Leitura(livroId = id)).copy(fim = data, situacao = SituacaoLeitura.CONCLUIDA))
            }
            StatusLivro.ABANDONADO -> aberta?.let { dao.salvar(it.copy(fim = data, situacao = SituacaoLeitura.ABANDONADA)) }
            StatusLivro.QUERO -> aberta?.let { dao.excluir(it) }
        }
        dao.status(id, status)
        return {
            dao.excluirLeituras(id)
            dao.inserirLeituras(antes)
            dao.status(id, livro.status)
        }
    }

    suspend fun salvar(leitura: Leitura) = dao.salvar(leitura)
    suspend fun excluir(leitura: Leitura) = dao.excluir(leitura)

    /** Liga o livro aos filmes e séries baseados nele. */
    private suspend fun ligarAdaptacoes(livroId: Long, originalId: Long?) {
        val livro = dao.lerLivro(livroId) ?: return
        val todos = originais.lerOriginais()
        val obra = todos.firstOrNull { it.id == originalId }?.wikidata
        todos.filter { it.id == originalId || (it.livroId == null && (it.wikidata == obra || it.eh(livro))) }
            .forEach { originais.ligar(it.id, livroId) }
    }

    // ---- Sagas ----

    private suspend fun ligarASagas(livroId: Long, volumeId: Long?) {
        val livro = dao.lerLivro(livroId) ?: return
        val titulo = chaveDoTitulo(livro.titulo)
        dao.salvar(
            dao.lerVolumes().filter { it.livroId == null && (it.id == volumeId || chaveDoTitulo(it.titulo) == titulo) }
                .map { it.copy(livroId = livroId) },
        )
    }

    /** Procura a saga na internet e liga os livros já registrados. Devolve o nome, ou nulo se não achou. */
    suspend fun buscarSaga(livroId: Long): String? {
        val livro = dao.lerLivro(livroId) ?: return null
        val achada = buscaSagas.buscar(livro.titulo, livro.autores) ?: return null
        val sagaId = dao.sagaPorWikidata(achada.wikidata)?.id ?: dao.inserir(Saga(wikidata = achada.wikidata, nome = achada.nome))
        val atuais = dao.lerVolumes().filter { it.sagaId == sagaId }
        val autor = normalizar(livro.autores.substringBefore(","))
        val candidatos = dao.lerLivros().filter { normalizar(it.autores.substringBefore(",")) == autor }
        fun dono(titulos: Set<String>) = candidatos.firstOrNull {
            chaveDoTitulo(it.titulo) in titulos || chaveDoTitulo(it.titulo.substringBefore(":").substringBefore("(")) in titulos
        }?.id
        if (atuais.isEmpty()) {
            dao.salvar(
                achada.volumes.map { VolumeSaga(sagaId = sagaId, ordem = it.ordem, titulo = it.titulo, livroId = dono(it.chaves)) },
            )
        } else {
            // A saga pode ter sido corrigida à mão: só completa os volumes que ainda não têm livro.
            val titulosPorOrdem = achada.volumes.associate { it.ordem to it.chaves }
            dao.salvar(
                atuais.filter { it.livroId == null }.mapNotNull { v ->
                    dono(titulosPorOrdem[v.ordem] ?: return@mapNotNull null)?.let { v.copy(livroId = it) }
                },
            )
        }
        return achada.nome
    }

    suspend fun criarSaga(nome: String, livro: Livro? = null): Long {
        val id = dao.inserir(Saga(nome = nome))
        if (livro != null) colocarNaSaga(id, livro)
        return id
    }

    suspend fun colocarNaSaga(sagaId: Long, livro: Livro) {
        val volumes = dao.lerVolumes().filter { it.sagaId == sagaId }
        if (volumes.any { it.livroId == livro.id }) return
        val vago = volumes.firstOrNull { it.livroId == null && chaveDoTitulo(it.titulo) == chaveDoTitulo(livro.titulo) }
        val volume = vago ?: VolumeSaga(sagaId = sagaId, ordem = (volumes.maxOfOrNull { it.ordem } ?: 0) + 1, titulo = livro.titulo)
        dao.salvar(listOf(volume.copy(livroId = livro.id)))
    }

    suspend fun salvar(saga: Saga) = dao.atualizar(saga)
    suspend fun excluir(saga: Saga) = dao.excluir(saga)
    suspend fun salvar(volume: VolumeSaga) = dao.salvar(listOf(volume))
    suspend fun excluir(volume: VolumeSaga) = dao.excluir(volume)

    // ---- Anotações, listas, empréstimos e meta ----

    suspend fun salvar(anotacao: Anotacao) = anotacoes.salvar(anotacao)
    suspend fun excluir(anotacao: Anotacao) = anotacoes.excluir(anotacao)
    suspend fun salvar(personagem: Personagem) = dao.salvar(personagem)
    suspend fun excluir(personagem: Personagem) = dao.excluir(personagem)
    suspend fun salvar(citacao: Citacao) = dao.salvar(citacao)
    suspend fun excluir(citacao: Citacao) = dao.excluir(citacao)
    suspend fun salvar(lista: Lista) = dao.salvar(lista)
    suspend fun excluir(lista: Lista) = dao.excluir(lista)
    suspend fun colocarNaLista(listaId: Long, livroId: Long) = dao.colocar(LivroNaLista(listaId, livroId))
    suspend fun tirarDaLista(listaId: Long, livroId: Long) = dao.tirar(LivroNaLista(listaId, livroId))
    suspend fun salvar(emprestimo: Emprestimo) = dao.salvar(emprestimo)
    suspend fun excluir(emprestimo: Emprestimo) = dao.excluir(emprestimo)
    suspend fun definirMeta(ano: Int, livros: Int) = if (livros > 0) dao.salvar(Meta(ano, livros)) else dao.excluirMeta(ano)
}
