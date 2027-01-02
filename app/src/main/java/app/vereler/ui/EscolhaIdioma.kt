package app.vereler.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vereler.dados.Filme
import app.vereler.dados.Idioma
import app.vereler.dados.Livro
import app.vereler.dados.Serie
import kotlinx.coroutines.launch

private val Idioma.emMinusculas get() = rotulo.lowercase()

/** Item de menu que passa os dados do título para o outro idioma. */
fun itemIdioma(atual: Idioma, aoMudar: () -> Unit) = ItemMenu("Mostrar em ${atual.outro.emMinusculas}", Icons.Rounded.Language, aoMudar)

/** Escolha do idioma na hora de adicionar. */
@Composable
fun EscolhaIdioma(idioma: Idioma, aoMudar: (Idioma) -> Unit) {
    Text("Mostrar os dados em", Modifier.padding(start = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
    Filtros(Idioma.entries.map { it to it.rotulo }, idioma, Modifier.padding(bottom = 12.dp)) { novo -> if (novo != null) aoMudar(novo) }
}

fun Comandos.mudarIdioma(filme: Filme) = mudarIdioma(filme.idioma.outro) { filmes.mudarIdiomaDoFilme(filme.id, it) }

fun Comandos.mudarIdioma(livro: Livro) = mudarIdioma(livro.idioma.outro) { livros.mudarIdioma(livro.id, it) }

fun Comandos.mudarIdioma(serie: Serie) = mudarIdioma(serie.idioma.outro) {
    filmes.mudarIdiomaDaSerie(serie.id, it)
    // Os nomes dos episódios em português chegam depois, sem atrasar a troca.
    if (it == Idioma.PORTUGUES) partes.escopo.launch { filmes.buscarPortuguesSeDevido(serie.id) }
    true
}

private fun Comandos.mudarIdioma(novo: Idioma, mudar: suspend (Idioma) -> Boolean) {
    aviso = Aviso("Procurando os dados em ${novo.emMinusculas}…")
    fazer { aviso = Aviso(if (mudar(novo)) "Dados em ${novo.emMinusculas}" else "Não há dados em ${novo.emMinusculas} deste título") }
}
