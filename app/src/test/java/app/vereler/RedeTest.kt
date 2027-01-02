package app.vereler

import app.vereler.dados.Reacao
import app.vereler.dados.RepositorioFilmes
import app.vereler.rede.BuscaLivros
import app.vereler.rede.BuscaSagas
import app.vereler.rede.Catalogo
import app.vereler.rede.ErroRede
import app.vereler.rede.Http
import app.vereler.rede.Wikidata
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

    private val http = Http(pausas = emptyList())
    private val catalogo = Catalogo(http, Wikidata(http, "$base/sparql"), base) { "$base/$it.wikipedia" }

    private fun linha(vararg campos: Pair<String, String>) = campos.joinToString(",", "{", "}") { (c, v) -> """"$c":{"value":"$v"}""" }
    private fun q(id: String) = "http://www.wikidata.org/entity/$id"
    private fun resposta(vararg linhas: String) = """{"results":{"bindings":[${linhas.joinToString(",")}]}}"""
    private fun pagina(titulo: String, texto: String) =
        """{"title":"$titulo","extract":"$texto","thumbnail":{"source":"https://img/$titulo.jpg?utm=1"}}"""

    @Test fun `busca usa o nome do Brasil e junta as fontes`() = runBlocking {
        responder = { p ->
            when (p.url.encodedPath) {
                "/sparql" -> resposta(
                    linha("item" to q("Q1"), "fama" to "90", "data" to "2008-01-20T00:00:00Z", "serie" to "169", "en" to "Breaking Bad"),
                    linha("item" to q("Q2"), "fama" to "36", "serie" to "44933", "br" to "Severance", "en" to "Severance", "artigoPt" to "Severance"),
                    linha("item" to q("Q3"), "fama" to "5", "data" to "2020-01-01T00:00:00Z", "br" to "A Ruptura Total", "en" to "Break"),
                    linha("item" to q("Q4"), "fama" to "9", "br" to "Rupture", "en" to "Rupture", "outros" to "Ruptura Final", "artigoEn" to "Rupture (film)"),
                )
                "/pt.wikipedia" -> """{"query":{"pages":[${pagina("Severance", "Severance (bra: Ruptura; prt: Severance) é uma série.")}]}}"""
                "/en.wikipedia" -> """{"query":{"pages":[${pagina("Rupture (film)", "Rupture is a film.")}]}}"""
                "/search/shows" -> """[{"show":{"id":44933,"name":"Severance","premiered":"2022-02-18","image":{"medium":"https://tv/s.jpg"}}},
                    {"show":{"id":7,"name":"Ruptura","premiered":"2001-01-01"}},{"show":{"id":8,"name":"Outra"}}]"""
                else -> null
            }
        }
        val r = catalogo.buscar("ruptura \"x")
        assertEquals("""ruptura  x haswbstatement:P57|P8600""", Regex("gsrsearch \"(.*?)\"").find(pedidos.first { it.url.encodedPath == "/sparql" }.url.queryParameter("query")!!)!!.groupValues[1])
        assertTrue(r.isNotEmpty())
        val certo = catalogo.buscar("ruptura")
        assertEquals(listOf("Ruptura", "Ruptura", "Ruptura Final", "A Ruptura Total"), certo.map { it.titulo })
        assertEquals(listOf(44933, 7, 4, 3), certo.map { it.id })
        assertEquals(listOf("https://tv/s.jpg", null, "https://img/Rupture (film).jpg", null), certo.map { it.capaUrl })
        // Com o Wikidata fora, o TVmaze ainda responde; com os dois fora, a busca avisa.
        responder = { if (it.url.encodedPath == "/search/shows") """[{"show":{"id":7,"name":"Ruptura"}}]""" else null }
        assertEquals(listOf(7), catalogo.buscar("ruptura").map { it.id })
        responder = { null }
        assertThrows(ErroRede::class.java) { runBlocking { catalogo.buscar("ruptura") } }
        Unit
    }

    @Test fun `filme usa a estreia no Brasil e a menor saga`() = runBlocking {
        responder = { p ->
            when (p.url.encodedPath) {
                "/sparql" -> resposta(
                    linha("dia" to "2026-05-01T00:00:00Z"), linha("dia" to "2026-05-14T00:00:00Z", "lugar" to q("Q155")),
                    linha("duracao" to "228"), linha("duracao" to "178"),
                    linha("saga" to q("Q20"), "sagaNome" to "Universo", "idioma" to "pt", "filmes" to "8"),
                    linha("saga" to q("Q10"), "sagaNome" to "Trilogy", "idioma" to "en", "filmes" to "3"),
                    linha("saga" to q("Q10"), "sagaNome" to "Trilogia", "idioma" to "pt-br", "filmes" to "3"),
                    linha("pt" to "F"),
                )
                "/pt.wikipedia" -> """{"query":{"pages":[${pagina("F", "F (Brasil: O Filme: Um / Portugal: Filme (1)) é um filme.\\nFala de algo (bom).")}]}}"""
                else -> null
            }
        }
        val f = catalogo.filme(1)
        assertEquals(LocalDate.of(2026, 5, 14), f.lancamento)
        assertEquals(178, f.duracao)
        assertEquals(10 to "Trilogia", f.colecaoId to f.colecaoNome)
        assertEquals("F é um filme.\nFala de algo (bom).", f.sinopse)
        assertEquals("https://img/F.jpg", f.capaUrl)
    }

    @Test fun `atualizar serie preserva registros e tira episodio fantasma`() = runBlocking {
        fun episodio(n: Int, nome: String) = """{"season":1,"number":$n,"name":"$nome","airdate":"2026-01-0$n","runtime":40,"summary":"<p>A &amp; <b>B</b></p>"}"""
        var episodios = listOf(episodio(1, "Um"), episodio(2, "Episode 2"), episodio(3, "Fantasma"), """{"season":1,"number":null,"name":"Especial"}""")
        responder = { p ->
            if (p.url.encodedPath == "/shows/7") """{"id":7,"name":"S","status":"Running","summary":"<p>Oi</p>","_embedded":{"episodes":$episodios}}""" else null
        }
        val repositorio = RepositorioFilmes(banco, catalogo, partes.capas)
        val id = repositorio.adicionarSerie(7, "Série")
        assertEquals(id, repositorio.adicionarSerie(7, "Série"))
        val antes = repositorio.serie(id).first()!!
        assertEquals("Série" to "Oi", antes.serie.titulo to antes.serie.sinopse)
        assertEquals(listOf("Um", "", "Fantasma"), antes.episodios.map { it.episodio.titulo })
        val um = antes.episodios.first().episodio
        assertEquals("A & B", um.sinopse)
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
        val busca = BuscaLivros(http, base, base)
        val livro = busca.buscar("duna").single()
        assertEquals(listOf("Duna", "9788576573135", "https://covers.openlibrary.org/b/id/5-L.jpg"), listOf(livro.titulo, livro.isbn, livro.capaUrl))
        busca.buscar("978-85-7657-313-5")
        assertTrue(pedidos.any { it.url.queryParameter("q") == "isbn:9788576573135" })
        responder = { null }
        assertThrows(ErroRede::class.java) { runBlocking { busca.buscar("duna") } }
        Unit
    }

    @Test fun `saga encontrada pelo titulo e autor`() = runBlocking {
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
        val busca = BuscaSagas(Wikidata(http, "$base/sparql"))
        val saga = busca.buscar("Messias de Duna: \"edição\" nova", "Frank Herbert")!!
        assertEquals("Duna (série)", saga.nome)
        assertEquals(listOf(1 to "Dune", 2 to "O Messias de Duna"), saga.volumes.map { it.ordem to it.titulo })
        assertTrue("duna" in saga.volumes[0].chaves)
        assertNull(busca.buscar("Messias de Duna", "Outra Pessoa"))
    }

    @Test fun `so a Wikimedia recebe o link do repositorio`() {
        for (s in listOf("pt.wikipedia.org", "query.wikidata.org", "upload.wikimedia.org")) assertTrue(s, "github.com" in Http.agente(s))
        for (s in listOf("api.tvmaze.com", "openlibrary.org", "wikipedia.org.exemplo.com")) assertTrue(s, "github.com" !in Http.agente(s))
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
            println("SAGA ${t.first}: ${BuscaSagas(Wikidata(Http())).buscar(t.first, t.second)?.let { s -> s.nome to s.volumes.map { it.titulo } }}")
        }
    }

    @Test fun `catalogo real responde`() = runBlocking {
        org.junit.Assume.assumeTrue(System.getenv("VERELER_REDE") == "1")
        for (t in listOf("o poderoso chefão", "o senhor dos anéis", "se beber não case", "ruptura")) {
            val inicio = System.currentTimeMillis()
            val r = partes.catalogo.buscar(t)
            println("BUSCA $t ${System.currentTimeMillis() - inicio} ms: ${r.take(6).map { listOf(if (it.serie) "S" else "F", it.id, it.titulo, it.ano, it.capaUrl != null) }}")
        }
        for ((id, t) in listOf(47703 to "O Poderoso Chefão", 124714245 to "Duna: Parte Três")) {
            val f = partes.filmes.filme(partes.filmes.adicionarFilme(id, t)).first()!!
            println("FILME ${listOf(f.titulo, f.lancamento, f.duracao, f.capa, f.cor)} ${f.sinopse.take(160)}")
        }
        println("COLECOES ${partes.filmes.colecoes.first()} ${partes.catalogo.filmesDaColecao(3225260).map { it.titulo }}")
        val s = partes.filmes.serie(partes.filmes.adicionarSerie(44933, "Ruptura")).first()!!
        println("SERIE ${listOf(s.serie.capa, s.serie.fundo, s.serie.encerrada, s.status)} ${s.serie.sinopse.take(160)} ${s.episodios.takeLast(2).map { it.episodio }}")
    }
}
