package app.vereler.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Idioma
import app.vereler.dados.Original
import app.vereler.dados.OriginalCompleto
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun lembrarOriginais(filtro: (Original) -> Boolean): List<OriginalCompleto> {
    val originais by LocalComandos.current.partes.originais.originais.collectAsStateWithLifecycle(emptyList())
    return originais.filter { filtro(it.original) }
}

private fun Comandos.procurarLivro(o: Original) =
    ir(RotaBusca(livros = true, texto = "${o.titulo} ${o.autores.substringBefore(",")}".trim(), originalId = o.id))

/** Depois de adicionar um filme ou uma série, sugere o livro em que se baseia. A tela não espera por isso. */
fun Comandos.sugerirOriginal(destino: Any) = partes.escopo.launch {
    val achados = try {
        when (destino) {
            is RotaFilme -> partes.originais.procurarDoFilme(destino.id)
            is RotaSerie -> partes.originais.procurarDaSerie(destino.id)
            else -> return@launch
        }
    } catch (_: IOException) {
        return@launch // fica para a próxima abertura do app ou para a rotina diária
    }
    val pendentes = achados.filter { it.paraLer }
    // Não toma o lugar de uma pergunta que ainda está na tela.
    if (pendentes.isNotEmpty()) {
        snapshotFlow { aviso }.first { it?.reagir == null }
        avisarOriginal(pendentes)
    }
}

private fun Comandos.avisarOriginal(pendentes: List<OriginalCompleto>) {
    val (o, livro) = pendentes.firstOrNull { it.livro == null } ?: pendentes.first()
    val autor = if (o.autores.isEmpty()) "" else ", de ${o.autores}"
    aviso = if (livro == null) {
        Aviso("Baseado no livro “${o.titulo}”$autor. Adicionar aos livros?", acao = ItemMenu("Adicionar") { procurarLivro(o) })
    } else {
        Aviso("Baseado no livro “${livro.titulo}”, que você ainda não leu.", acao = ItemMenu("Ver livro") { ir(RotaLivro(livro.id)) })
    }
}

fun Comandos.itemOriginal(procurar: suspend () -> List<OriginalCompleto>) = ItemMenu("Procurar livro original", Icons.AutoMirrored.Rounded.MenuBook) {
    fazer { aviso = Aviso(if (procurar().isEmpty()) "Nenhum livro original encontrado" else "Livro original encontrado") }
}

/** Os livros em que o título se baseia, com o caminho para adicionar ou abrir cada um. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LivrosOriginais(originais: List<OriginalCompleto>, idioma: Idioma, porVer: Boolean) {
    if (originais.isEmpty()) return
    val comandos = LocalComandos.current
    TituloSecao(if (porVer && originais.any { it.paraLer }) "Leia antes de ver" else if (originais.size == 1) "Livro original" else "Livros originais")
    originais.forEachIndexed { i, completo ->
        val (o, livro) = completo
        val titulo = livro?.titulo ?: o.nome(idioma)
        Linha(
            i, originais.size, titulo,
            detalhe = listOf(
                o.autores, if (o.saga.isEmpty()) "" else "primeiro de ${o.saga}",
                livro?.status?.rotulo ?: "fora dos seus livros",
            ).filter { it.isNotEmpty() }.joinToString(" · "),
            aoTocar = { if (livro != null) comandos.ir(RotaLivro(livro.id)) else comandos.procurarLivro(o) },
            destaque = porVer && completo.paraLer,
            antes = {
                if (livro != null) Capa(livro.capa, titulo, Modifier.width(48.dp).aspectRatio(2f / 3f), RoundedCornerShape(12.dp))
                else Icon(Icons.AutoMirrored.Rounded.MenuBook, null)
            },
            depois = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (livro == null) {
                        FilledTonalIconButton({ comandos.procurarLivro(o) }, IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Add, "Adicionar $titulo") }
                    }
                    BotaoMenu(
                        listOf(
                            ItemMenu("Escolher outro livro", Icons.Rounded.Search) { comandos.procurarLivro(o) },
                            ItemMenu("Não mostrar este livro", Icons.Rounded.Block) {
                                comandos.fazer { comandos.aviso = Aviso("Livro retirado", comandos.partes.originais.dispensar(o)) }
                            },
                        ),
                        descricao = "Opções do livro $titulo",
                    )
                }
            },
        )
    }
}

/** Os filmes e as séries registrados que se baseiam no livro. */
@Composable
fun Adaptacoes(livroId: Long) {
    val originais = lembrarOriginais { it.livroId == livroId }
    if (originais.isEmpty()) return
    val comandos = LocalComandos.current
    val filmes by comandos.filmes.filmes.collectAsStateWithLifecycle(emptyList())
    val series by comandos.filmes.series.collectAsStateWithLifecycle(emptyList())
    val titulos = filmes.filter { f -> originais.any { it.original.filmeId == f.id } }.map { Triple(it.titulo, "Filme · ${it.status.rotulo}", RotaFilme(it.id)) } +
        series.filter { s -> originais.any { it.original.serieId == s.serie.id } }.map { Triple(it.serie.titulo, "Série · ${it.status.rotulo}", RotaSerie(it.serie.id)) }
    if (titulos.isNotEmpty()) TituloSecao("Adaptações")
    titulos.forEachIndexed { i, (nome, detalhe, rota) ->
        Linha(i, titulos.size, nome, detalhe = detalhe, aoTocar = { comandos.ir(rota) }, depois = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) })
    }
}
