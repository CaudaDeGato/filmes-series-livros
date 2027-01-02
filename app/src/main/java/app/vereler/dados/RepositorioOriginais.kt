package app.vereler.dados

import app.vereler.dominio.chaveDoTitulo
import app.vereler.dominio.montarOriginais
import app.vereler.rede.BuscaOriginais
import app.vereler.rede.OriginalEncontrado
import app.vereler.rede.TextosLivros
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

/** Os livros em que os filmes e as séries se baseiam. */
class RepositorioOriginais(banco: Banco, private val busca: BuscaOriginais, private val textos: TextosLivros, private val hoje: () -> LocalDate = LocalDate::now) {
    private val dao = banco.originais()
    private val filmes = banco.filmes()

    val originais = combine(dao.originais(), banco.livros().livros(), banco.livros().leituras(), ::montarOriginais).flowOn(Dispatchers.Default)

    /**
     * Procura na internet e guarda. Devolve os livros do filme, mesmo os que já eram conhecidos.
     * A busca pedida pela pessoa ([aMao]) traz de volta também os que ela tinha retirado.
     */
    suspend fun procurarDoFilme(id: Long, aMao: Boolean = false): List<OriginalCompleto> =
        filmes.lerFilme(id)?.let { procurar(it.catalogoId, it.textos.nomes(it.idioma), filmeId = id, serieId = null, aMao) }.orEmpty()

    suspend fun procurarDaSerie(id: Long, aMao: Boolean = false): List<OriginalCompleto> =
        filmes.lerSerie(id)?.let { procurar(it.catalogoId, it.textos.nomes(it.idioma), filmeId = null, serieId = id, aMao) }.orEmpty()

    /** O nome em português e o em inglês. */
    private fun TextosGuardados.nomes(idioma: Idioma) = if (idioma == Idioma.INGLES) outroTitulo to titulo else titulo to outroTitulo

    private suspend fun procurar(catalogoId: Int?, nomes: Pair<String, String>, filmeId: Long?, serieId: Long?, aMao: Boolean): List<OriginalCompleto> {
        val achados = busca.buscar(catalogoId ?: return emptyList(), serie = serieId != null).map {
            Original(
                filmeId = filmeId, serieId = serieId, wikidata = it.wikidata, titulo = emPortugues(it, nomes),
                tituloIngles = it.tituloIngles, autores = it.autores, saga = it.saga,
            )
        }
        dao.guardar(achados, hoje(), filmeId, serieId)
        if (aMao) dao.restaurar(filmeId, serieId)
        return originais.first().filter { it.original.filmeId == filmeId && it.original.serieId == serieId }
    }

    /** Muitos livros estão no Wikidata só com o nome em inglês. */
    private suspend fun emPortugues(o: OriginalEncontrado, nomes: Pair<String, String>): String {
        if (o.titulo != o.tituloIngles) return o.titulo
        val (portugues, ingles) = nomes
        // Com o mesmo nome em inglês, o livro costuma ter no Brasil o nome do filme.
        if (portugues.isNotEmpty() && portugues != ingles && chaveDoTitulo(ingles) == chaveDoTitulo(o.tituloIngles)) return portugues
        return try {
            textos.buscar(null, null, o.tituloIngles, o.autores, Idioma.PORTUGUES).titulo.ifEmpty { o.titulo }
        } catch (_: IOException) {
            o.titulo
        }
    }

    /** Completa os títulos que ainda não foram procurados, como os adicionados por versões antigas do app ou sem internet. */
    suspend fun procurarPendentes() {
        var falhas = 0
        suspend fun cada(ids: List<Long>, procurar: suspend (Long) -> Unit) = ids.forEach { id ->
            // Um título com problema não impede os outros, mas sem internet não adianta insistir.
            if (falhas < 3) try { procurar(id) } catch (_: IOException) { falhas++ }
        }
        cada(dao.filmesSemBusca()) { procurarDoFilme(it) }
        cada(dao.seriesSemBusca()) { procurarDaSerie(it) }
    }

    suspend fun ligar(id: Long, livroId: Long) = dao.ligar(id, livroId)

    /** O título deixa de ser marcado por causa deste livro, e a busca não o traz de volta. */
    suspend fun dispensar(original: Original): Desfazer {
        dao.dispensar(original.id, true)
        return { dao.dispensar(original.id, false) }
    }
}
