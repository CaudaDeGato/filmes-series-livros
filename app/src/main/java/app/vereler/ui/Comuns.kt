package app.vereler.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vereler.dados.Anotacao
import app.vereler.dados.Visto
import java.time.LocalDate

@Composable
fun CampoBusca(texto: String, dica: String, modifier: Modifier = Modifier, aoMudar: (String) -> Unit) {
    OutlinedTextField(
        texto, aoMudar, modifier.fillMaxWidth(), placeholder = { Text(dica, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (texto.isEmpty()) null else ({ IconButton({ aoMudar("") }) { Icon(Icons.Rounded.Close, "Limpar") } }),
        singleLine = true, shape = RoundedCornerShape(28.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedBorderColor = Color.Transparent,
        ),
    )
}

/** Fileira de filtros em que tocar no escolhido volta a mostrar tudo. */
@Composable
fun <T> Filtros(opcoes: List<Pair<T, String>>, escolhido: T?, modifier: Modifier = Modifier, aoEscolher: (T?) -> Unit) {
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(opcoes) { (valor, rotulo) ->
            FilterChip(valor == escolhido, { aoEscolher(valor.takeIf { it != escolhido }) }, { Text(rotulo) })
        }
    }
}

/** Anotações datadas; serve para livro, filme, série e episódio. */
@Composable
fun Anotacoes(itens: List<Anotacao>, nova: (LocalDate, String) -> Anotacao, aoSalvar: (Anotacao) -> Unit, aoExcluir: (Anotacao) -> Unit) {
    var editando by remember { mutableStateOf<Anotacao?>(null) }
    TituloSecao("Anotações") {
        IconButton({ editando = nova(LocalDate.now(), "") }) { Icon(Icons.Rounded.Add, "Nova anotação") }
    }
    itens.forEachIndexed { i, a ->
        Linha(i, itens.size, a.texto, detalhe = a.data.porExtenso(), aoTocar = { editando = a }, linhasDoTitulo = 40)
    }
    editando?.let { a ->
        DialogoCampos(
            if (a.id == 0L) "Nova anotação" else "Anotação de ${a.data.porExtenso()}",
            listOf(Campo("Texto", a.texto, longo = true, obrigatorio = true)), { editando = null },
            aoExcluir = if (a.id == 0L) null else ({ aoExcluir(a) }),
        ) { (texto) -> aoSalvar(a.copy(texto = texto)) }
    }
}

/** Datas em que o filme ou episódio foi assistido, com correção. */
@Composable
fun Historico(vistos: List<Visto>) {
    if (vistos.isEmpty()) return
    val comandos = LocalComandos.current
    var corrigindo by remember { mutableStateOf<Visto?>(null) }
    TituloSecao("Quando assisti")
    vistos.forEachIndexed { i, v ->
        Linha(
            i, vistos.size, v.data.ouSemData(), detalhe = if (i == 0) "Primeira vez" else "${i + 1}ª vez",
            aoTocar = { corrigindo = v },
            depois = { IconButton({ comandos.fazer { comandos.filmes.excluirVisto(v) } }) { Icon(Icons.Rounded.Close, "Remover esta data") } },
        )
    }
    corrigindo?.let { v ->
        DialogoData({ corrigindo = null }, v.data) { data -> comandos.fazer { comandos.filmes.salvarVisto(v.copy(data = data)) } }
    }
}

@Composable
fun Sinopse(texto: String) {
    if (texto.isBlank()) return
    var inteira by remember { mutableStateOf(false) }
    androidx.compose.material3.Surface(
        { inteira = !inteira }, Modifier.fillMaxWidth().padding(top = 8.dp), color = Color.Transparent, shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            texto, Modifier.padding(4.dp), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (inteira) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
        )
    }
}
