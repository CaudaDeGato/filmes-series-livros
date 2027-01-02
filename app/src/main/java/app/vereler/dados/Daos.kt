package app.vereler.dados

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import app.vereler.dominio.eh
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

private const val CONTAGEM = """COUNT(v.id) AS vezes,
    COALESCE(SUM(v.rodada = s.rodada), 0) AS vezesNaRodada, MAX(v.id) AS ultimoVisto
    FROM Episodio e JOIN Serie s ON s.id = e.serieId LEFT JOIN Visto v ON v.episodioId = e.id"""

@Dao
interface FilmesDao {
    @Query("SELECT * FROM Filme ORDER BY id DESC") fun filmes(): Flow<List<Filme>>
    @Query("SELECT * FROM Filme WHERE id = :id") fun filme(id: Long): Flow<Filme?>
    @Query("SELECT * FROM Filme WHERE id = :id") suspend fun lerFilme(id: Long): Filme?
    @Query("SELECT * FROM Filme WHERE catalogoId = :catalogoId") suspend fun filmePorCatalogo(catalogoId: Int): Filme?
    @Insert suspend fun inserir(filme: Filme): Long
    @Update suspend fun atualizar(filme: Filme)
    @Query("DELETE FROM Filme WHERE id = :id") suspend fun excluirFilme(id: Long)
    @Query("UPDATE Filme SET status = :status WHERE id = :id") suspend fun statusFilme(id: Long, status: StatusFilme)
    @Query("UPDATE Filme SET reacao = :reacao WHERE id = :id") suspend fun reagirFilme(id: Long, reacao: Reacao?)

    @Query("SELECT * FROM Colecao") fun colecoes(): Flow<List<Colecao>>
    @Query("SELECT * FROM Colecao WHERE catalogoId = :catalogoId") suspend fun colecaoPorCatalogo(catalogoId: Int): Colecao?
    @Insert suspend fun inserir(colecao: Colecao): Long

    @Query("SELECT * FROM Serie ORDER BY id DESC") fun series(): Flow<List<Serie>>
    @Query("SELECT * FROM Serie") suspend fun lerSeries(): List<Serie>
    @Query("SELECT * FROM Serie WHERE id = :id") fun serie(id: Long): Flow<Serie?>
    @Query("SELECT * FROM Serie WHERE id = :id") suspend fun lerSerie(id: Long): Serie?
    @Query("SELECT * FROM Serie WHERE catalogoId = :catalogoId") suspend fun seriePorCatalogo(catalogoId: Int): Serie?
    @Insert suspend fun inserir(serie: Serie): Long
    @Update suspend fun atualizar(serie: Serie)
    @Query("DELETE FROM Serie WHERE id = :id") suspend fun excluirSerie(id: Long)
    @Query("UPDATE Serie SET abandonada = :abandonada WHERE id = :id")
    suspend fun abandonar(id: Long, abandonada: Boolean)
    @Query("UPDATE Serie SET rodada = :rodada WHERE id = :id") suspend fun rodada(id: Long, rodada: Int)

    /** Todos os episódios, sem resumo nem imagem, para as telas que listam séries. */
    @Query(
        """SELECT e.id, e.serieId, e.temporada, e.numero, e.titulo, '' AS sinopse, NULL AS imagem,
        e.tituloPt, '' AS sinopsePt, e.tituloTraduzido, '' AS sinopseTraduzida,
        e.exibicao, e.duracao, e.reacao, e.avisado, $CONTAGEM
        GROUP BY e.id ORDER BY e.serieId, e.temporada, e.numero""",
    )
    fun episodios(): Flow<List<EpisodioVisto>>

    @Query("SELECT e.*, $CONTAGEM WHERE e.serieId = :serieId GROUP BY e.id ORDER BY e.temporada, e.numero")
    fun episodios(serieId: Long): Flow<List<EpisodioVisto>>

    @Query("SELECT e.*, $CONTAGEM WHERE e.serieId = :serieId GROUP BY e.id ORDER BY e.temporada, e.numero")
    suspend fun lerEpisodios(serieId: Long): List<EpisodioVisto>

    @Query("SELECT * FROM Episodio WHERE id = :id") suspend fun lerEpisodio(id: Long): Episodio?
    @Insert suspend fun inserirEpisodios(episodios: List<Episodio>)
    @Update suspend fun atualizarEpisodios(episodios: List<Episodio>)
    @Delete suspend fun excluirEpisodios(episodios: List<Episodio>)
    @Query("UPDATE Episodio SET reacao = :reacao WHERE id = :id") suspend fun reagirEpisodio(id: Long, reacao: Reacao?)
    @Query("UPDATE Episodio SET tituloPt = :titulo, sinopsePt = :sinopse WHERE id = :id")
    suspend fun textosEmPortugues(id: Long, titulo: String, sinopse: String)
    @Transaction suspend fun guardarPortugues(textos: List<Triple<Long, String, String>>) = textos.forEach { (id, titulo, sinopse) -> textosEmPortugues(id, titulo, sinopse) }
    @Query("UPDATE Episodio SET tituloTraduzido = :titulo, sinopseTraduzida = :sinopse WHERE id = :id")
    suspend fun textosTraduzidos(id: Long, titulo: String, sinopse: String)
    @Query("UPDATE Serie SET portuguesEm = :dia WHERE id = :id") suspend fun portuguesProcurado(id: Long, dia: LocalDate)
    @Query("UPDATE Episodio SET avisado = 1 WHERE id IN (:ids)") suspend fun marcarAvisados(ids: List<Long>)

    @Query("SELECT * FROM Visto") fun vistos(): Flow<List<Visto>>
    @Query("SELECT * FROM Visto WHERE filmeId = :id ORDER BY data, id") fun vistosDoFilme(id: Long): Flow<List<Visto>>
    @Query("SELECT COUNT(*) FROM Visto WHERE filmeId = :id") suspend fun contarVistosDoFilme(id: Long): Int
    @Query("SELECT * FROM Visto WHERE episodioId = :id ORDER BY data, id")
    fun vistosDoEpisodio(id: Long): Flow<List<Visto>>
    @Insert suspend fun inserirVistos(vistos: List<Visto>): List<Long>
    @Update suspend fun atualizar(visto: Visto)
    @Query("DELETE FROM Visto WHERE id IN (:ids)") suspend fun excluirVistos(ids: List<Long>)
    @Query(
        """UPDATE Visto SET rodada = :para WHERE rodada = :de
        AND episodioId IN (SELECT id FROM Episodio WHERE serieId = :serieId)""",
    )
    suspend fun moverRodada(serieId: Long, de: Int, para: Int)
}

@Dao
interface LivrosDao {
    @Query("SELECT * FROM Livro ORDER BY id DESC") fun livros(): Flow<List<Livro>>
    @Query("SELECT * FROM Livro") suspend fun lerLivros(): List<Livro>
    @Query("SELECT * FROM Livro WHERE id = :id") fun livro(id: Long): Flow<Livro?>
    @Query("SELECT * FROM Livro WHERE id = :id") suspend fun lerLivro(id: Long): Livro?
    @Query("SELECT * FROM Livro WHERE origem = :origem LIMIT 1") suspend fun porOrigem(origem: String): Livro?
    @Insert suspend fun inserir(livro: Livro): Long
    @Update suspend fun atualizar(livro: Livro)
    @Query("DELETE FROM Livro WHERE id = :id") suspend fun excluirLivro(id: Long)
    @Query("UPDATE Livro SET status = :status WHERE id = :id") suspend fun status(id: Long, status: StatusLivro)
    @Query("UPDATE Livro SET reacao = :reacao WHERE id = :id") suspend fun reagir(id: Long, reacao: Reacao?)
    @Query("UPDATE Livro SET naEstante = :tenho WHERE id = :id") suspend fun estante(id: Long, tenho: Boolean)

    @Query("SELECT * FROM Leitura") fun leituras(): Flow<List<Leitura>>
    @Query("SELECT * FROM Leitura WHERE livroId = :livroId ORDER BY id") fun leituras(livroId: Long): Flow<List<Leitura>>
    @Query("SELECT * FROM Leitura WHERE livroId = :livroId ORDER BY id")
    suspend fun lerLeituras(livroId: Long): List<Leitura>
    @Upsert suspend fun salvar(leitura: Leitura)
    @Insert suspend fun inserirLeituras(leituras: List<Leitura>)
    @Delete suspend fun excluir(leitura: Leitura)
    @Query("DELETE FROM Leitura WHERE livroId = :livroId") suspend fun excluirLeituras(livroId: Long)

    @Query("SELECT * FROM Saga ORDER BY nome COLLATE NOCASE") fun sagas(): Flow<List<Saga>>
    @Query("SELECT * FROM Saga WHERE wikidata = :id LIMIT 1") suspend fun sagaPorWikidata(id: String): Saga?
    @Insert suspend fun inserir(saga: Saga): Long
    @Update suspend fun atualizar(saga: Saga)
    @Delete suspend fun excluir(saga: Saga)
    @Query("SELECT * FROM VolumeSaga ORDER BY sagaId, ordem, id") fun volumes(): Flow<List<VolumeSaga>>
    @Query("SELECT * FROM VolumeSaga ORDER BY sagaId, ordem, id") suspend fun lerVolumes(): List<VolumeSaga>
    @Upsert suspend fun salvar(volumes: List<VolumeSaga>)
    @Delete suspend fun excluir(volume: VolumeSaga)

    @Query("SELECT * FROM Personagem WHERE livroId = :livroId ORDER BY id")
    fun personagens(livroId: Long): Flow<List<Personagem>>
    @Upsert suspend fun salvar(personagem: Personagem)
    @Delete suspend fun excluir(personagem: Personagem)
    @Query("SELECT * FROM Citacao WHERE livroId = :livroId ORDER BY id") fun citacoes(livroId: Long): Flow<List<Citacao>>
    @Upsert suspend fun salvar(citacao: Citacao)
    @Delete suspend fun excluir(citacao: Citacao)

    @Query("SELECT * FROM Lista ORDER BY nome COLLATE NOCASE") fun listas(): Flow<List<Lista>>
    @Upsert suspend fun salvar(lista: Lista)
    @Delete suspend fun excluir(lista: Lista)
    @Query("SELECT * FROM LivroNaLista") fun livrosNasListas(): Flow<List<LivroNaLista>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun colocar(item: LivroNaLista)
    @Delete suspend fun tirar(item: LivroNaLista)

    @Query("SELECT * FROM Emprestimo ORDER BY data DESC, id DESC") fun emprestimos(): Flow<List<Emprestimo>>
    @Upsert suspend fun salvar(emprestimo: Emprestimo)
    @Delete suspend fun excluir(emprestimo: Emprestimo)

    @Query("SELECT * FROM Meta") fun metas(): Flow<List<Meta>>
    @Upsert suspend fun salvar(meta: Meta)
    @Query("DELETE FROM Meta WHERE ano = :ano") suspend fun excluirMeta(ano: Int)
}

@Dao
interface OriginaisDao {
    @Query("SELECT * FROM Original ORDER BY id") fun originais(): Flow<List<Original>>
    @Query("SELECT * FROM Original ORDER BY id") suspend fun lerOriginais(): List<Original>
    @Query("SELECT * FROM Livro") suspend fun lerLivros(): List<Livro>
    @Query("SELECT id FROM Filme WHERE originalEm IS NULL AND catalogoId IS NOT NULL") suspend fun filmesSemBusca(): List<Long>
    @Query("SELECT id FROM Serie WHERE originalEm IS NULL AND catalogoId IS NOT NULL") suspend fun seriesSemBusca(): List<Long>
    @Query("UPDATE Filme SET originalEm = :dia WHERE id = :id") suspend fun filmeProcurado(id: Long, dia: LocalDate): Int
    @Query("UPDATE Serie SET originalEm = :dia WHERE id = :id") suspend fun serieProcurada(id: Long, dia: LocalDate): Int
    @Insert suspend fun inserir(originais: List<Original>)
    @Query("UPDATE Original SET livroId = :livroId WHERE id = :id") suspend fun ligar(id: Long, livroId: Long)
    @Query("UPDATE Original SET dispensado = :dispensado WHERE id = :id") suspend fun dispensar(id: Long, dispensado: Boolean)
    @Query("UPDATE Original SET dispensado = 0 WHERE filmeId IS :filmeId AND serieId IS :serieId") suspend fun restaurar(filmeId: Long?, serieId: Long?)

    /** Em uma transação, para duas buscas ao mesmo tempo não repetirem o livro. Nada é guardado se o título foi excluído. */
    @Transaction
    suspend fun guardar(achados: List<Original>, dia: LocalDate, filmeId: Long?, serieId: Long?) {
        val existe = if (filmeId != null) filmeProcurado(filmeId, dia) else serieProcurada(serieId ?: return, dia)
        if (existe == 0) return
        val conhecidos = lerOriginais().filter { it.filmeId == filmeId && it.serieId == serieId }.mapTo(HashSet()) { it.wikidata }
        val livros = lerLivros()
        inserir(achados.filter { it.wikidata !in conhecidos }.map { o -> o.copy(livroId = livros.firstOrNull(o::eh)?.id) })
    }
}

@Dao
interface AnotacoesDao {
    @Query("SELECT * FROM Anotacao WHERE livroId = :id ORDER BY data DESC, id DESC")
    fun doLivro(id: Long): Flow<List<Anotacao>>
    @Query("SELECT * FROM Anotacao WHERE filmeId = :id ORDER BY data DESC, id DESC")
    fun doFilme(id: Long): Flow<List<Anotacao>>
    @Query("SELECT * FROM Anotacao WHERE serieId = :id ORDER BY data DESC, id DESC")
    fun daSerie(id: Long): Flow<List<Anotacao>>
    @Query("SELECT * FROM Anotacao WHERE episodioId = :id ORDER BY data DESC, id DESC")
    fun doEpisodio(id: Long): Flow<List<Anotacao>>
    @Query("SELECT DISTINCT episodioId FROM Anotacao WHERE episodioId IS NOT NULL")
    suspend fun episodiosAnotados(): List<Long>
    @Upsert suspend fun salvar(anotacao: Anotacao)
    @Delete suspend fun excluir(anotacao: Anotacao)
}

/** Leitura e escrita de tudo de uma vez, para o backup. */
@Dao
abstract class CopiaDao {
    @Query("SELECT * FROM Colecao") abstract suspend fun colecoes(): List<Colecao>
    @Query("SELECT * FROM Filme") abstract suspend fun filmes(): List<Filme>
    @Query("SELECT * FROM Serie") abstract suspend fun series(): List<Serie>
    @Query("SELECT * FROM Episodio") abstract suspend fun episodios(): List<Episodio>
    @Query("SELECT * FROM Visto") abstract suspend fun vistos(): List<Visto>
    @Query("SELECT * FROM Livro") abstract suspend fun livros(): List<Livro>
    @Query("SELECT * FROM Leitura") abstract suspend fun leituras(): List<Leitura>
    @Query("SELECT * FROM Saga") abstract suspend fun sagas(): List<Saga>
    @Query("SELECT * FROM VolumeSaga") abstract suspend fun volumes(): List<VolumeSaga>
    @Query("SELECT * FROM Personagem") abstract suspend fun personagens(): List<Personagem>
    @Query("SELECT * FROM Citacao") abstract suspend fun citacoes(): List<Citacao>
    @Query("SELECT * FROM Lista") abstract suspend fun listas(): List<Lista>
    @Query("SELECT * FROM LivroNaLista") abstract suspend fun livrosNasListas(): List<LivroNaLista>
    @Query("SELECT * FROM Emprestimo") abstract suspend fun emprestimos(): List<Emprestimo>
    @Query("SELECT * FROM Meta") abstract suspend fun metas(): List<Meta>
    @Query("SELECT * FROM Anotacao") abstract suspend fun anotacoes(): List<Anotacao>
    @Query("SELECT * FROM Original") abstract suspend fun originais(): List<Original>

    @Insert abstract suspend fun inserirColecoes(itens: List<Colecao>)
    @Insert abstract suspend fun inserirFilmes(itens: List<Filme>)
    @Insert abstract suspend fun inserirSeries(itens: List<Serie>)
    @Insert abstract suspend fun inserirEpisodios(itens: List<Episodio>)
    @Insert abstract suspend fun inserirVistos(itens: List<Visto>)
    @Insert abstract suspend fun inserirLivros(itens: List<Livro>)
    @Insert abstract suspend fun inserirLeituras(itens: List<Leitura>)
    @Insert abstract suspend fun inserirSagas(itens: List<Saga>)
    @Insert abstract suspend fun inserirVolumes(itens: List<VolumeSaga>)
    @Insert abstract suspend fun inserirPersonagens(itens: List<Personagem>)
    @Insert abstract suspend fun inserirCitacoes(itens: List<Citacao>)
    @Insert abstract suspend fun inserirListas(itens: List<Lista>)
    @Insert abstract suspend fun inserirLivrosNasListas(itens: List<LivroNaLista>)
    @Insert abstract suspend fun inserirEmprestimos(itens: List<Emprestimo>)
    @Insert abstract suspend fun inserirMetas(itens: List<Meta>)
    @Insert abstract suspend fun inserirAnotacoes(itens: List<Anotacao>)
    @Insert abstract suspend fun inserirOriginais(itens: List<Original>)

    // As demais tabelas são apagadas em cascata.
    @Query("DELETE FROM Filme") abstract suspend fun apagarFilmes()
    @Query("DELETE FROM Colecao") abstract suspend fun apagarColecoes()
    @Query("DELETE FROM Serie") abstract suspend fun apagarSeries()
    @Query("DELETE FROM Livro") abstract suspend fun apagarLivros()
    @Query("DELETE FROM Saga") abstract suspend fun apagarSagas()
    @Query("DELETE FROM Lista") abstract suspend fun apagarListas()
    @Query("DELETE FROM Meta") abstract suspend fun apagarMetas()

    @Transaction
    open suspend fun ler() = Registros(
        colecoes(), filmes(), series(), episodios(), vistos(), livros(), leituras(), sagas(), volumes(),
        personagens(), citacoes(), listas(), livrosNasListas(), emprestimos(), metas(), anotacoes(), originais(),
    )

    @Transaction
    open suspend fun substituir(r: Registros) {
        apagarFilmes(); apagarColecoes(); apagarSeries(); apagarLivros(); apagarSagas(); apagarListas(); apagarMetas()
        inserirColecoes(r.colecoes)
        inserirFilmes(r.filmes)
        inserirSeries(r.series)
        inserirEpisodios(r.episodios)
        inserirVistos(r.vistos)
        inserirLivros(r.livros)
        inserirLeituras(r.leituras)
        inserirSagas(r.sagas)
        inserirVolumes(r.volumes)
        inserirPersonagens(r.personagens)
        inserirCitacoes(r.citacoes)
        inserirListas(r.listas)
        inserirLivrosNasListas(r.livrosNasListas)
        inserirEmprestimos(r.emprestimos)
        inserirMetas(r.metas)
        inserirAnotacoes(r.anotacoes)
        inserirOriginais(r.originais)
    }
}
