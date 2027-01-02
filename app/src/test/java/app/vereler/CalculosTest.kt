package app.vereler

import app.vereler.dados.Episodio
import app.vereler.dados.EpisodioVisto
import app.vereler.dados.Leitura
import app.vereler.dados.Livro
import app.vereler.dados.Reacao
import app.vereler.dados.Reacao.BAIXO
import app.vereler.dados.Reacao.CIMA
import app.vereler.dados.Reacao.CORACAO
import app.vereler.dados.Reacao.NEUTRO
import app.vereler.dados.Serie
import app.vereler.dados.SituacaoLeitura
import app.vereler.dados.Visto
import app.vereler.dominio.IconeCalculado
import app.vereler.dominio.IconeCalculado.Divergente
import app.vereler.dominio.SerieCompleta
import app.vereler.dominio.StatusSerie
import app.vereler.dominio.calcularIcone
import app.vereler.dominio.numerosFilmes
import app.vereler.dominio.numerosLivros
import app.vereler.trabalho.episodiosParaAvisar
import app.vereler.trabalho.textoDoAviso
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculosTest {
    private val hoje = LocalDate.of(2027, 1, 10)

    private fun icone(baixo: Int = 0, neutro: Int = 0, cima: Int = 0, coracao: Int = 0) =
        calcularIcone(List(baixo) { BAIXO } + List(neutro) { NEUTRO } + List(cima) { CIMA } + List(coracao) { CORACAO })

    private fun unico(r: Reacao) = IconeCalculado.Unico(r)

    @Test fun `icone calculado segue as regras na ordem`() {
        assertNull(icone())
        assertEquals(unico(CORACAO), icone(baixo = 1, coracao = 4)) // exatos 80% de coração
        assertEquals(unico(CIMA), icone(baixo = 2, cima = 7, coracao = 1)) // 80% positivas: média só delas, 3,1
        assertEquals(unico(CORACAO), icone(baixo = 2, cima = 4, coracao = 4)) // média das positivas 3,5 vira coração
        assertEquals(Divergente, icone(baixo = 1, neutro = 1, cima = 1)) // exato 1/3 de cada lado
        assertEquals(unico(CIMA), icone(baixo = 3, coracao = 7)) // 30% para baixo não diverge: média 3,1
        assertEquals(unico(BAIXO), icone(baixo = 3, neutro = 1))
        assertEquals(unico(CIMA), icone(neutro = 1, cima = 1)) // 2,5 arredonda para cima
    }

    private fun ep(t: Int, n: Int, dia: LocalDate?, vezes: Int = 0, naRodada: Int = vezes, avisado: Boolean = false) =
        EpisodioVisto(Episodio(id = t * 100L + n, serieId = 1, temporada = t, numero = n, titulo = "Segredo", exibicao = dia, avisado = avisado), vezes, naRodada)

    private fun serie(vararg e: EpisodioVisto, encerrada: Boolean = false, rodada: Int = 0, abandonada: Boolean = false, tmdb: Int? = 1) =
        SerieCompleta(Serie(id = 1, catalogoId = tmdb, titulo = "S", encerrada = encerrada, rodada = rodada, abandonada = abandonada, criadoEm = hoje), e.toList(), hoje)

    private val antes = hoje.minusDays(30)
    private val depois = hoje.plusDays(7)

    @Test fun `status da serie sai dos episodios`() {
        assertEquals(StatusSerie.QUERO, serie(ep(1, 1, antes)).status)
        assertEquals(StatusSerie.VENDO, serie(ep(1, 1, antes, 1), ep(1, 2, antes)).status)
        assertEquals(StatusSerie.EM_DIA, serie(ep(1, 1, antes, 1), ep(1, 2, depois)).status)
        assertEquals(StatusSerie.ASSISTIDO, serie(ep(1, 1, antes, 1), encerrada = true).status)
        assertEquals(StatusSerie.ABANDONADO, serie(ep(1, 1, antes, 1), abandonada = true).status)
        // Especiais não contam, e série criada à mão não precisa de datas.
        assertEquals(StatusSerie.EM_DIA, serie(ep(0, 1, antes), ep(1, 1, antes, 1)).status)
        assertEquals(StatusSerie.VENDO, serie(ep(1, 1, null, 1), ep(1, 2, null), tmdb = null).status)
    }

    @Test fun `proximo episodio e reassistida`() {
        val s = serie(ep(1, 1, antes), ep(1, 2, antes, 1), ep(1, 3, hoje), ep(1, 4, depois))
        assertEquals(3, s.proximo?.episodio?.numero)
        assertEquals(1, s.vistos)
        assertEquals(3, s.disponiveis.size)
        // Sem nada à frente, volta ao que ficou para trás.
        assertEquals(1, serie(ep(1, 1, antes), ep(1, 2, antes, 1)).proximo?.episodio?.numero)
        val revendo = serie(ep(1, 1, antes, 2, 1), ep(1, 2, antes, 1, 0), encerrada = true, rodada = 1)
        assertEquals(StatusSerie.VENDO, revendo.status)
        assertEquals(2, revendo.proximo?.episodio?.numero)
    }

    @Test fun `avisa so episodio recente de serie acompanhada`() {
        val acompanhada = serie(ep(1, 1, antes, 1), ep(1, 2, hoje), ep(1, 3, hoje.minusDays(5)), ep(1, 4, depois))
        val avisos = episodiosParaAvisar(acompanhada, hoje)
        assertEquals(listOf(2), avisos.map { it.episodio.numero })
        assertEquals("Episódio novo: T1 · E2", textoDoAviso(avisos, ocultarSpoilers = true))
        assertEquals("Episódio novo: T1 · E2, Segredo", textoDoAviso(avisos, ocultarSpoilers = false))
        assertEquals(0, episodiosParaAvisar(serie(ep(1, 1, hoje)), hoje).size)
        assertEquals(0, episodiosParaAvisar(serie(ep(1, 1, antes, 1), ep(1, 2, hoje, avisado = true)), hoje).size)
    }

    @Test fun `numeros por ano`() {
        val ep = EpisodioVisto(Episodio(id = 5, serieId = 1, temporada = 1, numero = 1, duracao = 50))
        val vistos = listOf(
            Visto(1, episodioId = 5, data = LocalDate.of(2026, 5, 1)),
            Visto(2, episodioId = 5, data = LocalDate.of(2027, 1, 3)),
            Visto(3, episodioId = 5, data = null),
        )
        val n = numerosFilmes(2027, vistos, emptyList(), listOf(Serie(id = 1, titulo = "S", criadoEm = hoje)), listOf(ep))
        assertEquals(50, n.minutos)
        assertEquals(1, n.reassistidos)
        assertEquals(50, n.porMes[0])
        assertEquals(150, numerosFilmes(null, vistos, emptyList(), emptyList(), listOf(ep)).minutos)

        val livros = listOf(Livro(id = 1, titulo = "L", autores = "A, B", paginas = 100, criadoEm = hoje))
        val leituras = listOf(
            Leitura(1, 1, fim = LocalDate.of(2026, 2, 2), situacao = SituacaoLeitura.CONCLUIDA),
            Leitura(2, 1, fim = LocalDate.of(2027, 1, 2), situacao = SituacaoLeitura.CONCLUIDA),
            Leitura(3, 1, inicio = hoje),
        )
        val l = numerosLivros(2027, leituras, livros)
        assertEquals(listOf(1, 100, 1), listOf(l.lidos, l.paginas, l.releituras))
        assertEquals(listOf("A" to 1, "B" to 1), l.autores)
    }
}
