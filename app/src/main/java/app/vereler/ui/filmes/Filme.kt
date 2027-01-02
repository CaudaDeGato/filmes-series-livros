package app.vereler.ui.filmes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Anotacao
import app.vereler.dados.Filme
import app.vereler.dados.StatusFilme
import app.vereler.ui.Anotacoes
import app.vereler.ui.Aviso
import app.vereler.ui.BotaoPartido
import app.vereler.ui.BotoesReacao
import app.vereler.ui.Capa
import app.vereler.ui.Confirmar
import app.vereler.ui.DialogoData
import app.vereler.ui.EscolherCapa
import app.vereler.ui.Filtros
import app.vereler.ui.Historico
import app.vereler.ui.IconeReacao
import app.vereler.ui.ItemMenu
import app.vereler.ui.Linha
import app.vereler.ui.LivrosOriginais
import app.vereler.ui.LocalComandos
import app.vereler.ui.Progresso
import app.vereler.ui.RotaColecao
import app.vereler.ui.RotaEditarFilme
import app.vereler.ui.RotaFilme
import app.vereler.ui.RotaSerie
import app.vereler.ui.Sinopse
import app.vereler.ui.TelaInterna
import app.vereler.ui.itemOriginal
import app.vereler.ui.lembrarOriginais
import app.vereler.ui.TemaDaCapa
import app.vereler.ui.TituloSecao
import app.vereler.ui.bloco
import app.vereler.ui.comoIcone
import app.vereler.ui.grupo
import app.vereler.ui.itemIdioma
import app.vereler.ui.mudarIdioma
import app.vereler.ui.plural
import app.vereler.ui.porExtenso
import java.time.LocalDate
import kotlinx.coroutines.flow.first

/** "2h 05min", "45min" ou "3h". */
fun duracaoPorExtenso(minutos: Int): String {
    val h = minutos / 60
    val m = minutos % 60
    return when {
        h == 0 -> "${m}min"
        m == 0 -> "${h}h"
        else -> "${h}h ${"%02d".format(m)}min"
    }
}

@Composable
fun TelaFilme(id: Long) {
    val comandos = LocalComandos.current
    val filme by remember(id) { comandos.filmes.filme(id) }.collectAsStateWithLifecycle(null)
    val vistos by remember(id) { comandos.filmes.vistosDoFilme(id) }.collectAsStateWithLifecycle(emptyList())
    val notas by remember(id) { comandos.filmes.anotacoesDoFilme(id) }.collectAsStateWithLifecycle(emptyList())
    val colecoes by comandos.filmes.colecoes.collectAsStateWithLifecycle(emptyList())
    val f = filme ?: return
    val colecao = colecoes.firstOrNull { it.id == f.colecaoId }
    var escolhendoData by remember { mutableStateOf(false) }
    val originais = lembrarOriginais { it.filmeId == id }
    var excluindo by remember { mutableStateOf(false) }

    TemaDaCapa(f.cor) {
        TelaInterna(
            menu = listOfNotNull(
                // O filme criado à mão não tem de onde tirar os textos.
                if (f.catalogoId != null) itemIdioma(f.idioma) { comandos.mudarIdioma(f) } else null,
                if (f.catalogoId != null && originais.isEmpty()) comandos.itemOriginal { comandos.partes.originais.procurarDoFilme(id, aMao = true) } else null,
                ItemMenu("Editar", Icons.Rounded.Edit) { comandos.ir(RotaEditarFilme(id)) },
                ItemMenu("Excluir", Icons.Rounded.Delete) { excluindo = true },
            ),
        ) {
            bloco {
                if (f.fundo != null) {
                    Capa(f.fundo, f.titulo, Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(32.dp))
                } else {
                    Capa(f.capa, f.titulo, Modifier.width(180.dp).aspectRatio(2f / 3f).align(Alignment.CenterHorizontally), RoundedCornerShape(28.dp))
                }
                Text(f.titulo, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineMedium)
                Text(
                    listOfNotNull(f.lancamento?.porExtenso(), f.duracao?.let(::duracaoPorExtenso)).joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LivrosOriginais(originais, f.idioma, f.status == StatusFilme.QUERO)
                BotaoPartido(
                    if (vistos.isEmpty()) "Marcar assistido" else "Assisti de novo", Icons.Rounded.Check, { comandos.marcarFilme(f) },
                    listOf(ItemMenu("Marcar com outra data", Icons.Rounded.CalendarMonth) { escolhendoData = true }),
                    Modifier.padding(vertical = 14.dp),
                )
                // Tocar no status atual não muda nada: o filme sempre tem um.
                Filtros(StatusFilme.entries.map { it to it.rotulo }, f.status) { novo ->
                    if (novo != null) comandos.fazer { comandos.filmes.mudarStatus(id, novo) }
                }
                TituloSecao("O que achei")
                BotoesReacao(f.reacao, { comandos.fazer { comandos.filmes.reagirFilme(id, it) } })
                Sinopse(f.resumo)
            }
            if (colecao != null) {
                bloco {
                    TituloSecao("Série de filmes")
                    Linha(
                        0, 1, colecao.nome, aoTocar = { comandos.ir(RotaColecao(colecao.id)) },
                        depois = { androidx.compose.material3.Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) },
                    )
                }
            }
            bloco { Historico(vistos) }
            bloco {
                Anotacoes(
                    notas, { data, texto -> Anotacao(filmeId = id, data = data, texto = texto) },
                    { comandos.fazer { comandos.filmes.salvar(it) } }, { comandos.fazer { comandos.filmes.excluir(it) } },
                )
            }
        }
        if (escolhendoData) DialogoData({ escolhendoData = false }) { comandos.marcarFilme(f, it) }
        if (excluindo) {
            Confirmar("Excluir este filme?", "As datas e anotações dele também serão apagadas.", "Excluir", { excluindo = false }) {
                comandos.voltar()
                comandos.fazer { comandos.filmes.excluirFilme(f) }
            }
        }
    }
}

@Composable
fun TelaColecao(id: Long) {
    val comandos = LocalComandos.current
    val filmes by comandos.filmes.filmes.collectAsStateWithLifecycle(emptyList())
    val colecoes by comandos.filmes.colecoes.collectAsStateWithLifecycle(emptyList())
    val colecao = colecoes.firstOrNull { it.id == id } ?: return
    val daColecao = filmes.filter { it.colecaoId == id }.sortedWith(compareBy(nullsLast()) { it.lancamento })
    val assistidos = daColecao.count { it.status == StatusFilme.ASSISTIDO }
    val paraLer = lembrarOriginais { it.filmeId != null }.filter { it.paraLer }.mapTo(HashSet()) { it.original.filmeId }
    var completando by remember { mutableStateOf(false) }

    TemaDaCapa(daColecao.firstOrNull { it.cor != null }?.cor) {
        TelaInterna(colecao.nome) {
            bloco {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$assistidos de ${plural(daColecao.size, "filme assistido", "filmes assistidos")}", Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    iconeDosFilmes(daColecao)?.let { IconeReacao(it, Modifier.size(32.dp)) }
                }
                Progresso(if (daColecao.isEmpty()) 0f else assistidos.toFloat() / daColecao.size, Modifier.padding(vertical = 12.dp))
            }
            grupo(daColecao, { it.id }) { i, f ->
                Linha(
                    i, daColecao.size, f.titulo, Modifier.padding(horizontal = 16.dp),
                    detalhe = listOfNotNull(f.lancamento?.year?.toString(), f.status.rotulo, "leia o livro antes".takeIf { f.status == StatusFilme.QUERO && f.id in paraLer }).joinToString(" · "),
                    aoTocar = { comandos.ir(RotaFilme(f.id)) },
                    antes = { Capa(f.capa, "", Modifier.width(48.dp).aspectRatio(2f / 3f), RoundedCornerShape(12.dp)) },
                    depois = f.reacao.comoIcone()?.let { { IconeReacao(it) } },
                )
            }
            bloco {
                OutlinedButton(
                    {
                        completando = true
                        comandos.fazer {
                            try {
                                val novos = comandos.filmes.completarColecao(colecao)
                                comandos.aviso = Aviso(if (novos == 0) "A série já está completa" else plural(novos, "filme adicionado", "filmes adicionados"))
                                comandos.partes.originais.procurarPendentes()
                            } finally {
                                completando = false
                            }
                        }
                    },
                    Modifier.fillMaxWidth().padding(top = 16.dp), enabled = !completando,
                ) { Text(if (completando) "Adicionando…" else "Adicionar os outros filmes") }
            }
        }
    }
}

@Composable
fun TelaEditarFilme(rota: RotaEditarFilme) {
    val comandos = LocalComandos.current
    var filme by remember { mutableStateOf<Filme?>(null) }
    LaunchedEffect(rota.id) {
        filme = if (rota.id == 0L) Filme(titulo = rota.titulo, criadoEm = LocalDate.now()) else comandos.filmes.filme(rota.id).first()
    }
    val f = filme ?: return
    var titulo by rememberSaveable { mutableStateOf(f.titulo) }
    var sinopse by rememberSaveable { mutableStateOf(f.sinopse) }
    var duracao by rememberSaveable { mutableStateOf(f.duracao?.toString().orEmpty()) }
    var lancamento by rememberSaveable { mutableStateOf(f.lancamento) }
    var capa by rememberSaveable { mutableStateOf(f.capa) }
    var cor by rememberSaveable { mutableStateOf(f.cor) }
    var escolhendoData by remember { mutableStateOf(false) }

    TelaInterna(if (rota.id == 0L) "Novo filme" else "Editar filme") {
        bloco {
            EscolherCapa(capa, titulo) { capa = it.arquivo; cor = it.cor }
            val campo = Modifier.fillMaxWidth().padding(top = 12.dp)
            OutlinedTextField(titulo, { titulo = it }, campo, label = { Text("Título") }, shape = RoundedCornerShape(16.dp))
            OutlinedTextField(
                duracao, { duracao = it.filter(Char::isDigit).take(4) }, campo, label = { Text("Duração em minutos") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(16.dp),
            )
            OutlinedButton({ escolhendoData = true }, campo) {
                Text(lancamento?.let { "Estreia: ${it.porExtenso()}" } ?: "Escolher a data de estreia")
            }
            OutlinedTextField(sinopse, { sinopse = it }, campo, label = { Text("Sinopse") }, minLines = 3, shape = RoundedCornerShape(16.dp))
            Button(
                {
                    comandos.voltar()
                    comandos.fazer {
                        // Parte do registro atual: o status pode ter mudado com esta tela aberta.
                        val base = if (f.id == 0L) f else comandos.filmes.filme(f.id).first() ?: return@fazer
                        val novo = comandos.filmes.salvarFilme(
                            base.copy(
                                titulo = titulo.trim(), sinopse = sinopse.trim(), duracao = duracao.toIntOrNull(),
                                lancamento = lancamento, capa = capa, cor = cor,
                            ),
                        )
                        if (f.id == 0L) comandos.ir(RotaFilme(novo))
                    }
                },
                Modifier.fillMaxWidth().padding(top = 20.dp), enabled = titulo.isNotBlank(),
            ) { Text("Salvar") }
        }
    }
    if (escolhendoData) DialogoData({ escolhendoData = false }, lancamento) { lancamento = it }
}

@Composable
fun TelaNovaSerie(nome: String) {
    val comandos = LocalComandos.current
    var titulo by rememberSaveable { mutableStateOf(nome) }
    var temporadas by rememberSaveable { mutableStateOf("") }
    var encerrada by rememberSaveable { mutableStateOf(false) }
    // "10, 8, 8" vira três temporadas.
    val episodios = temporadas.split(Regex("[,;\\s]+")).mapNotNull { it.toIntOrNull() }.filter { it in 1..2000 }.take(100)

    TelaInterna("Nova série") {
        bloco {
            val campo = Modifier.fillMaxWidth().padding(top = 12.dp)
            OutlinedTextField(titulo, { titulo = it }, campo, label = { Text("Título") }, shape = RoundedCornerShape(16.dp))
            OutlinedTextField(
                temporadas, { temporadas = it }, campo, label = { Text("Episódios de cada temporada") }, placeholder = { Text("10, 8, 8") },
                supportingText = {
                    Text(
                        if (episodios.isEmpty()) "Separe por vírgula, uma quantidade por temporada"
                        else "${plural(episodios.size, "temporada", "temporadas")}, ${plural(episodios.sum(), "episódio", "episódios")}",
                    )
                },
                shape = RoundedCornerShape(16.dp),
            )
            Row(campo, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text("A série já terminou", Modifier.weight(1f))
                Switch(encerrada, { encerrada = it })
            }
            Button(
                {
                    comandos.voltar()
                    comandos.fazer { comandos.ir(RotaSerie(comandos.filmes.criarSerie(titulo.trim(), episodios, encerrada))) }
                },
                campo, enabled = titulo.isNotBlank() && episodios.isNotEmpty(),
            ) { Text("Salvar") }
        }
    }
}
