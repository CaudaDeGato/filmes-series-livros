@file:OptIn(ExperimentalLayoutApi::class)

package app.vereler.ui.livros

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import app.vereler.dados.Citacao
import app.vereler.dados.Emprestimo
import app.vereler.dados.Formato
import app.vereler.dados.Leitura
import app.vereler.dados.Lista
import app.vereler.dados.Livro
import app.vereler.dados.Personagem
import app.vereler.dados.SituacaoLeitura
import app.vereler.dados.StatusLivro
import app.vereler.ui.Anotacoes
import app.vereler.ui.Aviso
import app.vereler.ui.BotaoPartido
import app.vereler.ui.BotaoTexto
import app.vereler.ui.BotoesReacao
import app.vereler.ui.Campo
import app.vereler.ui.Capa
import app.vereler.ui.Confirmar
import app.vereler.ui.DialogoCampos
import app.vereler.ui.DialogoData
import app.vereler.ui.EscolherCapa
import app.vereler.ui.Filtros
import app.vereler.ui.ItemMenu
import app.vereler.ui.Linha
import app.vereler.ui.Adaptacoes
import app.vereler.ui.LocalComandos
import app.vereler.ui.Progresso
import app.vereler.ui.RotaEditarLivro
import app.vereler.ui.RotaLivro
import app.vereler.ui.RotaSaga
import app.vereler.ui.Sinopse
import app.vereler.ui.TelaInterna
import app.vereler.ui.TemaDaCapa
import app.vereler.ui.TituloSecao
import app.vereler.ui.bloco
import app.vereler.ui.itemIdioma
import app.vereler.ui.mudarIdioma
import app.vereler.ui.ouSemData
import app.vereler.ui.porExtenso
import java.time.LocalDate
import kotlinx.coroutines.flow.first

@Composable
fun TelaLivro(id: Long) {
    val comandos = LocalComandos.current
    val livro by remember(id) { comandos.livros.livro(id) }.collectAsStateWithLifecycle(null)
    val leituras by remember(id) { comandos.livros.leituras(id) }.collectAsStateWithLifecycle(emptyList())
    val notas by remember(id) { comandos.livros.anotacoes(id) }.collectAsStateWithLifecycle(emptyList())
    val personagens by remember(id) { comandos.livros.personagens(id) }.collectAsStateWithLifecycle(emptyList())
    val citacoes by remember(id) { comandos.livros.citacoes(id) }.collectAsStateWithLifecycle(emptyList())
    val l = livro ?: return
    var mudandoComData by remember { mutableStateOf<StatusLivro?>(null) }
    var excluindo by remember { mutableStateOf(false) }

    TemaDaCapa(l.cor) {
        TelaInterna(
            menu = listOf(
                itemIdioma(l.idioma) { comandos.mudarIdioma(l) },
                ItemMenu("Editar", Icons.Rounded.Edit) { comandos.ir(RotaEditarLivro(id)) },
                ItemMenu("Excluir", Icons.Rounded.Delete) { excluindo = true },
            ),
        ) {
            bloco("capa") {
                Capa(l.capa, l.titulo, Modifier.width(180.dp).aspectRatio(2f / 3f).align(Alignment.CenterHorizontally), RoundedCornerShape(28.dp))
                Text(l.titulo, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineMedium)
                Text(
                    listOfNotNull(l.autores.ifEmpty { null }, l.ano?.toString(), l.paginas?.let { "$it páginas" }).joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val (texto, icone, destino) = when (l.status) {
                    StatusLivro.QUERO -> Triple("Começar a ler", Icons.Rounded.PlayArrow, StatusLivro.LENDO)
                    StatusLivro.LENDO -> Triple("Marcar lido", Icons.Rounded.Check, StatusLivro.LIDO)
                    StatusLivro.LIDO -> Triple("Reler", Icons.Rounded.PlayArrow, StatusLivro.LENDO)
                    StatusLivro.ABANDONADO -> Triple("Retomar", Icons.Rounded.PlayArrow, StatusLivro.LENDO)
                }
                BotaoPartido(
                    texto, icone, { comandos.mudarStatus(l, destino) },
                    buildList {
                        add(ItemMenu("$texto com outra data", Icons.Rounded.CalendarMonth) { mudandoComData = destino })
                        if (l.status == StatusLivro.QUERO) {
                            add(ItemMenu("Já li", Icons.Rounded.Check) { mudandoComData = StatusLivro.LIDO })
                        }
                        if (l.status == StatusLivro.LENDO) {
                            add(ItemMenu("Abandonar", Icons.Rounded.Block) { comandos.mudarStatus(l, StatusLivro.ABANDONADO) })
                        }
                    },
                    Modifier.padding(vertical = 14.dp),
                )
                Filtros(StatusLivro.entries.map { it to it.rotulo }, l.status) { novo -> if (novo != null) comandos.mudarStatus(l, novo) }
                TituloSecao("O que achei")
                BotoesReacao(l.reacao, { comandos.fazer { comandos.livros.reagir(id, it) } })
                Sinopse(l.resumo)
            }
            bloco("adaptacoes") { Adaptacoes(id) }
            bloco("saga") { SecaoSaga(l) }
            bloco("organizacao") { Organizacao(l) }
            bloco("leituras") { Leituras(id, leituras) }
            bloco("notas") {
                Anotacoes(
                    notas, { data, t -> Anotacao(livroId = id, data = data, texto = t) },
                    { comandos.fazer { comandos.livros.salvar(it) } }, { comandos.fazer { comandos.livros.excluir(it) } },
                )
            }
            bloco("personagens") { Personagens(id, personagens) }
            bloco("citacoes") { Citacoes(id, citacoes) }
        }
        mudandoComData?.let { status -> DialogoData({ mudandoComData = null }) { comandos.mudarStatus(l, status, it) } }
        if (excluindo) {
            Confirmar("Excluir este livro?", "As leituras, anotações, personagens e citações dele também serão apagados.", "Excluir", { excluindo = false }) {
                comandos.voltar()
                comandos.fazer { comandos.livros.excluir(l) }
            }
        }
    }
}

@Composable
private fun SecaoSaga(livro: Livro) {
    val comandos = LocalComandos.current
    val sagas by comandos.livros.sagas.collectAsStateWithLifecycle(emptyList())
    var escolhendo by remember { mutableStateOf(false) }
    var criando by remember { mutableStateOf(false) }
    var buscando by remember { mutableStateOf(false) }
    val doLivro = sagas.filter { s -> s.volumes.any { it.livro?.id == livro.id } }

    TituloSecao("Saga") { IconButton({ escolhendo = true }) { Icon(Icons.Rounded.Add, "Colocar em uma saga") } }
    doLivro.forEachIndexed { i, s ->
        val ordem = s.volumes.first { it.livro?.id == livro.id }.volume.ordem
        Linha(
            i, doLivro.size, s.saga.nome, detalhe = "Livro $ordem · ${s.lidos} de ${s.volumes.size} lidos",
            aoTocar = { comandos.ir(RotaSaga(s.saga.id)) }, depois = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) },
        )
        Progresso(s.progresso, Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
    }
    if (escolhendo) {
        Escolha(
            "Colocar em uma saga",
            listOf<Pair<String, () -> Any>>(
                (if (buscando) "Buscando…" else "Buscar na internet") to {
                    buscando = true
                    comandos.fazer {
                        try {
                            val nome = comandos.livros.buscarSaga(livro.id)
                            comandos.aviso = Aviso(if (nome == null) "Nenhuma saga encontrada. Dá para criar à mão." else "Saga: $nome")
                        } finally {
                            buscando = false
                        }
                    }
                },
                "Criar saga" to { criando = true },
            ) + sagas.filter { it !in doLivro }.map { s -> s.saga.nome to { comandos.fazer { comandos.livros.colocarNaSaga(s.saga.id, livro) } } },
        ) { escolhendo = false }
    }
    if (criando) {
        DialogoCampos("Criar saga", listOf(Campo("Nome da saga ou coletânea", obrigatorio = true)), { criando = false }) { (nome) ->
            comandos.fazer { comandos.livros.criarSaga(nome, livro) }
        }
    }
}

/** Lista simples de opções em um diálogo. */
@Composable
fun Escolha(titulo: String, opcoes: List<Pair<String, () -> Any>>, aoFechar: () -> Unit) {
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text(titulo) },
        text = {
            androidx.compose.foundation.lazy.LazyColumn {
                items(opcoes.size) { i -> Linha(i, opcoes.size, opcoes[i].first, aoTocar = { aoFechar(); opcoes[i].second() }) }
            }
        },
        confirmButton = { BotaoTexto(aoFechar) { Text("Cancelar") } },
    )
}

@Composable
private fun Organizacao(livro: Livro) {
    val comandos = LocalComandos.current
    val listas by comandos.livros.listas.collectAsStateWithLifecycle(emptyList())
    val ligacoes by comandos.livros.livrosNasListas.collectAsStateWithLifecycle(emptyList())
    val emprestimos by comandos.livros.emprestimos.collectAsStateWithLifecycle(emptyList())
    val doLivro = emprestimos.filter { it.livroId == livro.id }
    var emprestando by remember { mutableStateOf<Boolean?>(null) }
    var criandoLista by remember { mutableStateOf(false) }

    TituloSecao("Estante e listas")
    Linha(
        0, 1, "Tenho este livro", aoTocar = { comandos.fazer { comandos.livros.estante(livro.id, !livro.naEstante) } },
        depois = { Switch(livro.naEstante, { comandos.fazer { comandos.livros.estante(livro.id, it) } }) },
    )
    FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
        listas.forEach { lista ->
            val dentro = ligacoes.any { it.listaId == lista.id && it.livroId == livro.id }
            FilterChip(dentro, {
                comandos.fazer { if (dentro) comandos.livros.tirarDaLista(lista.id, livro.id) else comandos.livros.colocarNaLista(lista.id, livro.id) }
            }, { Text(lista.nome) })
        }
        FilterChip(false, { criandoLista = true }, { Text("Nova lista") }, leadingIcon = { Icon(Icons.Rounded.Add, null) })
    }
    doLivro.forEachIndexed { i, e ->
        Linha(
            i, doLivro.size, (if (e.emprestei) "Emprestado para " else "Emprestado de ") + e.pessoa, Modifier.padding(top = if (i == 0) 8.dp else 0.dp),
            detalhe = e.data.porExtenso() + (e.devolvidoEm?.let { ", devolvido em ${it.porExtenso()}" } ?: ""),
            depois = {
                if (e.devolvidoEm == null) {
                    BotaoTexto({ comandos.fazer { comandos.livros.salvar(e.copy(devolvidoEm = LocalDate.now())) } }) { Text("Devolvido") }
                } else {
                    IconButton({ comandos.fazer { comandos.livros.excluir(e) } }) { Icon(Icons.Rounded.Delete, "Apagar empréstimo") }
                }
            },
        )
    }
    if (doLivro.none { it.devolvidoEm == null }) {
        FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ emprestando = true }) { Text("Emprestei") }
            OutlinedButton({ emprestando = false }) { Text("Peguei emprestado") }
        }
    }
    emprestando?.let { emprestei ->
        DialogoCampos(
            if (emprestei) "Emprestei este livro" else "Peguei emprestado",
            listOf(Campo(if (emprestei) "Para quem" else "De quem", obrigatorio = true)), { emprestando = null },
        ) { (pessoa) ->
            comandos.fazer { comandos.livros.salvar(Emprestimo(livroId = livro.id, pessoa = pessoa, emprestei = emprestei, data = LocalDate.now())) }
        }
    }
    if (criandoLista) {
        DialogoCampos("Nova lista", listOf(Campo("Nome", obrigatorio = true)), { criandoLista = false }) { (nome) ->
            comandos.fazer { comandos.livros.salvar(Lista(nome = nome)) }
        }
    }
}

@Composable
private fun Leituras(livroId: Long, leituras: List<Leitura>) {
    val comandos = LocalComandos.current
    var editando by remember { mutableStateOf<Leitura?>(null) }
    TituloSecao("Leituras") {
        IconButton({ editando = Leitura(livroId = livroId, situacao = SituacaoLeitura.CONCLUIDA) }) { Icon(Icons.Rounded.Add, "Registrar outra leitura") }
    }
    leituras.forEachIndexed { i, l ->
        val fim = when (l.situacao) {
            SituacaoLeitura.ABERTA -> "em andamento"
            SituacaoLeitura.CONCLUIDA -> "fim: ${l.fim.ouSemData().lowercase()}"
            SituacaoLeitura.ABANDONADA -> "abandonada: ${l.fim.ouSemData().lowercase()}"
        }
        Linha(
            i, leituras.size, if (i == 0) "Primeira leitura" else "${i + 1}ª leitura",
            detalhe = listOfNotNull("Início: ${l.inicio.ouSemData().lowercase()}", fim, l.formato?.rotulo).joinToString(" · "),
            aoTocar = { editando = l },
        )
    }
    editando?.let { EditarLeitura(it) { editando = null } }
}

@Composable
private fun EditarLeitura(leitura: Leitura, aoFechar: () -> Unit) {
    val comandos = LocalComandos.current
    var nova by remember { mutableStateOf(leitura) }
    var escolhendo by remember { mutableStateOf<Boolean?>(null) } // verdadeiro para o início, falso para o fim
    val invertida = nova.inicio != null && nova.fim != null && nova.fim!! < nova.inicio!!
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text("Leitura") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ escolhendo = true }, Modifier.fillMaxWidth()) { Text("Início: ${nova.inicio.ouSemData().lowercase()}") }
                if (nova.situacao != SituacaoLeitura.ABERTA) {
                    OutlinedButton({ escolhendo = false }, Modifier.fillMaxWidth()) { Text("Fim: ${nova.fim.ouSemData().lowercase()}") }
                }
                if (invertida) Text("O fim está antes do início.", color = MaterialTheme.colorScheme.error)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Formato.entries.forEach { f ->
                        FilterChip(nova.formato == f, { nova = nova.copy(formato = f.takeIf { it != nova.formato }) }, { Text(f.rotulo) })
                    }
                }
            }
        },
        confirmButton = { Button({ aoFechar(); comandos.fazer { comandos.livros.salvar(nova) } }, enabled = !invertida) { Text("Salvar") } },
        dismissButton = {
            if (leitura.id != 0L) BotaoTexto({ aoFechar(); comandos.fazer { comandos.livros.excluir(leitura) } }) { Text("Excluir") }
            BotaoTexto(aoFechar) { Text("Cancelar") }
        },
    )
    escolhendo?.let { inicio ->
        DialogoData({ escolhendo = null }, if (inicio) nova.inicio else nova.fim) { nova = if (inicio) nova.copy(inicio = it) else nova.copy(fim = it) }
    }
}

@Composable
private fun Personagens(livroId: Long, itens: List<Personagem>) {
    val comandos = LocalComandos.current
    var editando by remember { mutableStateOf<Personagem?>(null) }
    TituloSecao("Personagens") { IconButton({ editando = Personagem(livroId = livroId, nome = "") }) { Icon(Icons.Rounded.Add, "Novo personagem") } }
    itens.forEachIndexed { i, p -> Linha(i, itens.size, p.nome, detalhe = p.descricao.ifEmpty { null }, aoTocar = { editando = p }) }
    editando?.let { p ->
        DialogoCampos(
            "Personagem", listOf(Campo("Nome", p.nome, obrigatorio = true), Campo("Quem é", p.descricao, longo = true)), { editando = null },
            aoExcluir = if (p.id == 0L) null else ({ comandos.fazer { comandos.livros.excluir(p) } }),
        ) { (nome, descricao) -> comandos.fazer { comandos.livros.salvar(p.copy(nome = nome, descricao = descricao)) } }
    }
}

@Composable
private fun Citacoes(livroId: Long, itens: List<Citacao>) {
    val comandos = LocalComandos.current
    var editando by remember { mutableStateOf<Citacao?>(null) }
    TituloSecao("Citações") { IconButton({ editando = Citacao(livroId = livroId, texto = "") }) { Icon(Icons.Rounded.Add, "Nova citação") } }
    itens.forEachIndexed { i, c ->
        Linha(
            i, itens.size, "“${c.texto}”", detalhe = c.pagina.ifEmpty { null }?.let { "Página $it" }, aoTocar = { editando = c }, linhasDoTitulo = 40,
        )
    }
    editando?.let { c ->
        DialogoCampos(
            "Citação", listOf(Campo("Texto", c.texto, longo = true, obrigatorio = true), Campo("Página", c.pagina)), { editando = null },
            aoExcluir = if (c.id == 0L) null else ({ comandos.fazer { comandos.livros.excluir(c) } }),
        ) { (texto, pagina) -> comandos.fazer { comandos.livros.salvar(c.copy(texto = texto, pagina = pagina)) } }
    }
}

@Composable
fun TelaEditarLivro(rota: RotaEditarLivro) {
    val comandos = LocalComandos.current
    var livro by remember { mutableStateOf<Livro?>(null) }
    LaunchedEffect(rota.id) {
        livro = if (rota.id == 0L) Livro(titulo = rota.titulo, criadoEm = LocalDate.now()) else comandos.livros.livro(rota.id).first()
    }
    val l = livro ?: return
    var titulo by rememberSaveable { mutableStateOf(l.titulo) }
    var autores by rememberSaveable { mutableStateOf(l.autores) }
    var paginas by rememberSaveable { mutableStateOf(l.paginas?.toString().orEmpty()) }
    var ano by rememberSaveable { mutableStateOf(l.ano?.toString().orEmpty()) }
    var sinopse by rememberSaveable { mutableStateOf(l.sinopse) }
    var capa by rememberSaveable { mutableStateOf(l.capa) }
    var cor by rememberSaveable { mutableStateOf(l.cor) }

    TelaInterna(if (rota.id == 0L) "Novo livro" else "Editar livro") {
        bloco {
            EscolherCapa(capa, titulo) { capa = it.arquivo; cor = it.cor }
            val campo = Modifier.fillMaxWidth().padding(top = 12.dp)
            val forma = RoundedCornerShape(16.dp)
            val numeros = KeyboardOptions(keyboardType = KeyboardType.Number)
            OutlinedTextField(titulo, { titulo = it }, campo, label = { Text("Título") }, shape = forma)
            OutlinedTextField(autores, { autores = it }, campo, label = { Text("Autores, separados por vírgula") }, shape = forma)
            OutlinedTextField(paginas, { paginas = it.filter(Char::isDigit).take(5) }, campo, label = { Text("Páginas") }, keyboardOptions = numeros, shape = forma)
            OutlinedTextField(ano, { ano = it.filter(Char::isDigit).take(4) }, campo, label = { Text("Ano") }, keyboardOptions = numeros, shape = forma)
            OutlinedTextField(sinopse, { sinopse = it }, campo, label = { Text("Sinopse") }, minLines = 3, shape = forma)
            Button(
                {
                    comandos.voltar()
                    comandos.fazer {
                        // Parte do registro atual: o status pode ter mudado com esta tela aberta.
                        val base = if (l.id == 0L) l else comandos.livros.livro(l.id).first() ?: return@fazer
                        val novo = comandos.livros.salvar(
                            base.copy(
                                titulo = titulo.trim(), autores = autores.trim(), paginas = paginas.toIntOrNull(), ano = ano.toIntOrNull(),
                                sinopse = sinopse.trim(), capa = capa, cor = cor,
                            ),
                            rota.volumeId.takeIf { it != 0L }, rota.originalId.takeIf { it != 0L },
                        )
                        if (l.id == 0L) comandos.ir(RotaLivro(novo))
                    }
                },
                Modifier.fillMaxWidth().padding(top = 20.dp), enabled = titulo.isNotBlank(),
            ) { Text("Salvar") }
        }
    }
}
