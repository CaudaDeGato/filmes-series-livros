package app.vereler.ui.filmes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Filme
import app.vereler.dados.StatusFilme
import app.vereler.dominio.IconeCalculado
import app.vereler.dominio.SerieCompleta
import app.vereler.dominio.StatusSerie
import app.vereler.dominio.codigo
import app.vereler.dominio.normalizar
import app.vereler.ui.Aviso
import app.vereler.ui.BotaoPartido
import app.vereler.ui.CampoBusca
import app.vereler.ui.Capa
import app.vereler.ui.Carregando
import app.vereler.ui.CartaoCapa
import app.vereler.ui.Comandos
import app.vereler.ui.DialogoData
import app.vereler.ui.Filtros
import app.vereler.ui.ItemMenu
import app.vereler.ui.Linha
import app.vereler.ui.LinhaBiblioteca
import app.vereler.ui.LocalComandos
import app.vereler.ui.Progresso
import app.vereler.ui.RotaBusca
import app.vereler.ui.RotaFilme
import app.vereler.ui.RotaSerie
import app.vereler.ui.TelaBiblioteca
import app.vereler.ui.TituloSecao
import app.vereler.ui.Vazio
import app.vereler.ui.comoIcone
import app.vereler.ui.grupo
import app.vereler.ui.lembrarOriginais
import app.vereler.ui.margemDaSecao
import app.vereler.ui.plural
import java.time.LocalDate

/** Marca e pergunta a reação logo em seguida. */
fun Comandos.marcarEpisodio(id: Long, rotulo: String, data: LocalDate? = LocalDate.now()) = fazer {
    val desfazer = filmes.marcarEpisodio(id, data)
    aviso = Aviso("$rotulo: visto. O que achou?", desfazer) { filmes.reagirEpisodio(id, it) }
}

fun Comandos.marcarFilme(filme: Filme, data: LocalDate? = LocalDate.now()) = fazer {
    val desfazer = filmes.marcarFilme(filme.id, data)
    aviso = Aviso("${filme.titulo}: assistido. O que achou?", desfazer) { filmes.reagirFilme(filme.id, it) }
}

/** Filme ou série em uma mesma lista. */
sealed interface Titulo {
    val nome: String
    val capa: String?
    val chave: String
    val rota: Any
    /** Ainda não começou, e por isso vale a pena ler o livro antes. */
    val porVer: Boolean

    data class DeFilme(val filme: Filme) : Titulo {
        override val nome get() = filme.titulo
        override val capa get() = filme.capa
        override val chave get() = "f${filme.id}"
        override val rota get() = RotaFilme(filme.id)
        override val porVer get() = filme.status == StatusFilme.QUERO
    }

    data class DeSerie(val serie: SerieCompleta) : Titulo {
        override val nome get() = serie.serie.titulo
        override val capa get() = serie.serie.capa
        override val chave get() = "s${serie.serie.id}"
        override val rota get() = RotaSerie(serie.serie.id)
        override val porVer get() = serie.status == StatusSerie.QUERO
    }
}

/** As chaves dos títulos baseados em um livro que ainda não foi lido. */
@Composable
private fun lembrarComLivro(): Set<String> =
    lembrarOriginais { true }.filter { it.paraLer }.mapTo(HashSet()) { o -> o.original.filmeId?.let { "f$it" } ?: "s${o.original.serieId}" }

@Composable
fun InicioFilmes() {
    val comandos = LocalComandos.current
    val filmes by comandos.filmes.filmes.collectAsStateWithLifecycle(null)
    val series by comandos.filmes.series.collectAsStateWithLifecycle(null)
    val comLivro = lembrarComLivro()
    val f = filmes ?: return Carregando()
    val s = series ?: return Carregando()

    val vendo = s.filter { it.status == StatusSerie.VENDO }.sortedByDescending { it.ultimoVisto }.map { Titulo.DeSerie(it) } +
        f.filter { it.status == StatusFilme.VENDO }.map { Titulo.DeFilme(it) }
    val queroVer = s.filter { it.status == StatusSerie.QUERO }.map { Titulo.DeSerie(it) } +
        f.filter { it.status == StatusFilme.QUERO }.map { Titulo.DeFilme(it) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = margemDaSecao) {
        if (vendo.isEmpty() && queroVer.isEmpty()) {
            item {
                if (f.isEmpty() && s.isEmpty()) {
                    Vazio("Nada por aqui ainda", "Adicione um filme ou uma série para começar.", botao = "Adicionar") { comandos.ir(RotaBusca(false)) }
                } else {
                    Vazio("Tudo em dia", "Novos episódios aparecem aqui quando estrearem.", botao = "Adicionar") { comandos.ir(RotaBusca(false)) }
                }
            }
        }
        vendo.firstOrNull()?.let { item("destaque") { Destaque(it) } }
        if (f.isNotEmpty() || s.isNotEmpty()) {
            item("biblioteca") { LinhaBiblioteca(false, plural(f.size + s.size, "título", "títulos"), Modifier.padding(top = 12.dp)) }
        }
        val seguintes = vendo.drop(1)
        if (seguintes.isNotEmpty()) {
            item("a seguir") { TituloSecao("A seguir", Modifier.padding(top = 12.dp)) }
            grupo(seguintes, { it.chave }) { i, t -> LinhaASeguir(i, seguintes.size, t) }
        }
        if (queroVer.isNotEmpty()) {
            item("quero ver") {
                TituloSecao("Quero ver", Modifier.padding(top = 12.dp))
                LazyRow {
                    items(queroVer, { it.chave }) { t ->
                        CartaoCapa(t.capa, t.nome, if (t is Titulo.DeSerie) "Série" else "Filme", { comandos.ir(t.rota) }, Modifier.width(128.dp), lerAntes = t.chave in comLivro)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Destaque(titulo: Titulo) {
    val comandos = LocalComandos.current
    var escolhendoData by remember { mutableStateOf(false) }
    val serie = (titulo as? Titulo.DeSerie)?.serie
    val filme = (titulo as? Titulo.DeFilme)?.filme
    val proximo = serie?.proximo?.episodio
    fun marcar(data: LocalDate?) {
        if (proximo != null) comandos.marcarEpisodio(proximo.id, proximo.codigo(), data) else if (filme != null) comandos.marcarFilme(filme, data)
    }
    Surface(shape = RoundedCornerShape(36.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.clickable { comandos.ir(titulo.rota) }.padding(16.dp)) {
            val fundo = serie?.serie?.fundo ?: filme?.fundo
            Box(Modifier.fillMaxWidth()) {
                Capa(
                    fundo ?: titulo.capa, titulo.nome, Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(26.dp),
                )
                val temporada = serie?.temporadas?.firstOrNull { it.numero == proximo?.temporada }
                if (temporada != null && temporada.disponiveis.size < 100) {
                    Surface(
                        Modifier.align(Alignment.BottomEnd).padding(8.dp).size(64.dp), MaterialShapes.Cookie12Sided.toShape(),
                        MaterialTheme.colorScheme.primary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${temporada.vistos}/${temporada.disponiveis.size}", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(titulo.nome, style = MaterialTheme.typography.headlineSmall)
            Text(
                when {
                    proximo != null -> "Temporada ${proximo.temporada} · Episódio ${proximo.numero}"
                    else -> "Filme"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (serie != null) Progresso(serie.progresso, Modifier.padding(top = 12.dp))
            BotaoPartido(
                "Marcar visto", Icons.Rounded.Check, { marcar(LocalDate.now()) },
                listOf(
                    ItemMenu("Marcar com outra data", Icons.Rounded.CalendarMonth) { escolhendoData = true },
                    ItemMenu("Ver detalhes", Icons.Rounded.Visibility) { comandos.ir(titulo.rota) },
                ),
                Modifier.padding(top = 14.dp),
            )
        }
    }
    if (escolhendoData) DialogoData({ escolhendoData = false }) { marcar(it) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LinhaASeguir(indice: Int, total: Int, titulo: Titulo) {
    val comandos = LocalComandos.current
    val proximo = (titulo as? Titulo.DeSerie)?.serie?.proximo?.episodio
    Linha(
        indice, total, titulo.nome, detalhe = proximo?.codigo() ?: "Filme", aoTocar = { comandos.ir(titulo.rota) },
        antes = { Capa(titulo.capa, "", Modifier.size(56.dp)) },
        depois = {
            FilledTonalIconButton(
                {
                    if (proximo != null) comandos.marcarEpisodio(proximo.id, "${titulo.nome} ${proximo.codigo()}")
                    else if (titulo is Titulo.DeFilme) comandos.marcarFilme(titulo.filme)
                },
                IconButtonDefaults.shapes(), Modifier.size(IconButtonDefaults.smallContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)),
            ) { Icon(Icons.Rounded.Check, "Marcar visto") }
        },
    )
}

private enum class Tipo(val rotulo: String) { FILMES("Filmes"), SERIES("Séries") }

@Composable
fun BibliotecaFilmes() {
    val comandos = LocalComandos.current
    val filmes by comandos.filmes.filmes.collectAsStateWithLifecycle(null)
    val series by comandos.filmes.series.collectAsStateWithLifecycle(null)
    val comLivro = lembrarComLivro()
    var texto by rememberSaveable { mutableStateOf("") }
    var tipo by rememberSaveable { mutableStateOf<Tipo?>(null) }
    // O status "em dia" só existe em séries; os demais têm o mesmo nome nos dois tipos.
    var status by rememberSaveable { mutableStateOf<StatusSerie?>(null) }
    val f = filmes ?: return Carregando()
    val s = series ?: return Carregando()

    val titulos = remember(f, s, texto, tipo, status) {
        val busca = normalizar(texto)
        (
            s.filter { tipo != Tipo.FILMES && (status == null || it.status == status) }.map { Titulo.DeSerie(it) } +
                f.filter { tipo != Tipo.SERIES && (status == null || it.status.name == status?.name) }.map { Titulo.DeFilme(it) }
            ).filter { busca in normalizar(it.nome) }.sortedBy { normalizar(it.nome) }
    }
    TelaBiblioteca(filtros = {
        CampoBusca(texto, "Procurar na biblioteca") { texto = it }
        Filtros(Tipo.entries.map { it to it.rotulo }, tipo) { tipo = it }
        Filtros(StatusSerie.entries.map { it to it.rotulo }, status) { status = it }
    }) {
        if (titulos.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (f.isEmpty() && s.isEmpty()) Vazio("Biblioteca vazia", "O que você adicionar fica guardado aqui.")
                else Vazio("Nenhum título", "Mude os filtros para ver outros.")
            }
        }
        items(titulos, { it.chave }) { t ->
            val (legenda, icone) = when (t) {
                is Titulo.DeFilme -> t.filme.status.rotulo to t.filme.reacao.comoIcone()
                is Titulo.DeSerie -> t.serie.status.rotulo to t.serie.icone
            }
            CartaoCapa(t.capa, t.nome, legenda, { comandos.ir(t.rota) }, Modifier.clip(RoundedCornerShape(24.dp)), icone, lerAntes = t.porVer && t.chave in comLivro)
        }
    }
}

/** Ícone calculado de uma série de filmes, a partir dos filmes dela. */
fun iconeDosFilmes(filmes: List<Filme>): IconeCalculado? = app.vereler.dominio.calcularIcone(filmes.mapNotNull { it.reacao })
