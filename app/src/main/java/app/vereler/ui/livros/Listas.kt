package app.vereler.ui.livros

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Lista
import app.vereler.dados.VolumeSaga
import app.vereler.dominio.Volume
import app.vereler.ui.BotaoMenu
import app.vereler.ui.Campo
import app.vereler.ui.Capa
import app.vereler.ui.Confirmar
import app.vereler.ui.DialogoCampos
import app.vereler.ui.IconeReacao
import app.vereler.ui.ItemMenu
import app.vereler.ui.Linha
import app.vereler.ui.LocalComandos
import app.vereler.ui.Progresso
import app.vereler.ui.RotaBusca
import app.vereler.ui.RotaLista
import app.vereler.ui.RotaLivro
import app.vereler.ui.RotaSaga
import app.vereler.ui.TelaInterna
import app.vereler.ui.TemaDaCapa
import app.vereler.ui.TituloSecao
import app.vereler.ui.Vazio
import app.vereler.ui.bloco
import app.vereler.ui.comoIcone
import app.vereler.ui.grupo
import app.vereler.ui.margemDaSecao
import app.vereler.ui.plural
import app.vereler.ui.porExtenso

/** Listas, sagas e histórico de empréstimos. */
@Composable
fun Listas() {
    val comandos = LocalComandos.current
    val listas by comandos.livros.listas.collectAsStateWithLifecycle(emptyList())
    val ligacoes by comandos.livros.livrosNasListas.collectAsStateWithLifecycle(emptyList())
    val sagas by comandos.livros.sagas.collectAsStateWithLifecycle(emptyList())
    val emprestimos by comandos.livros.emprestimos.collectAsStateWithLifecycle(emptyList())
    val livros by comandos.livros.livros.collectAsStateWithLifecycle(emptyList())
    var criandoLista by remember { mutableStateOf(false) }
    var criandoSaga by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = margemDaSecao) {
        item("listas") { TituloSecao("Minhas listas") { IconButton({ criandoLista = true }) { Icon(Icons.Rounded.Add, "Nova lista") } } }
        if (listas.isEmpty()) item { Explicacao("Junte livros do jeito que quiser, como “para as férias”.") }
        grupo(listas, { "l${it.id}" }) { i, l ->
            Linha(
                i, listas.size, l.nome, detalhe = plural(ligacoes.count { it.listaId == l.id }, "livro", "livros"),
                aoTocar = { comandos.ir(RotaLista(l.id)) },
            )
        }
        item("sagas") {
            TituloSecao("Sagas e coletâneas", Modifier.padding(top = 12.dp)) { IconButton({ criandoSaga = true }) { Icon(Icons.Rounded.Add, "Nova saga") } }
        }
        if (sagas.isEmpty()) item { Explicacao("Ao adicionar um livro, o app procura a saga dele.") }
        grupo(sagas, { "s${it.saga.id}" }) { i, s ->
            Linha(
                i, sagas.size, s.saga.nome, detalhe = "${s.lidos} de ${s.volumes.size} lidos", aoTocar = { comandos.ir(RotaSaga(s.saga.id)) },
                depois = if (s.volumes.isNotEmpty() && s.lidos == s.volumes.size) ({ Icon(Icons.Rounded.Check, "Completa") }) else null,
            )
        }
        if (emprestimos.isNotEmpty()) item("emprestimos") { TituloSecao("Empréstimos", Modifier.padding(top = 12.dp)) }
        grupo(emprestimos, { "e${it.id}" }) { i, e ->
            Linha(
                i, emprestimos.size, livros.firstOrNull { it.id == e.livroId }?.titulo.orEmpty(),
                detalhe = (if (e.emprestei) "Para " else "De ") + e.pessoa + " · " +
                    (e.devolvidoEm?.let { "devolvido em ${it.porExtenso()}" } ?: "desde ${e.data.porExtenso()}"),
                aoTocar = { comandos.ir(RotaLivro(e.livroId)) },
            )
        }
    }
    if (criandoLista) {
        DialogoCampos("Nova lista", listOf(Campo("Nome", obrigatorio = true)), { criandoLista = false }) { (nome) ->
            comandos.fazer { comandos.livros.salvar(Lista(nome = nome)) }
        }
    }
    if (criandoSaga) {
        DialogoCampos("Nova saga", listOf(Campo("Nome da saga ou coletânea", obrigatorio = true)), { criandoSaga = false }) { (nome) ->
            comandos.fazer { comandos.ir(RotaSaga(comandos.livros.criarSaga(nome))) }
        }
    }
}

@Composable
private fun Explicacao(texto: String) = Text(texto, Modifier.padding(4.dp), MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun TelaLista(id: Long) {
    val comandos = LocalComandos.current
    val listas by comandos.livros.listas.collectAsStateWithLifecycle(emptyList())
    val ligacoes by comandos.livros.livrosNasListas.collectAsStateWithLifecycle(emptyList())
    val livros by comandos.livros.livros.collectAsStateWithLifecycle(emptyList())
    val lista = listas.firstOrNull { it.id == id } ?: return
    val dentro = ligacoes.filter { it.listaId == id }.mapTo(HashSet()) { it.livroId }
    val daLista = livros.filter { it.id in dentro }.sortedBy { it.titulo.lowercase() }
    var renomeando by remember { mutableStateOf(false) }
    var excluindo by remember { mutableStateOf(false) }
    var acrescentando by remember { mutableStateOf(false) }

    TelaInterna(
        lista.nome,
        listOf(ItemMenu("Mudar o nome", Icons.Rounded.Edit) { renomeando = true }, ItemMenu("Excluir lista", Icons.Rounded.Delete) { excluindo = true }),
    ) {
        if (daLista.isEmpty()) bloco { Vazio("Lista vazia", "Coloque livros da sua biblioteca aqui.") }
        grupo(daLista, { it.id }) { i, l ->
            Linha(
                i, daLista.size, l.titulo, Modifier.padding(horizontal = 16.dp), detalhe = listOf(l.autores, l.status.rotulo).filter { it.isNotEmpty() }.joinToString(" · "),
                aoTocar = { comandos.ir(RotaLivro(l.id)) },
                antes = { Capa(l.capa, "", Modifier.width(44.dp).aspectRatio(2f / 3f), RoundedCornerShape(12.dp)) },
                depois = { IconButton({ comandos.fazer { comandos.livros.tirarDaLista(id, l.id) } }) { Icon(Icons.Rounded.Close, "Tirar da lista") } },
            )
        }
        val fora = livros.filter { it.id !in dentro }
        if (fora.isNotEmpty()) {
            bloco { OutlinedButton({ acrescentando = true }, Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("Colocar livros") } }
        }
    }
    if (acrescentando) {
        Escolha(
            "Colocar na lista",
            livros.filter { it.id !in dentro }.sortedBy { it.titulo.lowercase() }.map { l -> l.titulo to { comandos.fazer { comandos.livros.colocarNaLista(id, l.id) }; Unit } },
        ) { acrescentando = false }
    }
    if (renomeando) {
        DialogoCampos("Mudar o nome", listOf(Campo("Nome", lista.nome, obrigatorio = true)), { renomeando = false }) { (nome) ->
            comandos.fazer { comandos.livros.salvar(lista.copy(nome = nome)) }
        }
    }
    if (excluindo) {
        Confirmar("Excluir esta lista?", "Os livros continuam na biblioteca.", "Excluir", { excluindo = false }) {
            comandos.voltar()
            comandos.fazer { comandos.livros.excluir(lista) }
        }
    }
}

@Composable
fun TelaSaga(id: Long) {
    val comandos = LocalComandos.current
    val sagas by comandos.livros.sagas.collectAsStateWithLifecycle(emptyList())
    val livros by comandos.livros.livros.collectAsStateWithLifecycle(emptyList())
    val s = sagas.firstOrNull { it.saga.id == id } ?: return
    var editando by remember { mutableStateOf<VolumeSaga?>(null) }
    var ligando by remember { mutableStateOf<VolumeSaga?>(null) }
    var renomeando by remember { mutableStateOf(false) }
    var excluindo by remember { mutableStateOf(false) }

    fun menu(v: Volume) = buildList {
        if (v.livro == null) {
            add(ItemMenu("Buscar e adicionar", Icons.Rounded.Search) { comandos.ir(RotaBusca(true, v.volume.titulo, v.volume.id)) })
            if (livros.isNotEmpty()) add(ItemMenu("Ligar a um livro meu") { ligando = v.volume })
        } else {
            add(ItemMenu("Desligar do livro") { comandos.fazer { comandos.livros.salvar(v.volume.copy(livroId = null)) } })
        }
        add(ItemMenu("Corrigir", Icons.Rounded.Edit) { editando = v.volume })
        add(ItemMenu("Tirar da saga", Icons.Rounded.Delete) { comandos.fazer { comandos.livros.excluir(v.volume) } })
    }

    TemaDaCapa(s.volumes.firstNotNullOfOrNull { it.livro?.cor }) {
        TelaInterna(
            s.saga.nome,
            listOf(ItemMenu("Mudar o nome", Icons.Rounded.Edit) { renomeando = true }, ItemMenu("Excluir saga", Icons.Rounded.Delete) { excluindo = true }),
        ) {
            bloco {
                Text("${s.lidos} de ${plural(s.volumes.size, "livro lido", "livros lidos")}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Progresso(s.progresso, Modifier.padding(vertical = 12.dp))
            }
            grupo(s.volumes, { it.volume.id }) { i, v ->
                Linha(
                    i, s.volumes.size, "${v.volume.ordem}. ${v.livro?.titulo ?: v.volume.titulo}", Modifier.padding(horizontal = 16.dp),
                    detalhe = v.livro?.status?.rotulo ?: "Fora da biblioteca",
                    aoTocar = { if (v.livro != null) comandos.ir(RotaLivro(v.livro.id)) else comandos.ir(RotaBusca(true, v.volume.titulo, v.volume.id)) },
                    antes = { Capa(v.livro?.capa, v.volume.ordem.toString(), Modifier.width(44.dp).aspectRatio(2f / 3f), RoundedCornerShape(12.dp)) },
                    depois = {
                        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            v.livro?.reacao.comoIcone()?.let { IconeReacao(it) } ?: if (v.lido) Icon(Icons.Rounded.Check, "Lido", tint = MaterialTheme.colorScheme.secondary) else Unit
                            BotaoMenu(menu(v))
                        }
                    },
                )
            }
            bloco {
                OutlinedButton(
                    { editando = VolumeSaga(sagaId = id, ordem = (s.volumes.maxOfOrNull { it.volume.ordem } ?: 0) + 1, titulo = "") },
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                ) { Text("Acrescentar volume") }
            }
        }
        editando?.let { v ->
            DialogoCampos(
                if (v.id == 0L) "Novo volume" else "Corrigir volume",
                listOf(Campo("Número na ordem", v.ordem.toString(), numero = true), Campo("Título", v.titulo, obrigatorio = true)), { editando = null },
            ) { (ordem, titulo) -> comandos.fazer { comandos.livros.salvar(v.copy(ordem = ordem.toIntOrNull() ?: v.ordem, titulo = titulo)) } }
        }
        ligando?.let { v ->
            Escolha(
                "Qual livro é este?",
                livros.sortedBy { it.titulo.lowercase() }.map { l -> l.titulo to { comandos.fazer { comandos.livros.salvar(v.copy(livroId = l.id)) }; Unit } },
            ) { ligando = null }
        }
        if (renomeando) {
            DialogoCampos("Mudar o nome", listOf(Campo("Nome", s.saga.nome, obrigatorio = true)), { renomeando = false }) { (nome) ->
                comandos.fazer { comandos.livros.salvar(s.saga.copy(nome = nome)) }
            }
        }
        if (excluindo) {
            Confirmar("Excluir esta saga?", "Os livros continuam na biblioteca.", "Excluir", { excluindo = false }) {
                comandos.voltar()
                comandos.fazer { comandos.livros.excluir(s.saga) }
            }
        }
    }
}
