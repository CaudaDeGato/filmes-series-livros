package app.vereler.ui.livros

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Livro
import app.vereler.dados.StatusLivro
import app.vereler.dominio.SagaCompleta
import app.vereler.dominio.lidosNoAno
import app.vereler.dominio.normalizar
import app.vereler.ui.Aviso
import app.vereler.ui.BotaoPartido
import app.vereler.ui.BotaoTexto
import app.vereler.ui.Campo
import app.vereler.ui.CampoBusca
import app.vereler.ui.Capa
import app.vereler.ui.Carregando
import app.vereler.ui.CartaoCapa
import app.vereler.ui.Comandos
import app.vereler.ui.DialogoCampos
import app.vereler.ui.DialogoData
import app.vereler.ui.Filtros
import app.vereler.ui.ItemMenu
import app.vereler.ui.Linha
import app.vereler.ui.LocalComandos
import app.vereler.ui.Progresso
import app.vereler.ui.RotaBusca
import app.vereler.ui.RotaLivro
import app.vereler.ui.TituloSecao
import app.vereler.ui.Vazio
import app.vereler.ui.comoIcone
import app.vereler.ui.grupo
import app.vereler.ui.margemDaSecao
import app.vereler.ui.porExtenso
import java.time.LocalDate

/** Muda o status; ao terminar um livro, pergunta a reação. */
fun Comandos.mudarStatus(livro: Livro, status: StatusLivro, data: LocalDate? = LocalDate.now()) = fazer {
    val desfazer = livros.mudarStatus(livro.id, status, data)
    aviso = if (status == StatusLivro.LIDO) {
        Aviso("${livro.titulo}: lido. O que achou?", desfazer) { livros.reagir(livro.id, it) }
    } else {
        Aviso("${livro.titulo}: ${status.rotulo.lowercase()}", desfazer)
    }
}

@Composable
fun InicioLivros() {
    val comandos = LocalComandos.current
    val livros by comandos.livros.livros.collectAsStateWithLifecycle(null)
    val leituras by comandos.livros.leituras.collectAsStateWithLifecycle(emptyList())
    val sagas by comandos.livros.sagas.collectAsStateWithLifecycle(emptyList())
    val metas by comandos.livros.metas.collectAsStateWithLifecycle(emptyList())
    val emprestimos by comandos.livros.emprestimos.collectAsStateWithLifecycle(emptyList())
    val todos = livros ?: return Carregando()

    val inicioDaLeitura = leituras.groupBy { it.livroId }.mapValues { (_, l) -> l.maxOf { it.id } }
    val lendo = todos.filter { it.status == StatusLivro.LENDO }.sortedByDescending { inicioDaLeitura[it.id] ?: 0 }
    val queroLer = todos.filter { it.status == StatusLivro.QUERO }
    val pendentes = emprestimos.filter { it.devolvidoEm == null }
    fun sagaDe(livro: Livro) = sagas.firstOrNull { s -> s.volumes.any { it.livro?.id == livro.id } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = margemDaSecao) {
        if (todos.isEmpty()) {
            item { Vazio("Nada por aqui ainda", "Adicione um livro para começar.", botao = "Adicionar") { comandos.ir(RotaBusca(true)) } }
        }
        lendo.firstOrNull()?.let { item("destaque") { Destaque(it, sagaDe(it)) } }
        val outros = lendo.drop(1)
        if (outros.isNotEmpty()) {
            item("lendo") { TituloSecao("Lendo também", Modifier.padding(top = 12.dp)) }
            grupo(outros, { "l${it.id}" }) { i, l -> LinhaLendo(i, outros.size, l) }
        }
        item("meta") { MetaDoAno(metas.firstOrNull { it.ano == LocalDate.now().year }?.livros, lidosNoAno(leituras, LocalDate.now().year)) }
        if (queroLer.isNotEmpty()) {
            item("quero ler") {
                TituloSecao("Quero ler", Modifier.padding(top = 12.dp))
                LazyRow {
                    items(queroLer, { it.id }) { CartaoCapa(it.capa, it.titulo, it.autores, { comandos.ir(RotaLivro(it.id)) }, Modifier.width(128.dp)) }
                }
            }
        }
        if (pendentes.isNotEmpty()) {
            item("emprestimos") { TituloSecao("Empréstimos", Modifier.padding(top = 12.dp)) }
            grupo(pendentes, { "e${it.id}" }) { i, e ->
                Linha(
                    i, pendentes.size, todos.firstOrNull { it.id == e.livroId }?.titulo.orEmpty(),
                    detalhe = "${if (e.emprestei) "Com" else "De"} ${e.pessoa}, desde ${e.data.porExtenso()}",
                    aoTocar = { comandos.ir(RotaLivro(e.livroId)) },
                    depois = { BotaoTexto({ comandos.fazer { comandos.livros.salvar(e.copy(devolvidoEm = LocalDate.now())) } }) { Text("Devolvido") } },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Destaque(livro: Livro, saga: SagaCompleta?) {
    val comandos = LocalComandos.current
    var escolhendoData by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(36.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.clickable { comandos.ir(RotaLivro(livro.id)) }.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Capa(livro.capa, livro.titulo, Modifier.width(124.dp).aspectRatio(2f / 3f), RoundedCornerShape(24.dp))
                Column(Modifier.weight(1f).padding(top = 8.dp)) {
                    Text("Lendo agora", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    Text(livro.titulo, Modifier.padding(vertical = 4.dp), maxLines = 4, style = MaterialTheme.typography.headlineSmall)
                    Text(livro.autores, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    if (saga != null) {
                        Surface(
                            Modifier.align(Alignment.End).padding(top = 8.dp).size(60.dp), MaterialShapes.Cookie12Sided.toShape(),
                            MaterialTheme.colorScheme.primary,
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text("${saga.lidos}/${saga.volumes.size}", fontWeight = FontWeight.ExtraBold) }
                        }
                    }
                }
            }
            BotaoPartido(
                "Marcar lido", Icons.Rounded.Check, { comandos.mudarStatus(livro, StatusLivro.LIDO) },
                listOf(
                    ItemMenu("Marcar com outra data", Icons.Rounded.CalendarMonth) { escolhendoData = true },
                    ItemMenu("Abandonar", Icons.Rounded.Block) { comandos.mudarStatus(livro, StatusLivro.ABANDONADO) },
                    ItemMenu("Ver detalhes", Icons.Rounded.Visibility) { comandos.ir(RotaLivro(livro.id)) },
                ),
                Modifier.padding(top = 14.dp),
            )
        }
    }
    if (escolhendoData) DialogoData({ escolhendoData = false }) { comandos.mudarStatus(livro, StatusLivro.LIDO, it) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinhaLendo(indice: Int, total: Int, livro: Livro) {
    val comandos = LocalComandos.current
    Linha(
        indice, total, livro.titulo, detalhe = livro.autores, aoTocar = { comandos.ir(RotaLivro(livro.id)) },
        antes = { Capa(livro.capa, "", Modifier.width(44.dp).aspectRatio(2f / 3f), RoundedCornerShape(12.dp)) },
        depois = {
            FilledTonalIconButton({ comandos.mudarStatus(livro, StatusLivro.LIDO) }, IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Check, "Marcar lido")
            }
        },
    )
}

@Composable
private fun MetaDoAno(meta: Int?, lidos: Int) {
    val comandos = LocalComandos.current
    val ano = LocalDate.now().year
    var editando by remember { mutableStateOf(false) }
    TituloSecao("Meta de $ano", Modifier.padding(top = 12.dp)) {
        BotaoTexto({ editando = true }) { Text(if (meta == null) "Definir" else "$lidos de $meta") }
    }
    if (meta != null) Progresso(lidos.toFloat() / meta, Modifier.padding(horizontal = 4.dp))
    else Text("Escolha quantos livros quer ler este ano.", Modifier.padding(start = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    if (editando) {
        DialogoCampos(
            "Meta de $ano", listOf(Campo("Quantidade de livros", meta?.toString().orEmpty(), numero = true)), { editando = false },
            aoExcluir = if (meta == null) null else ({ comandos.fazer { comandos.livros.definirMeta(ano, 0) } }),
        ) { (n) -> comandos.fazer { comandos.livros.definirMeta(ano, n.toIntOrNull() ?: 0) } }
    }
}

@Composable
fun BibliotecaLivros() {
    val comandos = LocalComandos.current
    val livros by comandos.livros.livros.collectAsStateWithLifecycle(null)
    var texto by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf<StatusLivro?>(null) }
    var estante by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val todos = livros ?: return Carregando()
    val mostrados = remember(todos, texto, status, estante) {
        val busca = normalizar(texto)
        todos.filter { (status == null || it.status == status) && (estante != true || it.naEstante) }
            .filter { busca in normalizar("${it.titulo} ${it.autores}") }.sortedBy { normalizar(it.titulo) }
    }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), contentPadding = margemDaSecao) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CampoBusca(texto, "Procurar título ou autor") { texto = it }
                Filtros(StatusLivro.entries.map { it to it.rotulo }, status) { status = it }
                Filtros(listOf(true to "Na minha estante"), estante) { estante = it }
            }
        }
        if (mostrados.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (todos.isEmpty()) Vazio("Biblioteca vazia", "O que você adicionar fica guardado aqui.")
                else Vazio("Nenhum livro", "Mude os filtros para ver outros.")
            }
        }
        items(mostrados, { it.id }) { CartaoCapa(it.capa, it.titulo, it.status.rotulo, { comandos.ir(RotaLivro(it.id)) }, icone = it.reacao.comoIcone()) }
    }
}
