package app.vereler

import android.database.sqlite.SQLiteDatabase
import app.vereler.dados.Anotacao
import app.vereler.dados.Banco
import app.vereler.dados.ErroBackup
import app.vereler.dados.Filme
import app.vereler.dados.Livro
import app.vereler.dados.Original
import app.vereler.dados.Reacao
import app.vereler.dados.SituacaoLeitura
import app.vereler.dados.StatusFilme
import app.vereler.dados.StatusLivro
import app.vereler.dados.Tema
import app.vereler.dominio.StatusSerie
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = AppDeTeste::class, sdk = [35])
class DadosTest {
    private val banco = bancoDeTeste()
    private val partes = Partes(contexto, banco)
    private val hoje = LocalDate.now()

    @After fun fechar() = banco.close()

    @Test fun `marcar desmarcar e rever serie`() = runTest {
        val f = partes.filmes
        val id = f.criarSerie("Série", listOf(3, 2), encerrada = true)
        suspend fun s() = f.serie(id).first()!!
        f.marcarEpisodio(s().proximo!!.episodio.id, hoje)
        assertEquals(1, s().vistos)
        val desfazer = f.marcarFaltantes(id, null) { it.temporada == 1 }
        assertEquals(3, s().vistos)
        desfazer()
        assertEquals(1, s().vistos)
        f.marcarFaltantes(id, hoje) { true }
        assertEquals(StatusSerie.ASSISTIDO, s().status)
        f.rever(s().serie)
        assertEquals(StatusSerie.VENDO, s().status)
        assertEquals(0, s().vistos)
        f.marcarEpisodio(s().proximo!!.episodio.id, hoje)
        assertEquals(2, s().episodios.first().vezes)
        f.pararDeRever(s().serie)
        assertEquals(StatusSerie.ASSISTIDO, s().status)
        assertEquals(2, s().episodios.first().vezes)
    }

    @Test fun `desfazer devolve o status do filme`() = runTest {
        val id = partes.filmes.salvarFilme(Filme(titulo = "F", status = StatusFilme.VENDO, criadoEm = hoje))
        val desfazer = partes.filmes.marcarFilme(id, hoje)
        assertEquals(StatusFilme.ASSISTIDO, partes.filmes.filme(id).first()!!.status)
        desfazer()
        assertEquals(StatusFilme.VENDO, partes.filmes.filme(id).first()!!.status)
        assertTrue(partes.filmes.vistosDoFilme(id).first().isEmpty())
    }

    @Test fun `status do livro cuida das leituras e da saga`() = runTest {
        val l = partes.livros
        val id = l.salvar(Livro(titulo = "Um", criadoEm = hoje))
        val saga = l.criarSaga("Saga", l.livro(id).first())
        l.salvar(app.vereler.dados.VolumeSaga(sagaId = saga, ordem = 2, titulo = "Dóis!"))
        suspend fun leituras() = l.leituras(id).first()
        suspend fun saga() = l.sagas.first().single()

        l.mudarStatus(id, StatusLivro.LENDO)
        assertEquals(SituacaoLeitura.ABERTA, leituras().single().situacao)
        val desfazer = l.mudarStatus(id, StatusLivro.LIDO)
        assertEquals(hoje, leituras().single().fim)
        assertEquals(1, saga().lidos)
        desfazer()
        assertEquals(StatusLivro.LENDO, l.livro(id).first()!!.status)
        assertEquals(0, saga().lidos)
        l.mudarStatus(id, StatusLivro.LIDO)
        l.mudarStatus(id, StatusLivro.LENDO) // releitura
        assertEquals(2, leituras().size)
        assertEquals(1, saga().lidos)

        // Um livro novo ocupa o volume de mesmo título, sem ligar para acento nem pontuação.
        val dois = l.salvar(Livro(titulo = "dois", criadoEm = hoje))
        assertEquals(dois, saga().volumes[1].livro?.id)
    }

    @Test fun `backup volta igual com capas e ajustes`() = runTest {
        val capa = partes.capaLisa(0xFF3366CC.toInt())
        val livro = partes.livros.salvar(Livro(titulo = "Ação", capa = capa.arquivo, cor = capa.cor, reacao = Reacao.CORACAO, criadoEm = hoje))
        partes.livros.mudarStatus(livro, StatusLivro.LIDO)
        partes.livros.salvar(Anotacao(livroId = livro, data = hoje, texto = "nota \"com aspas\""))
        partes.filmes.marcarFaltantes(partes.filmes.criarSerie("S", listOf(2), false), hoje) { true }
        val filme = partes.filmes.salvarFilme(Filme(titulo = "F", criadoEm = hoje))
        banco.originais().inserir(listOf(Original(filmeId = filme, wikidata = "Q1", titulo = "Ação", tituloIngles = "Action", livroId = livro)))
        partes.preferencias.mudar { it.copy(tema = Tema.AMOLED, ocultarSpoilers = false) }
        val antes = banco.copia().ler()
        val arquivo = ByteArrayOutputStream().also { partes.backup.exportar(it) }.toByteArray()

        partes.livros.excluir(antes.livros.single())
        val sobra = partes.capaLisa(0)
        partes.preferencias.mudar { it.copy(tema = Tema.CLARO) }
        partes.backup.restaurar(arquivo.inputStream())

        assertEquals(antes, banco.copia().ler())
        assertTrue(partes.capas.arquivo(capa.arquivo).exists())
        assertFalse(partes.capas.arquivo(sobra.arquivo).exists())
        assertEquals(Tema.AMOLED, partes.preferencias.ajustes.first().tema)
    }

    @Test fun `versao 1 do banco vira a atual sem perder registros`() = runTest {
        val v1 = JSONObject(File("schemas/app.vereler.dados.Banco/1.json").readText()).getJSONObject("database")
        val arquivo = contexto.getDatabasePath("ver-e-ler.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(arquivo, null).use { db ->
            val tabelas = v1.getJSONArray("entities")
            for (i in 0 until tabelas.length()) tabelas.getJSONObject(i).let { t ->
                fun criar(o: JSONObject) = db.execSQL(o.getString("createSql").replace("\${TABLE_NAME}", t.getString("tableName")))
                criar(t)
                t.optJSONArray("indices")?.let { for (k in 0 until it.length()) criar(it.getJSONObject(k)) }
            }
            v1.getJSONArray("setupQueries").let { for (i in 0 until it.length()) db.execSQL(it.getString(i)) }
            db.execSQL("INSERT INTO Filme (id, tmdbId, titulo, sinopse, status, criadoEm) VALUES (4, 99, 'Fica', '', 'ASSISTIDO', '2026-12-31')")
            db.execSQL("INSERT INTO Visto (filmeId, data, rodada) VALUES (4, '2026-12-31', 0)")
            db.version = 1
        }
        val novo = Banco.abrir(contexto)
        val depois = novo.copia().ler()
        novo.close()
        assertEquals(listOf("Fica" to null), depois.filmes.map { it.titulo to it.catalogoId })
        assertEquals(4L, depois.vistos.single().filmeId)
    }

    @Test fun `backup invalido nao altera nada`() = runTest {
        partes.livros.salvar(Livro(titulo = "Fica", criadoEm = hoje))
        val antes = banco.copia().ler()
        fun zip(vararg itens: Pair<String, String>) = ByteArrayOutputStream().also { saida ->
            ZipOutputStream(saida).use { z -> itens.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        }.toByteArray()
        listOf(
            "lixo".toByteArray(),
            zip("outro.txt" to "x"),
            zip("dados.json" to "{"),
            zip("dados.json" to """{"versao":99,"registros":{}}"""),
            // Leitura de um livro que não existe.
            zip("dados.json" to """{"versao":1,"registros":{"leituras":[{"id":1,"livroId":77}]}}"""),
            zip("../../fora.jpg" to "x", "capas/../../fora.jpg" to "x"),
        ).forEach { arquivo ->
            assertThrows(ErroBackup::class.java) { kotlinx.coroutines.runBlocking { partes.backup.restaurar(arquivo.inputStream()) } }
            assertEquals(antes, banco.copia().ler())
        }
    }
}
