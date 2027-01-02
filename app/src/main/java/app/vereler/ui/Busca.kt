@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.vereler.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.vereler.Partes
import app.vereler.dados.Idioma
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Um resultado da busca e como acrescentá-lo. [chave] é a mesma guardada no registro. */
private class Resultado(
    val chave: String,
    val titulo: String,
    val tituloIngles: String,
    val detalhe: String,
    val capaUrl: String?,
    val adicionar: suspend (Idioma) -> Any,
) {
    fun titulo(idioma: Idioma) = if (idioma == Idioma.INGLES) tituloIngles else titulo
}

private class BuscaModelo(private val partes: Partes, private val rota: RotaBusca) : ViewModel() {
    var texto by mutableStateOf(rota.texto)
        private set
    var idioma by mutableStateOf(Idioma.PORTUGUES)
        private set
    var resultados by mutableStateOf<List<Resultado>?>(null)
        private set
    var erro by mutableStateOf<String?>(null)
        private set
    var buscando by mutableStateOf(false)
        private set
    val adicionando = mutableStateListOf<String>()
    private var busca: Job? = null

    init {
        if (texto.isNotBlank()) buscar(0)
    }

    fun mudar(novo: String) {
        texto = novo
        buscar(500) // espera a pessoa parar de digitar
    }

    fun mudar(novo: Idioma) {
        idioma = novo
        // Os filmes e séries já vêm com os dois nomes; os livros têm edições diferentes.
        if (rota.livros) buscar(0)
    }

    fun buscar(espera: Long) {
        busca?.cancel()
        if (texto.isBlank()) {
            resultados = null
            erro = null
            buscando = false
            return
        }
        busca = viewModelScope.launch {
            delay(espera)
            buscando = true
            erro = null
            try {
                resultados = if (rota.livros) livros() else titulos()
            } catch (e: IOException) {
                resultados = null
                erro = e.message
            }
            buscando = false
        }
    }

    private suspend fun titulos() = partes.catalogo.buscar(texto.trim()).map { t ->
        Resultado(
            (if (t.serie) "s" else "f") + t.id, t.titulo, t.tituloIngles,
            listOf(if (t.serie) "Série" else "Filme", t.ano).filter { it.isNotEmpty() }.joinToString(" · "), t.capaUrl,
        ) { idioma ->
            val (nome, outro) = if (idioma == Idioma.INGLES) t.tituloIngles to t.titulo else t.titulo to t.tituloIngles
            if (t.serie) {
                val id = partes.filmes.adicionarSerie(t.id, nome, outro, idioma)
                // Os textos em português chegam depois, sem atrasar a tela.
                partes.escopo.launch { partes.filmes.buscarPortugues(id) }
                RotaSerie(id)
            } else {
                RotaFilme(partes.filmes.adicionarFilme(t.id, nome, outro, idioma))
            }
        }
    }

    private suspend fun livros() = partes.buscaLivros.buscar(texto.trim(), idioma).map { l ->
        Resultado(l.origem, l.titulo, l.titulo, listOfNotNull(l.autores.ifEmpty { null }, l.ano?.toString()).joinToString(" · "), l.capaUrl) { idioma ->
            val id = partes.livros.adicionar(l, rota.volumeId.takeIf { it != 0L }, idioma, rota.originalId.takeIf { it != 0L })
            partes.escopo.launch {
                // A saga é um extra: sem ela, o livro fica registrado do mesmo jeito.
                try { partes.livros.buscarSaga(id) } catch (_: IOException) { }
            }
            RotaLivro(id)
        }
    }
}

@Composable
fun TelaBusca(rota: RotaBusca) {
    val comandos = LocalComandos.current
    val modelo = viewModel { BuscaModelo(comandos.partes, rota) }
    val filmes by comandos.filmes.filmes.collectAsStateWithLifecycle(emptyList())
    val series by comandos.filmes.series.collectAsStateWithLifecycle(emptyList())
    val livros by comandos.livros.livros.collectAsStateWithLifecycle(emptyList())
    val registrados: Map<String, Any> = if (rota.livros) {
        livros.filter { it.origem != null }.associate { it.origem!! to RotaLivro(it.id) }
    } else {
        filmes.filter { it.catalogoId != null }.associate { "f${it.catalogoId}" to RotaFilme(it.id) } +
            series.filter { it.serie.catalogoId != null }.associate { "s${it.serie.catalogoId}" to RotaSerie(it.serie.id) }
    }

    fun adicionar(r: Resultado, abrir: Boolean) {
        if (r.chave in modelo.adicionando) return
        modelo.adicionando += r.chave
        comandos.fazer {
            try {
                val destino = r.adicionar(modelo.idioma)
                comandos.sugerirOriginal(destino)
                if (abrir) {
                    // Só abre se a busca ainda estiver na tela.
                    if (comandos.nav.currentDestination?.route?.contains("RotaBusca") == true) comandos.ir(destino)
                } else {
                    comandos.aviso = Aviso("${r.titulo(modelo.idioma)}: adicionado")
                }
            } finally {
                modelo.adicionando -= r.chave
            }
        }
    }

    TelaInterna(if (rota.livros) "Adicionar livro" else "Adicionar título") {
        bloco("campo") {
            CampoBusca(modelo.texto, if (rota.livros) "Título, autor ou ISBN" else "Filme ou série", Modifier.padding(bottom = 12.dp)) { modelo.mudar(it) }
            EscolhaIdioma(modelo.idioma) { modelo.mudar(it) }
        }
        val resultados = modelo.resultados
        when {
            modelo.erro != null -> bloco("erro") {
                Vazio("A busca falhou", modelo.erro.orEmpty(), botao = "Tentar de novo") { modelo.buscar(0) }
            }
            modelo.buscando && resultados == null -> item("carregando") { Carregando() }
            resultados != null && resultados.isEmpty() -> bloco("nada") {
                Vazio("Nada encontrado", "Confira a grafia ou adicione à mão.")
            }
            resultados != null -> grupo(resultados, { it.chave }) { i, r ->
                val registrado = registrados[r.chave]
                val titulo = r.titulo(modelo.idioma)
                Linha(
                    i, resultados.size, titulo, Modifier.padding(horizontal = 16.dp), detalhe = r.detalhe,
                    aoTocar = {
                        if (registrado == null) return@Linha adicionar(r, abrir = true)
                        if (rota.originalId != 0L && registrado is RotaLivro) comandos.fazer { comandos.partes.originais.ligar(rota.originalId, registrado.id) }
                        comandos.ir(registrado)
                    },
                    antes = { Capa(r.capaUrl, titulo, Modifier.width(48.dp).aspectRatio(2f / 3f), RoundedCornerShape(12.dp)) },
                    depois = {
                        when {
                            registrado != null -> Icon(Icons.Rounded.Check, "Já adicionado", tint = MaterialTheme.colorScheme.secondary)
                            r.chave in modelo.adicionando -> LoadingIndicator(Modifier.size(40.dp))
                            else -> FilledTonalIconButton({ adicionar(r, abrir = false) }, IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Add, "Adicionar $titulo")
                            }
                        }
                    },
                )
            }
        }
        bloco("mao") {
            Text(
                "Não achou?", Modifier.padding(top = 24.dp, bottom = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (rota.livros) {
                OutlinedButton({ comandos.ir(RotaEditarLivro(titulo = modelo.texto, volumeId = rota.volumeId, originalId = rota.originalId)) }, Modifier.fillMaxWidth()) {
                    Text("Adicionar livro à mão")
                }
            } else {
                OutlinedButton({ comandos.ir(RotaEditarFilme(titulo = modelo.texto)) }, Modifier.fillMaxWidth()) { Text("Adicionar filme à mão") }
                OutlinedButton({ comandos.ir(RotaNovaSerie(modelo.texto)) }, Modifier.fillMaxWidth()) { Text("Adicionar série à mão") }
            }
        }
    }
}
