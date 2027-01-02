package app.vereler

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import app.vereler.dados.Anotacao
import app.vereler.dados.CapaSalva
import app.vereler.dados.Colecao
import app.vereler.dados.CorDestaque
import app.vereler.dados.Episodio
import app.vereler.dados.Filme
import app.vereler.dados.Fonte
import app.vereler.dados.Livro
import app.vereler.dados.Original
import app.vereler.dados.Reacao
import app.vereler.dados.Serie
import app.vereler.dados.StatusFilme
import app.vereler.dados.StatusLivro
import app.vereler.dados.Tema
import app.vereler.dados.VolumeSaga
import app.vereler.ui.App
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Percorre o app com dados de exemplo. Com `-Proborazzi.test.record=true`, grava as imagens em build/telas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = AppDeTeste::class, sdk = [35], qualifiers = "pt-rBR-w411dp-h891dp-xxhdpi")
class TelasTest {
    /** Por fora da regra da tela: o banco só fecha depois que ela para de consultá-lo. */
    @get:Rule(order = 0) val fecharBanco = object : ExternalResource() {
        override fun after() = banco.close()
    }
    @get:Rule(order = 1) val tela = createComposeRule()
    private val banco = bancoDeTeste()
    private val partes = Partes(contexto, banco, httpSemRede(), TradutorDeTeste)
    private val hoje = LocalDate.now()

    private fun foto(nome: String) {
        tela.waitForIdle()
        tela.onAllNodes(isRoot()).onLast().captureRoboImage("build/telas/$nome.png")
    }

    private fun tocar(texto: String) = tela.onAllNodesWithText(texto).onFirst().performClick()
    private fun tocarIcone(descricao: String) = tela.onAllNodesWithContentDescription(descricao).onFirst().performClick()
    private fun rolarAte(texto: String) = tela.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(texto))
    private fun esperar(texto: String) = tela.waitUntil(5000) { tela.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }

    private fun capa(ceu: Long, sol: Long, chao: Long, larga: Boolean = false): CapaSalva {
        val (w, h) = if (larga) 780 to 440 else 400 to 600
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(b).apply {
            drawColor(ceu.toInt())
            drawCircle(w * 0.62f, h * 0.35f, h * 0.22f, Paint().apply { color = sol.toInt(); isAntiAlias = true })
            drawRect(0f, h * 0.72f, w.toFloat(), h.toFloat(), Paint().apply { color = chao.toInt() })
        }
        val nome = "${UUID.randomUUID()}.jpg"
        partes.capas.arquivo(nome).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return CapaSalva(nome, sol.toInt())
    }

    private fun preencher() = runBlocking {
        val dao = banco.filmes()
        suspend fun serie(nome: String, c: CapaSalva, fundo: CapaSalva?, vistos: Int): Long {
            val id = dao.inserir(Serie(catalogoId = nome.hashCode(), titulo = nome, capa = c.arquivo, fundo = fundo?.arquivo, cor = c.cor, criadoEm = hoje,
                sinopse = "Em uma vila de pescadores, a maré sobe um pouco mais a cada noite. Quem fica precisa descobrir o que ela quer levar."))
            dao.inserirEpisodios((1..10).map {
                Episodio(serieId = id, temporada = 1, numero = it, titulo = "Título $it", sinopse = "Resumo secreto $it", duracao = 48, exibicao = hoje.minusDays(3L * (9 - it)))
            })
            repeat(vistos) { partes.filmes.marcarEpisodio(partes.filmes.serie(id).first()!!.proximo!!.episodio.id, hoje.minusDays(20L * (vistos - it))) }
            return id
        }
        val mare = capa(0xFF31406B, 0xFFF2B84B, 0xFF1D2644)
        val farol = capa(0xFFB84F3E, 0xFFF4D6AE, 0xFF6B2A2A)
        val vale = capa(0xFF2F6B5E, 0xFFBFE3C4, 0xFF1A3F38)
        val orbita = capa(0xFF5A3F78, 0xFFEC9DB3, 0xFF32224A)
        serie("O Faroleiro", farol, null, 3)
        serie("Vale Cinzento", vale, null, 1)
        val id = serie("Maré Alta", mare, capa(0xFF31406B, 0xFFF2B84B, 0xFF1D2644, larga = true), 4)
        partes.filmes.serie(id).first()!!.episodios.take(4).forEachIndexed { i, e ->
            partes.filmes.reagirEpisodio(e.episodio.id, if (i == 2) Reacao.CIMA else Reacao.CORACAO)
        }
        val colecao = dao.inserir(Colecao(catalogoId = 1, nome = "Órbita: a coleção"))
        val f1 = partes.filmes.salvarFilme(Filme(titulo = "Órbita Nove", capa = orbita.arquivo, cor = orbita.cor, duracao = 121, colecaoId = colecao, reacao = Reacao.CORACAO, criadoEm = hoje, lancamento = hoje.minusYears(2)))
        partes.filmes.marcarFilme(f1, hoje)
        partes.filmes.salvarFilme(Filme(titulo = "Órbita Dez", capa = vale.arquivo, cor = vale.cor, colecaoId = colecao, criadoEm = hoje, lancamento = hoje.plusDays(12), status = StatusFilme.QUERO))

        val casa = partes.livros.salvar(Livro(titulo = "A Casa das Marés", outroTitulo = "The House of Tides", sinopse = "Uma casa na praia.", outraSinopse = "A house by the sea.", autores = "L. Amaral", capa = farol.arquivo, cor = 0xFFB84F3E.toInt(), paginas = 312, ano = 2019, criadoEm = hoje))
        val baixa = partes.livros.salvar(Livro(titulo = "Maré Baixa", autores = "L. Amaral", capa = mare.arquivo, cor = mare.cor, paginas = 280, reacao = Reacao.CORACAO, criadoEm = hoje))
        listOf("O Cartógrafo" to vale, "Sal e Névoa" to orbita, "As Nove Torres" to mare).forEach { (t, c) ->
            partes.livros.salvar(Livro(titulo = t, autores = "R. Veiga", capa = c.arquivo, cor = c.cor, criadoEm = hoje))
        }
        partes.livros.mudarStatus(baixa, StatusLivro.LIDO)
        partes.livros.mudarStatus(casa, StatusLivro.LENDO)
        val saga = partes.livros.criarSaga("Marés")
        listOf("Maré Baixa" to baixa, "A Casa das Marés" to casa, "O Farol" to null).forEachIndexed { i, (t, l) ->
            partes.livros.salvar(VolumeSaga(sagaId = saga, ordem = i + 1, titulo = t, livroId = l))
        }
        partes.livros.definirMeta(hoje.year, 24)
        partes.livros.salvar(Anotacao(livroId = casa, data = hoje, texto = "O farol aparece logo na primeira página."))
    }

    @Test fun filmesESeries() {
        preencher()
        runBlocking { partes.preferencias.mudar { it.copy(tema = Tema.CLARO) } }
        tela.setContent { App(partes) }
        esperar("Maré Alta")
        foto("01-filmes-inicio")
        tocar("Marcar visto")
        esperar("T1 · E5: visto. O que achou?")
        foto("02-filmes-reacao")
        tocarIcone("Gostei")
        tela.waitUntil(5000) { runBlocking { partes.filmes.series.first() }.any { s -> s.episodios.any { it.episodio.numero == 5 && it.episodio.reacao == Reacao.CIMA } } }
        rolarAte("Biblioteca"); tocar("Biblioteca"); esperar("Procurar na biblioteca"); foto("03-filmes-biblioteca"); tocarIcone("Voltar")
        tocar("Calendário"); esperar("Hoje"); foto("04-calendario")
        tocar("Números"); foto("05-numeros")
        tocar(hoje.year.toString()); foto("06-numeros-ano")
        tocar("Ver retrospectiva de ${hoje.year}"); esperar("de filmes e séries"); foto("07-retrospectiva")
        tocarIcone("Voltar")
        tocar("Início"); tocar("Maré Alta"); esperar("Temporada 1"); foto("08-serie")
        // Episódio não visto não mostra o título até tocar.
        rolarAte("Episódio 7")
        assertEquals(0, tela.onAllNodesWithText("7. Título 7").fetchSemanticsNodes().size)
        tocar("Episódio 7"); foto("09-episodio-oculto")
        tocar("Toque para ver imagem, título e resumo")
        tela.onNodeWithText("Resumo secreto 7").assertIsDisplayed()
        foto("10-episodio-em-ingles")
        tocar("Traduzir com o Google"); esperar("pt:Resumo secreto 7"); foto("10-episodio-traduzido")
        assertEquals(0, tela.onAllNodesWithText("Traduzir com o Google").fetchSemanticsNodes().size)
    }

    @Test fun livroOriginal() {
        preencher()
        runBlocking {
            val casa = partes.livros.livros.first().first { it.titulo == "A Casa das Marés" }.id
            val dez = partes.filmes.filmes.first().first { it.titulo == "Órbita Dez" }.id
            val vale = partes.filmes.salvarFilme(Filme(titulo = "Vale do Sal", criadoEm = hoje))
            banco.originais().inserir(listOf(
                Original(filmeId = dez, wikidata = "Q1", titulo = "A Casa das Marés", tituloIngles = "The House of Tides", autores = "L. Amaral", livroId = casa),
                Original(filmeId = vale, wikidata = "Q2", titulo = "Sal da Terra", tituloIngles = "Salt", autores = "C. Prado", saga = "Os Vales"),
            ))
        }
        tela.setContent { App(partes) }
        esperar("Maré Alta"); rolarAte("Órbita Dez")
        tela.waitUntil(5000) { tela.onAllNodesWithContentDescription("Tem livro para ler antes").fetchSemanticsNodes().size == 2 }
        tela.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToIndex(5)
        foto("31-quero-ver-com-livro")
        tocar("Vale do Sal"); esperar("Leia antes de ver"); esperar("C. Prado · primeiro de Os Vales · fora dos seus livros"); foto("32-filme-livro-de-fora")
        tocarIcone("Adicionar Sal da Terra"); esperar("Sal da Terra C. Prado"); foto("33-busca-do-livro"); tocarIcone("Voltar")
        tocarIcone("Opções do livro Sal da Terra"); tocar("Não mostrar este livro"); esperar("Livro retirado")
        assertEquals(0, tela.onAllNodesWithText("Leia antes de ver").fetchSemanticsNodes().size)
        tocar("Desfazer"); esperar("Leia antes de ver"); tocarIcone("Voltar")
        esperar("Órbita Dez"); tocar("Órbita Dez"); esperar("L. Amaral · Lendo"); foto("34-filme-com-livro")
        tocar("A Casa das Marés"); esperar("Marcar lido"); rolarAte("Adaptações"); foto("35-livro-adaptacoes")
        rolarAte("Marcar lido"); tocar("Marcar lido"); esperar("A Casa das Marés: lido. O que achou?"); tocarIcone("Voltar")
        esperar("Livro original"); esperar("L. Amaral · Lido"); foto("36-filme-livro-lido")
    }

    @Test fun livros() {
        preencher()
        runBlocking { partes.preferencias.mudar { it.copy(tema = Tema.ESCURO, cor = CorDestaque.AZUL) } }
        tela.setContent { App(partes) }
        esperar("Maré Alta")
        tocarIcone("Livros"); esperar("A Casa das Marés"); foto("11-livros-inicio")
        tocar("Listas"); foto("12-listas")
        tocar("Marés"); foto("13-saga")
        tocarIcone("Voltar")
        tocar("Início"); tocar("A Casa das Marés"); esperar("Saga"); foto("14-livro")
        tocar("Marcar lido"); esperar("A Casa das Marés: lido. O que achou?")
        rolarAte("Livro 2 · 2 de 3 lidos")
        rolarAte("Anotações"); foto("15-livro-anotacoes")
        tocarIcone("Mais opções"); esperar("Mostrar em inglês"); foto("15-livro-menu"); tocar("Mostrar em inglês")
        esperar("Dados em inglês"); rolarAte("A house by the sea."); rolarAte("The House of Tides"); foto("15-livro-em-ingles")
        tocarIcone("Mais opções"); esperar("Mostrar em português"); tocar("Mostrar em português"); esperar("Dados em português")
        tocarIcone("Voltar")
        esperar("Números"); tocar("Números"); foto("16-livros-numeros")
    }

    // Nesta tela de teste maior, um campo de texto dentro de qualquer diálogo entra em laço de layout no Robolectric,
    // mesmo sem código do app. Na tela padrão dele, funciona.
    @Test
    @Config(qualifiers = "w320dp-h470dp-mdpi")
    fun anotarEmLivro() {
        runBlocking { partes.livros.salvar(Livro(titulo = "A Casa", criadoEm = hoje)) }
        tela.setContent { App(partes) }
        tela.waitUntil(5000) { tela.onAllNodesWithContentDescription("Livros").fetchSemanticsNodes().isNotEmpty() }
        tocarIcone("Livros"); esperar("A Casa")
        tela.onAllNodesWithText("A Casa").onLast().performClick()
        esperar("Começar a ler")
        rolarAte("Anotações"); tocarIcone("Nova anotação")
        tela.onNodeWithText("Texto").performTextInput("Gostei do final")
        tocar("Salvar"); esperar("Gostei do final")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.3f)
    fun tituloEmUmaLinha() {
        tela.setContent { App(partes) }
        esperar("Nada por aqui ainda"); foto("27-tela-estreita")
        val altura = tela.onAllNodesWithText("Filmes e séries").onFirst().fetchSemanticsNode().size.height / tela.density.density
        assertTrue("altura $altura", altura < 50)
    }

    @Test fun ajustesEBusca() {
        runBlocking { partes.preferencias.mudar { it.copy(tema = Tema.AMOLED, cor = CorDestaque.VERDE) } }
        tela.setContent { App(partes) }
        esperar("Nada por aqui ainda"); foto("21-vazio")
        tocarIcone("Ajustes"); foto("22-ajustes")
        tocar("Claro")
        // A gravação alterna entre a linha principal e a de disco, e leva mais tempo em máquinas lentas.
        tela.waitUntil(5000) { tela.waitForIdle(); runBlocking { partes.preferencias.ajustes.first() }.tema == Tema.CLARO }
        rolarAte("Arredondada"); tocar("Arredondada")
        tela.waitUntil(5000) { tela.waitForIdle(); runBlocking { partes.preferencias.ajustes.first() }.fonte == Fonte.ARREDONDADA }
        foto("22-ajustes-fonte")
        rolarAte("Chave do TheTVDB"); tela.onNodeWithText("Nenhuma").assertIsDisplayed()
        rolarAte("Salvar backup"); foto("23-ajustes-fim")
        tocarIcone("Voltar")
        tocar("Adicionar")
        tocar("Inglês"); foto("24-busca-idioma")
        tela.onNodeWithText("Filme ou série").performTextInput("duna")
        esperar("A busca falhou"); foto("24-busca-sem-internet")
        rolarAte("Adicionar série à mão"); tocar("Adicionar série à mão")
        tela.onNodeWithText("Episódios de cada temporada").performTextInput("10, 8")
        tela.onNodeWithText("2 temporadas, 18 episódios").assertIsDisplayed(); foto("25-nova-serie")
        tocar("Salvar"); esperar("Marcar T1 · E1"); foto("26-serie-manual")
        tela.onNodeWithContentDescription("Mais opções").assertIsDisplayed()
    }
}
