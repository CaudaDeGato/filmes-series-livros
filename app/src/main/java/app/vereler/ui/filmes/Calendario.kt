package app.vereler.ui.filmes

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Filme
import app.vereler.dados.StatusFilme
import app.vereler.dominio.SerieCompleta
import app.vereler.dominio.StatusSerie
import app.vereler.dominio.codigo
import app.vereler.ui.Capa
import app.vereler.ui.Carregando
import app.vereler.ui.Linha
import app.vereler.ui.LocalAjustes
import app.vereler.ui.LocalComandos
import app.vereler.ui.TituloSecao
import app.vereler.ui.Vazio
import app.vereler.ui.grupo
import app.vereler.ui.margemDaSecao
import app.vereler.ui.portugues
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class Estreia(val dia: LocalDate, val titulo: Titulo, val detalhe: String, val chave: String)

/** Estreias de hoje em diante: episódios das séries não abandonadas e filmes que ainda quero ver. */
fun estreias(series: List<SerieCompleta>, filmes: List<Filme>, hoje: LocalDate, ocultarSpoilers: Boolean): List<Estreia> {
    val episodios = series.filter { it.status != StatusSerie.ABANDONADO }.flatMap { s ->
        s.episodios.map { it.episodio }.filter { it.exibicao != null && it.exibicao >= hoje }.map { e ->
            val titulo = e.nome(s.serie.idioma)
            val nome = if (ocultarSpoilers || titulo.isBlank()) e.codigo() else "${e.codigo()} · $titulo"
            Estreia(e.exibicao!!, Titulo.DeSerie(s), nome, "e${e.id}")
        }
    }
    val cinema = filmes.filter { it.status == StatusFilme.QUERO && it.lancamento != null && it.lancamento >= hoje }
        .map { Estreia(it.lancamento!!, Titulo.DeFilme(it), "Filme", "f${it.id}") }
    return (episodios + cinema).sortedWith(compareBy({ it.dia }, { it.titulo.nome }, { it.chave }))
}

private val diaPorExtenso = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", portugues)
private val diaComAno = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", portugues)

fun nomeDoDia(dia: LocalDate, hoje: LocalDate): String = when {
    dia == hoje -> "Hoje"
    dia == hoje.plusDays(1) -> "Amanhã"
    dia.year != hoje.year && dia > hoje.plusMonths(2) -> dia.format(diaComAno)
    else -> dia.format(diaPorExtenso).replaceFirstChar { it.uppercase() }
}

@Composable
fun Calendario() {
    val comandos = LocalComandos.current
    val ocultar = LocalAjustes.current.ocultarSpoilers
    val filmes by comandos.filmes.filmes.collectAsStateWithLifecycle(null)
    val series by comandos.filmes.series.collectAsStateWithLifecycle(null)
    val f = filmes ?: return Carregando()
    val s = series ?: return Carregando()
    val hoje = LocalDate.now()
    val dias = remember(f, s, hoje, ocultar) { estreias(s, f, hoje, ocultar).groupBy { it.dia }.toList() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = margemDaSecao) {
        if (dias.isEmpty()) item { Vazio("Nenhuma estreia marcada", "As datas das séries e dos filmes da sua biblioteca aparecem aqui.") }
        dias.forEach { (dia, itens) ->
            item(dia.toString()) { TituloSecao(nomeDoDia(dia, hoje), Modifier.padding(top = 8.dp)) }
            grupo(itens, { it.chave }) { i, e ->
                Linha(
                    i, itens.size, e.titulo.nome, detalhe = e.detalhe, aoTocar = { comandos.ir(e.titulo.rota) },
                    antes = { Capa(e.titulo.capa, "", Modifier.width(44.dp).aspectRatio(2f / 3f), RoundedCornerShape(12.dp)) },
                )
            }
        }
    }
}
