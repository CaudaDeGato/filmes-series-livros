package app.vereler

import app.vereler.dados.Filme
import app.vereler.dados.Idioma
import app.vereler.dados.Livro
import app.vereler.dados.Reacao
import app.vereler.dados.RepositorioFilmes
import app.vereler.dados.RepositorioLivros
import app.vereler.dados.RepositorioOriginais
import app.vereler.dados.StatusLivro
import app.vereler.rede.BuscaLivros
import app.vereler.rede.BuscaOriginais
import app.vereler.rede.BuscaSagas
import app.vereler.rede.Catalogo
import app.vereler.rede.ErroRede
import app.vereler.rede.EpisodioAchado
import app.vereler.rede.EpisodioProcurado
import app.vereler.rede.Http
import app.vereler.rede.Portugues
import app.vereler.rede.TextosLivros
import app.vereler.rede.Tvdb
import app.vereler.rede.Wikidata
import app.vereler.rede.Wikipedia
import app.vereler.rede.casar
import app.vereler.rede.episodiosDoArtigo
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
    private val catalogo = Catalogo(http, Wikidata(http, "$base/sparql"), base, Wikipedia(http) { "$base/$it.wikipedia" })

    private var chave = ""
    private val portugues = Portugues(http, Wikidata(http, "$base/sparql"), Tvdb(http, { chave }, "$base/tvdb"), "$base/pt.wikipedia")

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
        val repositorio = RepositorioFilmes(banco, catalogo, partes.capas, portugues, TradutorDeTeste)
        val id = repositorio.adicionarSerie(7, "Série", "Series")
        assertEquals(id, repositorio.adicionarSerie(7, "Série"))
        val antes = repositorio.serie(id).first()!!
        assertEquals(listOf("Série", "", "Oi"), listOf(antes.serie.titulo, antes.serie.sinopse, antes.serie.resumo))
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
        // Com o nome em inglês já guardado, a troca não depende da internet.
        suspend fun serie() = repositorio.serie(id).first()!!.serie
        repositorio.mudarIdiomaDaSerie(id, Idioma.INGLES)
        assertEquals(listOf(Idioma.INGLES, "Series", "Oi", "Série"), serie().let { listOf(it.idioma, it.titulo, it.sinopse, it.outroTitulo) })
        repositorio.mudarIdiomaDaSerie(id, Idioma.PORTUGUES)
        assertEquals(listOf("Série", "", "Oi"), serie().let { listOf(it.titulo, it.sinopse, it.resumo) })
    }

    @Test fun `filme antigo busca o ingles uma vez e guarda os dois`() = runBlocking {
        responder = { p ->
            when (p.url.encodedPath) {
                "/sparql" -> resposta(linha("item" to q("Q1"), "fama" to "9", "pt" to "O Filme", "en" to "The Film", "artigoPt" to "F", "artigoEn" to "The Film (2020)"))
                "/pt.wikipedia" -> """{"query":{"pages":[${pagina("F", "F é um filme.")}]}}"""
                "/en.wikipedia" -> """{"query":{"pages":[${pagina("The Film (2020)", "The Film (Portuguese: O Filme, [u ˈfi(l)mi]) is a film.")}]}}"""
                else -> null
            }
        }
        val repositorio = RepositorioFilmes(banco, catalogo, partes.capas, portugues, TradutorDeTeste)
        val id = repositorio.salvarFilme(Filme(catalogoId = 1, titulo = "Meu nome", sinopse = "É um filme.", criadoEm = LocalDate.of(2026, 1, 1)))
        suspend fun textos() = repositorio.filme(id).first()!!.let { it.titulo to it.sinopse }
        assertTrue(repositorio.mudarIdiomaDoFilme(id, Idioma.INGLES))
        assertEquals("The Film" to "The Film is a film.", textos())
        responder = { null }
        assertTrue(repositorio.mudarIdiomaDoFilme(id, Idioma.PORTUGUES))
        assertEquals("Meu nome" to "É um filme.", textos())
    }

    @Test fun `livro tem os textos nos dois idiomas`() = runBlocking {
        responder = { p ->
            when {
                p.url.encodedPath == "/sparql" -> resposta()
                p.url.encodedPath == "/works/OL1W.json" -> """{"description":"The story of a boy and his planet."}"""
                "search.json" in p.url.encodedPath -> if (p.url.queryParameter("lang") == "en") {
                    """{"docs":[{"key":"/works/OL1W","title":"Dune","author_name":["Frank Herbert"],"editions":{"docs":[{"title":"Dune","language":["eng"]}]}}]}"""
                } else {
                    """{"docs":[{"key":"/works/OL1W","title":"Dune","author_name":["Frank Herbert"],"editions":{"docs":[{"title":"Duna","language":["por"]}]}}]}"""
                }
                else -> null
            }
        }
        val busca = BuscaLivros(http, base, base)
        val wikidata = Wikidata(http, "$base/sparql")
        val livros = RepositorioLivros(banco, busca, BuscaSagas(wikidata), TextosLivros(busca, wikidata, Wikipedia(http) { "$base/$it.wikipedia" }), partes.capas)
        assertEquals("Dune", busca.buscar("dune", Idioma.INGLES).single().titulo)
        val id = livros.adicionar(busca.buscar("duna").single())
        suspend fun textos() = livros.livro(id).first()!!.let { listOf(it.titulo, it.sinopse, it.resumo) }
        // A descrição em inglês não ocupa o lugar da portuguesa, mas aparece enquanto não há outra.
        assertEquals(listOf("Duna", "", "The story of a boy and his planet."), textos())
        assertTrue(livros.mudarIdioma(id, Idioma.INGLES))
        assertEquals(listOf("Dune", "The story of a boy and his planet.", "The story of a boy and his planet."), textos())
        // Sem nada no outro idioma, o livro fica como está.
        val semOutro = livros.salvar(Livro(titulo = "Desconhecido", autores = "Alguém", criadoEm = LocalDate.of(2026, 1, 1)))
        assertEquals(false, livros.mudarIdioma(semOutro, Idioma.INGLES))
        assertEquals(Idioma.PORTUGUES, livros.livro(semOutro).first()!!.idioma)
    }

    @Test fun `episodios do artigo da Wikipedia`() {
        val lidos = episodiosDoArtigo(
            "Lista de episódios de X",
            """
            == Episódios ==
            === 1.ª temporada (2008) ===
            {{Tabela de episódios|título=1|episódios=
            {{Lista de episódio/sublista|X
             |NúmeroEpisódio=1
             |NúmeroEpisódio2=1
             |Título=[[Pilot (X)|Pilot]] (Piloto)<ref name="a">{{citar web|url=http://a|título=b}}</ref>
             |DataTransmissãoOriginal = {{nowrap|{{Start date|2008|1|20}}}}
             |Sinopse = '''Walter''' usa [[metanfetamina|a droga]].<br />Fim<ref name="b" />
            }}
            {{Lista de episódio|NúmeroEpisódio=2|Título=Finale (Part 1)|TítuloBR=(''Fim: {{nowrap|Parte 1}}'')|TítuloPT=Final|DataTransmissãoOriginal=27 de janeiro de 2008}}
            }}
            ==== Parte 2 ====
            {{Lista de episódio|NúmeroEpisódio=3|Título=C|TítuloAlter=''Cê'' <small>([[Portugal|PT]])</small><br>''Ce'' <small>([[Brasil|BR]])</small>}}
            === Segunda temporada ===
            {{Lista de episódio|NúmeroEpisódio=4|Título=D|TítuloAlter=Dê}}
            {{Lista de episódio|NúmeroEpisódio=5|Título=E|Sinopse=}}
            === Especiais ===
            {{Lista de episódio|NúmeroEpisódio=1|Título=F}}
            """.trimIndent(),
        )
        assertEquals(listOf(1 to 1, 1 to 2, 1 to 3, 2 to 1, 2 to 2, null to 1), lidos.map { it.temporada to it.numero })
        assertEquals(listOf("Piloto", "Fim: Parte 1", "Ce", "Dê", "", ""), lidos.map { it.titulo })
        assertEquals(listOf("Pilot", "Finale (Part 1)", "C", "D", "E", "F"), lidos.map { it.original })
        assertEquals(listOf(LocalDate.of(2008, 1, 20), LocalDate.of(2008, 1, 27)), lidos.take(2).map { it.dia })
        assertEquals("Walter usa a droga.\nFim", lidos[0].sinopse)
        assertEquals(3, episodiosDoArtigo("X (3.ª temporada)", "{{Lista de episódio\n|NúmeroEpisódio=9\n|Título=A\n}}").single().temporada)
    }

    @Test fun `episodios casam por nome depois numero depois dia`() {
        fun p(t: Int, n: Int, nome: String, dia: Int) = EpisodioProcurado(t, n, nome, LocalDate.of(2020, 1, dia))
        fun a(t: Int, n: Int, nome: String, dia: Int, pt: String) = EpisodioAchado(t, n, nome, LocalDate.of(2020, 1, dia), pt)
        val pares = casar(
            listOf(p(1, 1, "The One", 1), p(1, 2, "Two", 8), p(2, 1, "Three", 20), p(2, 2, "Four", 20), p(3, 1, "Five", 27)),
            listOf(
                a(1, 2, "One", 30, "pelo nome"), a(1, 1, "2", 8, "pelo dia"),
                a(1, 3, "", 20, "três"), a(1, 4, "Otro", 20, "quatro"), a(3, 1, "Outro", 5, "data desmente"),
            ),
        )
        // No mesmo dia, um episódio que falta em uma fonte não desloca os outros.
        assertTrue(casar(listOf(p(3, 1, "A", 1), p(3, 2, "B", 1), p(3, 3, "C", 1)), listOf(a(2, 1, "A", 1, "á"), a(2, 3, "Z", 1, "cê"))).keys == setOf(0))
        assertEquals(listOf("pelo nome", "pelo dia", "três", "quatro", null), (0..4).map { pares[it]?.titulo })
    }

    @Test fun `portugues procura na ordem e cada fonte completa a anterior`() = runBlocking {
        fun ep(n: Int, nome: String?, resumo: String?) =
            """{"seasonNumber":1,"number":$n,"name":${nome?.let { "\"$it\"" }},"overview":${resumo?.let { "\"$it\"" }},"aired":"2020-01-0$n"}"""
        val artigo = "{{Lista de episódio\\n|NúmeroEpisódio=2\\n|Título=Dois\\n|TítuloAlter=Two\\n|Sinopse=Resumo de dois.\\n}}"
        fun paginaWiki(titulo: String, texto: String) = """{"title":"$titulo","revisions":[{"slots":{"main":{"content":"$texto"}}}]}"""
        responder = { p ->
            when (p.url.encodedPath) {
                "/tvdb/login" -> """{"data":{"token":"abc"}}""".takeIf { _ -> "boa" in p.body!!.utf8() }
                "/tvdb/series/9/episodes/default/pt" ->
                    if (p.url.queryParameter("page") == "0") """{"data":{"episodes":[${ep(1, "Um", "Resumo de um.")},
                        ${ep(2, "Two", "He goes to the desert with his friend.")}]},"links":{"next":"x"}}"""
                    else """{"data":{"episodes":[${ep(3, null, null)},${ep(4, null, null)}]},"links":{"next":null}}"""
                "/tvdb/series/9/episodes/default/por" -> """{"data":{"episodes":[]}}"""
                "/sparql" -> if ("P4908" in p.url.queryParameter("query")!!) resposta(
                    linha("temporada" to "1", "numero" to "3", "en" to "Three", "pt" to "Three"),
                    linha("temporada" to "1", "numero" to "4", "en" to "Four", "pt" to "Quatro (X)"),
                ) else resposta(linha("nome" to "X", "daSerie" to "true"))
                "/pt.wikipedia" ->
                    if ("Lista de" in p.url.queryParameter("titles")!!) """{"query":{"pages":[{"title":"X"},${paginaWiki("Lista de episódios de X", "{{:X (1.ª temporada)}}")}]}}"""
                    else """{"query":{"pages":[${paginaWiki("X (1.ª temporada)", artigo)}]}}"""
                else -> null
            }
        }
        val episodios = listOf("One", "Two", "Three", "Four").mapIndexed { i, nome -> EpisodioProcurado(1, i + 1, nome, LocalDate.of(2020, 1, i + 1)) }
        chave = "boa"
        val r = portugues.procurar(7, 9, episodios)
        assertEquals(listOf("Um", "Dois", "", "Quatro"), r.episodios.map { it.titulo })
        assertEquals(listOf("Resumo de um.", "Resumo de dois.", "", ""), r.episodios.map { it.sinopse })
        assertTrue(r.completo)
        assertEquals("Bearer abc", pedidos.first { "episodes" in it.url.encodedPath }.headers["Authorization"])

        // Sem chave, o TheTVDB não é consultado; com uma fonte fora, fica para a próxima vez.
        chave = ""
        pedidos.clear()
        assertEquals(listOf("", "Dois", "", "Quatro"), portugues.procurar(7, 9, episodios).episodios.map { it.titulo })
        assertTrue(pedidos.none { "tvdb" in it.url.encodedPath })
        responder = { null }
        assertEquals(false, portugues.procurar(7, 9, episodios).completo)
    }

    @Test fun `texto em portugues substitui a traducao e sobrevive a atualizacao`() = runBlocking {
        var nomes = listOf("One", "Two")
        responder = { p ->
            when (p.url.encodedPath) {
                "/shows/7" -> """{"id":7,"name":"S","status":"Running","language":"English","externals":{"thetvdb":9},"_embedded":{"episodes":[
                    ${nomes.mapIndexed { i, n -> """{"season":1,"number":${i + 1},"name":"$n","summary":"Text"}""" }.joinToString()}]}}"""
                "/sparql" -> if ("P4908" in p.url.queryParameter("query")!!) resposta() else resposta(linha("nome" to "S (1.ª temporada)"))
                "/pt.wikipedia" -> """{"query":{"pages":[{"title":"S (1.ª temporada)","revisions":[{"slots":{"main":{"content":
                    "{{Lista de episódio|NúmeroEpisódio=1|Título=One|TítuloBR=Um}}"}}}]}]}}"""
                else -> null
            }
        }
        val repositorio = RepositorioFilmes(banco, catalogo, partes.capas, portugues, TradutorDeTeste)
        val id = repositorio.adicionarSerie(7, "S")
        suspend fun episodios() = repositorio.serie(id).first()!!.episodios.map { it.episodio }
        assertEquals(listOf("One", "Two"), episodios().map { it.nome(Idioma.PORTUGUES) })
        repositorio.traduzir(id, episodios()[0].id)
        assertEquals(listOf("pt:One", "Two"), episodios().map { it.nome(Idioma.PORTUGUES) })
        repositorio.traduzir(id)
        assertEquals(listOf("pt:Text", "pt:Text"), episodios().map { it.resumo(Idioma.PORTUGUES) })
        assertTrue(repositorio.deveBuscarPortugues(repositorio.serie(id).first()!!))
        repositorio.buscarPortugues(id)
        assertEquals(listOf("Um", "pt:Two"), episodios().map { it.nome(Idioma.PORTUGUES) })
        assertTrue(!repositorio.deveBuscarPortugues(repositorio.serie(id).first()!!))
        nomes = listOf("One", "Second")
        repositorio.atualizarSerie(id)
        assertEquals(listOf("Um", "Second"), episodios().map { it.nome(Idioma.PORTUGUES) })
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

    private fun obra(obra: String, livro: String, vararg classes: String, campos: List<Triple<String, String, String>>) =
        classes.map { linha("obra" to q(obra), "livro" to q(livro), "campo" to "classe", "valor" to q(it)) } +
            campos.map { (campo, idioma, valor) ->
                linha("obra" to q(obra), "livro" to q(livro), "campo" to campo, "idioma" to idioma, "valor" to valor, "pessoa" to q("A"))
            }

    @Test fun `livro original prefere o volume conhecido e ignora quadrinhos`() = runBlocking {
        val autor = Triple("autor", "en", "Autora")
        val linhas = obra("QS", "Q0", "Q47461344", "Q277759", campos = listOf(Triple("nome", "en", "Lost Tale"), Triple("fama", "", "0"), autor)) +
            obra("QS", "Q1", "Q47461344", "Q277759", campos = listOf(Triple("nome", "en", "The Eye"), Triple("artigo", "pt", "The Eye (livro)"), Triple("saga", "pt", "A Roda"), Triple("saga", "en", "The Wheel"), Triple("fama", "", "30"), autor)) +
            obra("QH", "QH", "Q47461344", "Q1004", campos = listOf(Triple("nome", "en", "Comic"), autor)) +
            obra("QZ", "QZ", "Q47461344", "Q277759", campos = listOf(Triple("nome", "en", "Saga sem volumes"), autor))
        responder = { p -> if ("wikipedia" in p.url.encodedPath) """{"query":{"pages":[${pagina("The Eye (livro)", "The Eye (bra: O Olho) é um livro.")}]}}""" else resposta(*linhas.toTypedArray()) }
        val busca = BuscaOriginais(Wikidata(http, "$base/sparql"), Wikipedia(http) { "$base/$it.wikipedia" })
        val o = busca.buscar(5, serie = true).single()
        assertEquals(listOf("Q1", "O Olho", "The Eye", "Autora", "A Roda"), listOf(o.wikidata, o.titulo, o.tituloIngles, o.autores, o.saga))
        assertTrue("P8600 \"5\"" in pedidos.first().url.queryParameter("query")!!)
    }

    @Test fun `original acompanha o livro registrado`() = runBlocking {
        val linhas = obra("Q1", "Q1", "Q47461344", campos = listOf(Triple("nome", "en", "Dune"), Triple("autor", "en", "Frank Herbert")))
        responder = { resposta(*linhas.toTypedArray()) }
        val originais = RepositorioOriginais(banco, BuscaOriginais(Wikidata(http, "$base/sparql"), Wikipedia(http) { "$base/$it.wikipedia" }), TextosLivros(BuscaLivros(http, base, base), Wikidata(http, "$base/sparql"), Wikipedia(http) { "$base/$it.wikipedia" }))
        val hoje = LocalDate.now()
        val um = partes.filmes.salvarFilme(Filme(catalogoId = 1, titulo = "Duna", outroTitulo = "Dune", criadoEm = hoje))
        partes.filmes.salvarFilme(Filme(catalogoId = 2, titulo = "Dune", outroTitulo = "Duna", idioma = Idioma.INGLES, criadoEm = hoje))
        partes.filmes.salvarFilme(Filme(titulo = "Feito à mão", criadoEm = hoje))
        suspend fun todos() = originais.originais.first()

        originais.procurarPendentes(); originais.procurarPendentes()
        assertEquals(2, pedidos.size)
        assertEquals(listOf(true, true), todos().map { it.paraLer && it.livro == null })
        assertEquals(listOf("Duna", "Duna"), todos().map { it.original.titulo })
        // Mesmo título de outra pessoa não é o livro.
        partes.livros.salvar(Livro(titulo = "Duna", autores = "Outra Pessoa", criadoEm = hoje))
        assertTrue(todos().all { it.livro == null })
        // Escolhido pela sugestão, vale mesmo com outro nome, e para todos os filmes da mesma obra.
        val livro = partes.livros.salvar(Livro(titulo = "Duna, edição de luxo", autores = "F. H.", criadoEm = hoje), originalId = todos().first().original.id)
        assertEquals(listOf(livro, livro), todos().map { it.livro?.id })
        partes.livros.mudarStatus(livro, StatusLivro.LIDO)
        assertTrue(todos().none { it.paraLer })
        // Sem o livro, a sugestão volta; registrado de novo, liga sozinho.
        partes.livros.excluir(partes.livros.livro(livro).first()!!)
        assertTrue(todos().all { it.livro == null && it.paraLer })
        val novo = partes.livros.salvar(Livro(titulo = "Dune: Deluxe", autores = "Frank Herbert", criadoEm = hoje))
        assertEquals(listOf(novo, novo), todos().map { it.livro?.id })
        // Retirado só volta quando a pessoa pede.
        val desfazer = originais.dispensar(todos().first().original)
        assertEquals(0, originais.procurarDoFilme(um).size)
        desfazer(); originais.dispensar(todos().first().original)
        assertEquals(1, originais.procurarDoFilme(um, aMao = true).size)
        assertEquals(2, banco.copia().ler().originais.size)
    }

    @Test fun `originais reais`() = runBlocking {
        org.junit.Assume.assumeTrue(System.getenv("VERELER_REDE") == "1")
        val busca = BuscaOriginais(Wikidata(Http()), Wikipedia(Http()))
        for (id in listOf(47703, 109228991, 164963, 190050, 220741, 574583, 24797403, 185888, 477965, 268679)) println("ORIGINAL FILME $id ${busca.buscar(id, false)}")
        for ((id, nome, outro) in listOf(Triple(82, "Game of Thrones", "Game of Thrones"), Triple(65495, "x", "y"))) {
            val s = banco.filmes().inserir(app.vereler.dados.Serie(catalogoId = id, titulo = nome, outroTitulo = outro, criadoEm = LocalDate.now()))
            println("ORIGINAL GUARDADO ${partes.originais.procurarDaSerie(s)}")
        }
        val f = partes.filmes.salvarFilme(Filme(catalogoId = 47703, titulo = "O Poderoso Chefão", outroTitulo = "The Godfather", criadoEm = LocalDate.now()))
        println("ORIGINAL GUARDADO ${partes.originais.procurarDoFilme(f)}")
        for (id in listOf(82, 44933, 49711, 51, 52341)) println("ORIGINAL SERIE $id ${busca.buscar(id, true)}")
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

    @Test fun `idiomas reais`() = runBlocking {
        org.junit.Assume.assumeTrue(System.getenv("VERELER_REDE") == "1")
        println("LIVROS EN ${runCatching { BuscaLivros(Http()).buscar("duna", Idioma.INGLES).take(4).map { it.titulo } }}")
        val textos = TextosLivros(BuscaLivros(Http()), Wikidata(Http()), Wikipedia(Http()))
        for ((t, a) in listOf("Harry Potter e a pedra filosofal" to "J. K. Rowling", "A guerra dos tronos" to "George R. R. Martin", "Dom Casmurro" to "Machado de Assis", "O Senhor dos Anéis: A Sociedade do Anel" to "J.R.R. Tolkien", "O nome do vento" to "Patrick Rothfuss")) for (i in Idioma.entries) {
            val inicio = System.currentTimeMillis()
            println("LIVRO $t $i ${textos.buscar(null, null, t, a, i).let { it.titulo to it.sinopse.take(90) }} ${System.currentTimeMillis() - inicio} ms")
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

    @Test fun `episodios reais em portugues`() = runBlocking {
        org.junit.Assume.assumeTrue(System.getenv("VERELER_REDE") == "1")
        val real = Http(pausas = List(10) { 1500L })
        for (id in listOf(44933, 169, 27436, 431, 2993)) {
            val s = Catalogo(real).serie(id, textos = false)
            val inicio = System.currentTimeMillis()
            val r = Portugues(real, Wikidata(real), Tvdb(real, { "" }))
                .procurar(id, s.tvdbId, s.episodios.map { EpisodioProcurado(it.temporada, it.numero, it.titulo, it.exibicao) })
            println("PT $id ${System.currentTimeMillis() - inicio} ms completo=${r.completo} nomes=${r.episodios.count { it.titulo.isNotEmpty() }} resumos=${r.episodios.count { it.sinopse.isNotEmpty() }} de ${r.episodios.size}")
            r.episodios.chunked(r.episodios.size / 6).map { it.first() }.forEach { println("   ${it.temporada}x${it.numero} ${it.original} -> ${it.titulo} | ${it.sinopse.take(70)}") }
        }
    }
}
