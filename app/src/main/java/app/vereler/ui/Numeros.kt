@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.vereler.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Reacao
import app.vereler.dominio.NumerosFilmes
import app.vereler.dominio.NumerosLivros
import app.vereler.dominio.anosComLeituras
import app.vereler.dominio.anosComVistos
import app.vereler.dominio.numerosFilmes
import app.vereler.dominio.numerosLivros
import app.vereler.ui.filmes.duracaoPorExtenso
import java.time.Month
import java.time.format.TextStyle

@Composable
private fun coletarFilmes(ano: Int?): Pair<List<Int>, NumerosFilmes>? {
    val repositorio = LocalComandos.current.filmes
    val vistos by repositorio.vistos.collectAsStateWithLifecycle(null)
    val filmes by repositorio.filmes.collectAsStateWithLifecycle(null)
    val series by repositorio.series.collectAsStateWithLifecycle(null)
    val episodios by repositorio.episodios.collectAsStateWithLifecycle(null)
    val v = vistos ?: return null
    val f = filmes ?: return null
    val s = series ?: return null
    val e = episodios ?: return null
    return remember(ano, v, f, s, e) { anosComVistos(v) to numerosFilmes(ano, v, f, s.map { it.serie }, e) }
}

@Composable
private fun coletarLivros(ano: Int?): Pair<List<Int>, NumerosLivros>? {
    val repositorio = LocalComandos.current.livros
    val leituras by repositorio.leituras.collectAsStateWithLifecycle(null)
    val livros by repositorio.livros.collectAsStateWithLifecycle(null)
    val l = leituras ?: return null
    val b = livros ?: return null
    return remember(ano, l, b) { anosComLeituras(l) to numerosLivros(ano, l, b) }
}

@Composable
fun Numeros(livros: Boolean) {
    val comandos = LocalComandos.current
    var ano by rememberSaveable { mutableStateOf<Int?>(null) }
    val filmes = if (livros) null else coletarFilmes(ano) ?: return Carregando()
    val leituras = if (livros) coletarLivros(ano) ?: return Carregando() else null
    val anos = filmes?.first ?: leituras!!.first
    val vazio = (filmes?.second?.let { it.filmes + it.episodios } ?: leituras!!.second.lidos) == 0

    LazyColumn(Modifier.fillMaxSize(), contentPadding = margemDaSecao, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item("anos") { Filtros(anos.map { it to it.toString() }, ano) { ano = it } }
        if (vazio) {
            item { Vazio("Ainda sem números", if (livros) "Eles aparecem quando você terminar um livro." else "Eles aparecem quando você marcar algo como visto.") }
            return@LazyColumn
        }
        ano?.let { a -> item("retrospectiva") { Button({ comandos.ir(RotaRetrospectiva(a, livros)) }, Modifier.fillMaxWidth()) { Text("Ver retrospectiva de $a") } } }
        filmes?.second?.let { n ->
            item { Cartoes(listOf(duracaoPorExtenso(n.minutos) to "assistindo", par(n.filmes, "filme", "filmes"), par(n.episodios, "episódio", "episódios"), par(n.reassistidos, "reassistido", "reassistidos"))) }
            if (n.porMes.isNotEmpty()) item { Barras("Tempo por mês", n.porMes, ::duracaoPorExtenso) }
            ranking("Séries mais vistas", n.seriesMaisVistas.map { (s, q) -> s.titulo to q }, "episódio", "episódios")
            reacoes(n.reacoes)
        }
        leituras?.second?.let { n ->
            item { Cartoes(listOf(par(n.lidos, "livro lido", "livros lidos"), par(n.paginas, "página", "páginas"), par(n.releituras, "releitura", "releituras"), par(n.abandonados, "abandonado", "abandonados"))) }
            if (n.porMes.isNotEmpty()) item { Barras("Livros por mês", n.porMes) { plural(it, "livro", "livros") } }
            ranking("Autores mais lidos", n.autores, "livro", "livros")
            ranking("Formatos", n.formatos.toList().sortedByDescending { it.second }.map { (f, q) -> f.rotulo to q }, "leitura", "leituras")
            reacoes(n.reacoes)
        }
    }
}

private fun par(n: Int, um: String, varios: String) = n.toString() to if (n == 1) um else varios

@Composable
private fun Cartoes(itens: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itens.chunked(2).forEachIndexed { linha, par ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                par.forEachIndexed { coluna, (valor, rotulo) ->
                    val destaque = linha == 0 && coluna == 0
                    Surface(
                        Modifier.weight(1f), RoundedCornerShape(28.dp),
                        if (destaque) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text(valor, maxLines = 1, style = MaterialTheme.typography.headlineMedium)
                            Text(rotulo, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

/** Barras por mês em uma cor só. O valor do mês tocado aparece acima; de início, o do maior. */
@Composable
private fun Barras(titulo: String, valores: List<Int>, formatar: (Int) -> String) {
    val maior = valores.max()
    var mes by remember(valores) { mutableStateOf(valores.indexOf(maior)) }
    fun nome(i: Int, estilo: TextStyle) = Month.of(i + 1).getDisplayName(estilo, portugues).replaceFirstChar { it.uppercase() }
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(20.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleLarge)
            Text("${nome(mes, TextStyle.FULL)}: ${formatar(valores[mes])}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().height(160.dp).padding(top = 12.dp)) {
                valores.forEachIndexed { i, valor ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clickable { mes = i }
                            .clearAndSetSemantics { contentDescription = "${nome(i, TextStyle.FULL)}: ${formatar(valor)}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.BottomCenter) {
                            if (valor > 0) {
                                Box(
                                    Modifier.width(16.dp).fillMaxHeight(valor.toFloat() / maior).background(
                                        if (i == mes) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                        RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                                    ),
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        Text(nome(i, TextStyle.NARROW), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.ranking(titulo: String, itens: List<Pair<String, Int>>, um: String, varios: String) {
    if (itens.isEmpty()) return
    item(titulo) {
        TituloSecao(titulo)
        itens.forEachIndexed { i, (nome, n) -> Linha(i, itens.size, nome, detalhe = plural(n, um, varios)) }
    }
}

private fun LazyListScope.reacoes(contagem: Map<Reacao, Int>) {
    if (contagem.isEmpty()) return
    item("reacoes") {
        TituloSecao("Reações")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Reacao.entries.reversed().forEach { r ->
                Surface(Modifier.weight(1f), RoundedCornerShape(24.dp), MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(vertical = 16.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                        Icon(r.icone, r.rotulo, tint = MaterialTheme.colorScheme.secondary)
                        Text("${contagem[r] ?: 0}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ---- Retrospectiva ----

@Composable
fun TelaRetrospectiva(rota: RotaRetrospectiva) {
    val comandos = LocalComandos.current
    val filmes = if (rota.livros) null else coletarFilmes(rota.ano)?.second ?: return Carregando()
    val livros = if (rota.livros) coletarLivros(rota.ano)?.second ?: return Carregando() else null
    val meses = filmes?.porMes ?: livros!!.porMes
    val melhorMes = Month.of(meses.indexOf(meses.max()) + 1).getDisplayName(TextStyle.FULL, portugues)
    val cores = MaterialTheme.colorScheme

    TelaInterna("Seu ${rota.ano}") {
        bloco {
            if (filmes != null) Abertura(duracaoPorExtenso(filmes.minutos), "de filmes e séries")
            else Abertura("${livros!!.lidos}", if (livros.lidos == 1) "livro lido" else "livros lidos")
        }
        bloco {
            Quadro(cores.surfaceContainerHigh, "Seu mês mais cheio foi $melhorMes")
            if (filmes != null) {
                Quadro(
                    cores.primaryContainer,
                    "${plural(filmes.filmes, "filme", "filmes")} e ${plural(filmes.episodios, "episódio", "episódios")}",
                    if (filmes.reassistidos > 0) "${filmes.reassistidos} de novo" else null,
                )
                filmes.seriesMaisVistas.firstOrNull()?.let { (s, n) ->
                    Quadro(cores.surfaceContainerHigh, s.titulo, "A série do seu ano, com ${plural(n, "episódio", "episódios")}", s.capa)
                }
            } else if (livros != null) {
                if (livros.paginas > 0) Quadro(cores.primaryContainer, plural(livros.paginas, "página", "páginas"), if (livros.releituras > 0) plural(livros.releituras, "releitura", "releituras") else null)
                livros.autores.firstOrNull()?.let { (autor, n) -> Quadro(cores.surfaceContainerHigh, autor, "Quem você mais leu, com ${plural(n, "livro", "livros")}") }
            }
        }
        val amados = filmes?.filmesAmados?.map { Triple(it.titulo, it.capa, RotaFilme(it.id) as Any) }
            ?: livros!!.amados.map { Triple(it.titulo, it.capa, RotaLivro(it.id) as Any) }
        if (amados.isNotEmpty()) {
            bloco {
                TituloSecao(if (rota.livros) "Livros que você amou" else "Filmes que você amou", Modifier.padding(top = 12.dp))
                LazyRow { items(amados) { (titulo, capa, destino) -> CartaoCapa(capa, titulo, "", { comandos.ir(destino) }, Modifier.width(128.dp)) } }
            }
        }
    }
}

@Composable
private fun Abertura(valor: String, texto: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
        Surface(Modifier.size(300.dp), MaterialShapes.Cookie12Sided.toShape(), MaterialTheme.colorScheme.primary) {
            Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(valor, style = MaterialTheme.typography.displayMedium)
                Text(texto, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Quadro(cor: Color, titulo: String, detalhe: String? = null, capa: String? = null) {
    Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), RoundedCornerShape(32.dp), cor) {
        Row(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            if (capa != null) Capa(capa, "", Modifier.width(72.dp).height(108.dp))
            Column {
                Text(titulo, style = MaterialTheme.typography.headlineSmall)
                if (detalhe != null) Text(detalhe, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
