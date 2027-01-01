@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.vereler.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.vereler.ui.filmes.BibliotecaFilmes
import app.vereler.ui.filmes.Calendario
import app.vereler.ui.filmes.InicioFilmes
import app.vereler.ui.livros.BibliotecaLivros
import app.vereler.ui.livros.InicioLivros
import app.vereler.ui.livros.Listas

enum class Secao(val rotulo: String, val icone: ImageVector, val livros: Boolean) {
    INICIO_FILMES("Início", Icons.Rounded.Home, false),
    BIBLIOTECA_FILMES("Biblioteca", Icons.Rounded.GridView, false),
    CALENDARIO("Calendário", Icons.Rounded.CalendarMonth, false),
    NUMEROS_FILMES("Números", Icons.Rounded.BarChart, false),
    INICIO_LIVROS("Início", Icons.Rounded.Home, true),
    BIBLIOTECA_LIVROS("Biblioteca", Icons.Rounded.GridView, true),
    LISTAS("Listas", Icons.AutoMirrored.Rounded.List, true),
    NUMEROS_LIVROS("Números", Icons.Rounded.BarChart, true),
}

@Composable
fun TelaPrincipal() {
    val comandos = LocalComandos.current
    // Cada parte lembra a própria seção.
    var livros by rememberSaveable { mutableStateOf(false) }
    var secaoFilmes by rememberSaveable { mutableStateOf(Secao.INICIO_FILMES) }
    var secaoLivros by rememberSaveable { mutableStateOf(Secao.INICIO_LIVROS) }
    val secao = if (livros) secaoLivros else secaoFilmes
    fun abrir(nova: Secao) { if (nova.livros) secaoLivros = nova else secaoFilmes = nova }
    val guardado = rememberSaveableStateHolder()

    Scaffold(
        topBar = {
            val titulo = when (secao) {
                Secao.INICIO_FILMES -> "Filmes\ne séries"
                Secao.INICIO_LIVROS -> "Livros"
                else -> secao.rotulo
            }
            Cabecalho(titulo, livros) { livros = it }
        },
        bottomBar = {
            ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Secao.entries.filter { it.livros == livros }.forEach {
                    ShortNavigationBarItem(it == secao, { abrir(it) }, { Icon(it.icone, null) }, { Text(it.rotulo) })
                }
            }
        },
        floatingActionButton = {
            if (secao !in listOf(Secao.NUMEROS_FILMES, Secao.NUMEROS_LIVROS, Secao.LISTAS)) {
                MediumFloatingActionButton(
                    { comandos.ir(RotaBusca(livros)) }, containerColor = MaterialTheme.colorScheme.primary,
                ) { Icon(Icons.Rounded.Add, if (livros) "Adicionar livro" else "Adicionar filme ou série", Modifier.size(28.dp)) }
            }
        },
    ) { margens ->
        Box(Modifier.fillMaxSize().padding(margens)) {
            guardado.SaveableStateProvider(secao.name) {
                when (secao) {
                    Secao.INICIO_FILMES -> InicioFilmes()
                    Secao.BIBLIOTECA_FILMES -> BibliotecaFilmes()
                    Secao.CALENDARIO -> Calendario()
                    Secao.NUMEROS_FILMES -> Numeros(livros = false)
                    Secao.INICIO_LIVROS -> InicioLivros()
                    Secao.BIBLIOTECA_LIVROS -> BibliotecaLivros()
                    Secao.LISTAS -> Listas()
                    Secao.NUMEROS_LIVROS -> Numeros(livros = true)
                }
            }
        }
    }
}

/** Margem do conteúdo das seções; o fim sobra para o botão de adicionar não cobrir a última linha. */
val margemDaSecao = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp)

/** Nome da tela, ajustes e os dois botões que trocam de parte. */
@Composable
private fun Cabecalho(titulo: String, livros: Boolean, aoTrocar: (Boolean) -> Unit) {
    val comandos = LocalComandos.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        Text(titulo, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        val neutro = MaterialTheme.colorScheme.surfaceContainerHighest
        FilledTonalIconButton(
            { comandos.ir(RotaAjustes) }, Modifier.size(52.dp), shape = MaterialShapes.Cookie9Sided.toShape(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = neutro),
        ) { Icon(Icons.Rounded.Settings, "Ajustes") }
        Spacer(Modifier.width(2.dp))
        listOf(
            Triple(false, Icons.Rounded.Movie, "Filmes e séries"),
            Triple(true, Icons.AutoMirrored.Rounded.MenuBook, "Livros"),
        ).forEach { (parte, icone, descricao) ->
            FilledIconToggleButton(
                checked = livros == parte, onCheckedChange = { aoTrocar(parte) },
                shapes = IconButtonDefaults.toggleableShapes(
                    shape = IconButtonDefaults.mediumSquareShape, checkedShape = IconButtonDefaults.mediumRoundShape,
                ),
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.filledIconToggleButtonColors(
                    containerColor = neutro, contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) { Icon(icone, descricao) }
        }
    }
}
