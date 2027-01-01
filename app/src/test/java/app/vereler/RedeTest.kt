package app.vereler

import app.vereler.dados.Reacao
import app.vereler.dados.RepositorioFilmes
import app.vereler.rede.BuscaLivros
import app.vereler.rede.BuscaSagas
import app.vereler.rede.ErroRede
import app.vereler.rede.Http
import app.vereler.rede.SemChaveTmdb
import app.vereler.rede.Tmdb
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = AppDeTeste::class, sdk = [35])
class RedeTest {
    private val pedidos = mutableListOf<RecordedRequest>()
    private var responder: (RecordedRequest) -> String? = { null }
    private val servidor = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                pedidos += request
                return responder(request)?.let { MockResponse(body = it) } ?: MockResponse(code = 429)
            }
        }
        start()
    }
    private val base = servidor.url("").toString().trimEnd('/')
    private val banco = bancoDeTeste()
    private val partes = Partes(contexto, banco)

    @After fun fechar() {
        servidor.close()
        banco.close()
    }

    private fun tmdb(chave: String = "abc") = Tmdb(Http(), base) { chave }

    @Test fun `busca mistura filmes e series e ignora pessoas`() = runBlocking {
        responder = {
            """{"results":[{"id":1,"media_type":"movie","title":"Filme","release_date":"2020-01-02","poster_path":"/a.jpg"},
            {"id":2,"media_type":"tv","name":"Série","first_air_date":""},{"id":3,"media_type":"person","name":"X"}]}"""
        }
        val r = tmdb().buscar("a b&c")
        assertEquals(listOf("Filme" to "2020", "Série" to ""), r.map { it.titulo to it.ano })
        assertEquals("a b&c", pedidos.single().url.queryParameter("query"))
        assertEquals("abc", pedidos.single().url.queryParameter("api_key"))
        tmdb("t".repeat(200)).buscar("x")
        assertEquals("Bearer " + "t".repeat(200), pedidos.last().headers["Authorization"])
        assertNull(pedidos.last().url.queryParameter("api_key"))
        assertThrows(SemChaveTmdb::class.java) { runBlocking { tmdb("").buscar("x") } }
        Unit
    }

    @Test fun `filme usa a estreia no Brasil`() = runBlocking {
        responder = {
            """{"id":1,"title":"F","runtime":0,"release_date":"2026-05-01","belongs_to_collection":{"id":9,"name":"Col"},"release_dates":{"results":[
            {"iso_3166_1":"BR","release_dates":[{"type":1,"release_date":"2026-04-01T00:00:00.000Z"},{"type":3,"release_date":"2026-05-14T00:00:00.000Z"}]}]}}"""
        }
        val f = tmdb().filme(1)
        assertEquals(LocalDate.of(2026, 5, 14), f.lancamento)
        assertNull(f.duracao)
        assertEquals(9, f.colecaoId)
    }

    @Test fun `atualizar serie preserva registros e tira episodio fantasma`() = runBlocking {
        fun episodio(n: Int, nome: String) = """{"season_number":1,"episode_number":$n,"name":"$nome","air_date":"2026-01-0$n","runtime":40}"""
        var episodios = listOf(episodio(1, "Um"), episodio(2, "Dois"), episodio(3, "Fantasma"))
        responder = { p ->
            val temporadas = """"id":7,"name":"S","status":"Returning Series","seasons":[{"season_number":1}]"""
            if (p.url.queryParameter("append_to_response") == null) "{$temporadas}" else "{$temporadas,\"season/1\":{\"episodes\":$episodios}}"
        }
        val repositorio = RepositorioFilmes(banco, tmdb(), partes.capas)
        val id = repositorio.adicionarSerie(7)
        assertEquals(id, repositorio.adicionarSerie(7))
        val um = repositorio.serie(id).first()!!.episodios.first().episodio
        repositorio.marcarEpisodio(um.id, null)
        repositorio.reagirEpisodio(um.id, Reacao.CIMA)
        episodios = listOf(episodio(1, "Um novo"), episodio(2, "Dois"), episodio(4, "Quatro"))
        repositorio.atualizarSerie(id)
        val depois = repositorio.serie(id).first()!!.episodios
        assertEquals(listOf("Um novo", "Dois", "Quatro"), depois.map { it.episodio.titulo })
        assertEquals(um.id, depois.first().episodio.id)
        assertEquals(Reacao.CIMA, depois.first().episodio.reacao)
        assertEquals(1, depois.first().vezes)
    }

    @Test fun `busca de livros funciona com uma fonte fora`() = runBlocking {
        val openLibrary = """{"docs":[{"key":"/works/OL1W","title":"Dune","author_name":["Frank Herbert"],"cover_i":5,
            "editions":{"docs":[{"title":"Duna","isbn":["8576","9788576573135"]}]}}]}"""
        responder = { if ("search.json" in it.url.encodedPath) openLibrary else null }
        val busca = BuscaLivros(Http(), base, base)
        val livro = busca.buscar("duna").single()
        assertEquals(listOf("Duna", "9788576573135", "https://covers.openlibrary.org/b/id/5-L.jpg"), listOf(livro.titulo, livro.isbn, livro.capaUrl))
        busca.buscar("978-85-7657-313-5")
        assertTrue(pedidos.any { it.url.queryParameter("q") == "isbn:9788576573135" })
        responder = { null }
        assertThrows(ErroRede::class.java) { runBlocking { busca.buscar("duna") } }
        Unit
    }

    @Test fun `saga encontrada pelo titulo e autor`() = runBlocking {
        fun linha(vararg campos: Pair<String, String>) = campos.joinToString(",", "{", "}") { (c, v) -> """"$c":{"value":"$v"}""" }
        fun q(id: String) = "http://www.wikidata.org/entity/$id"
        fun resposta(vararg linhas: String) = """{"results":{"bindings":[${linhas.joinToString(",")}]}}"""
        responder = { p ->
            if ("mwapi" in p.url.queryParameter("query").orEmpty()) resposta(
                linha("livro" to q("Q9"), "saga" to q("QX"), "nome" to "Duna", "autor" to "Outro"),
                linha("livro" to q("Q1"), "saga" to q("QS"), "nome" to "O Messias de Duna", "autor" to "Frank Herbert"),
            ) else resposta(
                linha("livro" to q("QS"), "nome" to "Duna (série)", "idioma" to "pt"),
                linha("livro" to q("Q2"), "ordem" to "2", "nome" to "O Messias de Duna", "idioma" to "pt"),
                linha("livro" to q("Q2"), "ordem" to "2", "nome" to "Dune Messiah", "idioma" to "en"),
                linha("livro" to q("Q1"), "ordem" to "1", "nome" to "Dune", "idioma" to "en"),
                linha("livro" to q("Q1"), "ordem" to "1", "nome" to "Duna", "idioma" to "pt", "outro" to "true"),
                linha("livro" to q("Q3"), "ordem" to "1.5", "nome" to "Conto", "idioma" to "pt"),
            )
        }
        val busca = BuscaSagas(Http(), "$base/sparql")
        val saga = busca.buscar("Messias de Duna: \"edição\" nova", "Frank Herbert")!!
        assertEquals("Duna (série)", saga.nome)
        assertEquals(listOf(1 to "Dune", 2 to "O Messias de Duna"), saga.volumes.map { it.ordem to it.titulo })
        assertTrue("duna" in saga.volumes[0].chaves)
        assertNull(busca.buscar("Messias de Duna", "Outra Pessoa"))
    }

    /** Consulta os serviços de verdade; só roda com VERELER_REDE=1, para os testes comuns não dependerem deles. */
    @Test fun `servicos reais respondem`() = runBlocking {
        org.junit.Assume.assumeTrue(System.getenv("VERELER_REDE") == "1")
        val duna = BuscaLivros(Http()).buscar("duna frank herbert")
        println("LIVROS ${duna.take(6).map { listOf(it.titulo, it.autores, it.paginas, it.isbn, it.capaUrl) }}")
        println("SINOPSE ${BuscaLivros(Http()).sinopse(duna.first { it.origem.startsWith("/works/") }).take(200)}")
        println("CAPA ${partes.capas.baixar(duna.first { it.capaUrl != null }.capaUrl)}")
        val id = partes.livros.adicionar(duna.first { it.titulo == "Messias de Duna" })
        println("SAGA ${partes.livros.buscarSaga(id)} ${partes.livros.sagas.first().single().volumes.map { it.volume.titulo to it.livro?.titulo }}")
        for (t in listOf("Harry Potter e a pedra filosofal" to "J. K. Rowling", "A guerra dos tronos" to "George R. R. Martin", "Dom Casmurro" to "Machado de Assis")) {
            println("SAGA ${t.first}: ${BuscaSagas(Http()).buscar(t.first, t.second)?.let { s -> s.nome to s.volumes.map { it.titulo } }}")
        }
        assertEquals("O TMDB recusou a chave. Confira nos ajustes.", assertThrows(ErroRede::class.java) { runBlocking { Tmdb(Http()) { "x" }.buscar("a") } }.message)
    }
}
