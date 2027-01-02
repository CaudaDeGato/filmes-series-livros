@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.vereler.ui.filmes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.dados.Anotacao
import app.vereler.dados.Episodio
import app.vereler.dados.EpisodioVisto
import app.vereler.dados.Idioma
import app.vereler.dominio.SerieCompleta
import app.vereler.dominio.StatusSerie
import app.vereler.dominio.Temporada
import app.vereler.dominio.codigo
import app.vereler.ui.Anotacoes
import app.vereler.ui.Aviso
import app.vereler.ui.BotaoMenu
import app.vereler.ui.BotaoPartido
import app.vereler.ui.BotoesReacao
import app.vereler.ui.Campo
import app.vereler.ui.Capa
import app.vereler.ui.Confirmar
import app.vereler.ui.DialogoCampos
import app.vereler.ui.DialogoData
import app.vereler.ui.Historico
import app.vereler.ui.IconeReacao
import app.vereler.ui.ItemMenu
import app.vereler.ui.Linha
import app.vereler.ui.LivrosOriginais
import app.vereler.ui.LocalAjustes
import app.vereler.ui.LocalComandos
import app.vereler.ui.Progresso
import app.vereler.ui.Sinopse
import app.vereler.ui.TelaInterna
import app.vereler.ui.TemaDaCapa
import app.vereler.ui.TituloSecao
import app.vereler.ui.bloco
import app.vereler.ui.comoIcone
import app.vereler.ui.grupo
import app.vereler.ui.itemIdioma
import app.vereler.ui.itemOriginal
import app.vereler.ui.lembrarOriginais
import app.vereler.ui.mudarIdioma
import app.vereler.ui.plural
import app.vereler.ui.porExtenso
import java.time.LocalDate

/** Marcação que espera a escolha de uma data. */
private class MarcarDepois(val acao: (LocalDate?) -> Unit)

@Composable
fun TelaSerie(id: Long) {
    val comandos = LocalComandos.current
    val completa by remember(id) { comandos.filmes.serie(id) }.collectAsStateWithLifecycle(null)
    val notas by remember(id) { comandos.filmes.anotacoesDaSerie(id) }.collectAsStateWithLifecycle(emptyList())
    val s = completa ?: return
    val serie = s.serie
    val proximo = s.proximo?.episodio
    var aberta by rememberSaveable { mutableStateOf<Int?>(null) }
    var iniciou by rememberSaveable { mutableStateOf(false) }
    if (!iniciou) { // abre na temporada em que a pessoa está
        aberta = proximo?.temporada ?: s.temporadas.lastOrNull { it.numero > 0 }?.numero
        iniciou = true
    }
    var mostrado by rememberSaveable { mutableStateOf<Long?>(null) }
    var comData by remember { mutableStateOf<MarcarDepois?>(null) }
    val originais = lembrarOriginais { it.serieId == id }
    var excluindo by remember { mutableStateOf(false) }
    var editando by remember { mutableStateOf(false) }

    fun marcarVarios(rotulo: String, data: LocalDate?, filtro: (Episodio) -> Boolean) = comandos.fazer {
        val desfazer = comandos.filmes.marcarFaltantes(id, data, filtro)
        comandos.aviso = Aviso("$rotulo: visto", desfazer)
    }

    val traduzir = lembrarTraducao(id)

    TemaDaCapa(serie.cor) {
        TelaInterna(
            menu = buildList {
                if (serie.catalogoId != null) {
                    add(ItemMenu("Atualizar episódios", Icons.Rounded.Refresh) {
                        comandos.fazer { comandos.filmes.atualizarSerie(id); comandos.filmes.buscarPortugues(id); comandos.aviso = Aviso("Episódios atualizados") }
                    })
                }
                if (serie.catalogoId != null) add(itemIdioma(serie.idioma) { comandos.mudarIdioma(serie) })
                if (serie.idioma == Idioma.PORTUGUES && s.episodios.any { it.episodio.faltaTraduzir }) add(ItemMenu("Traduzir com o Google", Icons.Rounded.Translate) { traduzir(null) })
                if (s.status == StatusSerie.ASSISTIDO || s.status == StatusSerie.EM_DIA) {
                    add(ItemMenu("Rever do começo", Icons.Rounded.Replay) { comandos.fazer { comandos.filmes.rever(serie) } })
                }
                if (s.revendo) add(ItemMenu("Parar de rever", Icons.AutoMirrored.Rounded.Undo) { comandos.fazer { comandos.filmes.pararDeRever(serie) } })
                if (serie.abandonada) {
                    add(ItemMenu("Retomar série", Icons.Rounded.PlayArrow) { comandos.fazer { comandos.filmes.abandonar(id, false) } })
                } else {
                    add(ItemMenu("Abandonar série", Icons.Rounded.Block) { comandos.fazer { comandos.filmes.abandonar(id, true) } })
                }
                if (serie.catalogoId != null && originais.isEmpty()) add(comandos.itemOriginal { comandos.partes.originais.procurarDaSerie(id, aMao = true) })
                add(ItemMenu("Mudar o nome", Icons.Rounded.Edit) { editando = true })
                if (serie.catalogoId == null) {
                    add(ItemMenu(if (serie.encerrada) "Série ainda em exibição" else "Série encerrada", Icons.Rounded.Flag) {
                        comandos.fazer { comandos.filmes.salvarSerie(serie.copy(encerrada = !serie.encerrada)) }
                    })
                }
                add(ItemMenu("Excluir", Icons.Rounded.Delete) { excluindo = true })
            },
        ) {
            bloco("capa") {
                if (serie.fundo != null) {
                    Capa(serie.fundo, serie.titulo, Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(32.dp))
                } else if (serie.capa != null) {
                    Capa(serie.capa, serie.titulo, Modifier.width(180.dp).aspectRatio(2f / 3f).align(Alignment.CenterHorizontally), RoundedCornerShape(28.dp))
                }
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(serie.titulo, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    s.icone?.let { IconeReacao(it, Modifier.size(36.dp)) }
                }
                Text(
                    listOf(
                        if (s.revendo) "Revendo" else s.status.rotulo,
                        "${s.vistos} de ${plural(s.disponiveis.size, "episódio", "episódios")}",
                    ).joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Progresso(s.progresso, Modifier.padding(top = 12.dp))
                LivrosOriginais(originais, serie.idioma, s.status == StatusSerie.QUERO)
                if (proximo != null) {
                    BotaoPartido(
                        "Marcar ${proximo.codigo()}", Icons.Rounded.Check, { comandos.marcarEpisodio(proximo.id, proximo.codigo()) },
                        listOf(
                            ItemMenu("Marcar com outra data", Icons.Rounded.CalendarMonth) {
                                comData = MarcarDepois { comandos.marcarEpisodio(proximo.id, proximo.codigo(), it) }
                            },
                            ItemMenu("Marcar a série toda", Icons.Rounded.DoneAll) {
                                comData = MarcarDepois { data -> marcarVarios(serie.titulo, data) { it.temporada > 0 } }
                            },
                        ),
                        Modifier.padding(top = 14.dp),
                    )
                } else {
                    s.episodios.filter { it.episodio.temporada > 0 && it.episodio.exibicao?.isAfter(s.hoje) == true }
                        .minByOrNull { it.episodio.exibicao!! }?.episodio?.let {
                            Text("Próximo: ${it.codigo()}, ${it.exibicao!!.porExtenso()}", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
                        }
                }
                Sinopse(serie.resumo)
            }
            s.temporadas.forEach { t ->
                item("t${t.numero}") {
                    CabecalhoTemporada(
                        t, aberta == t.numero, { aberta = if (aberta == t.numero) null else t.numero },
                        buildList {
                            if (!t.completa && t.disponiveis.isNotEmpty()) {
                                add(ItemMenu("Marcar temporada inteira", Icons.Rounded.DoneAll) {
                                    marcarVarios(t.nome, LocalDate.now()) { it.temporada == t.numero }
                                })
                                add(ItemMenu("Marcar com outra data", Icons.Rounded.CalendarMonth) {
                                    comData = MarcarDepois { data -> marcarVarios(t.nome, data) { it.temporada == t.numero } }
                                })
                            }
                            if (serie.catalogoId == null) {
                                add(ItemMenu("Acrescentar episódio") { comandos.fazer { comandos.filmes.acrescentarEpisodio(id, t.numero) } })
                                add(ItemMenu("Acrescentar temporada") {
                                    comandos.fazer { comandos.filmes.acrescentarEpisodio(id, s.temporadas.maxOf { it.numero } + 1) }
                                })
                            }
                        },
                    )
                }
                if (aberta == t.numero) {
                    grupo(t.episodios, { "e${it.episodio.id}" }) { i, e ->
                        LinhaEpisodio(i, t.episodios.size, e, s, e.episodio.id == proximo?.id) { mostrado = e.episodio.id }
                    }
                }
            }
            bloco("notas") {
                Anotacoes(
                    notas, { data, texto -> Anotacao(serieId = id, data = data, texto = texto) },
                    { comandos.fazer { comandos.filmes.salvar(it) } }, { comandos.fazer { comandos.filmes.excluir(it) } },
                )
            }
        }
        s.episodios.firstOrNull { it.episodio.id == mostrado }?.let { e ->
            FolhaEpisodio(
                e, s, { mostrado = null }, aoTraduzir = { traduzir(e.episodio.id) },
                aoMarcarComData = { comData = MarcarDepois { data -> comandos.marcarEpisodio(e.episodio.id, e.episodio.codigo(), data) } },
                aoMarcarAteAqui = {
                    val ate = e.episodio
                    marcarVarios("Até ${ate.codigo()}", LocalDate.now()) {
                        it.temporada in 1 until ate.temporada || (it.temporada == ate.temporada && it.numero <= ate.numero)
                    }
                },
            )
        }
        comData?.let { DialogoData({ comData = null }, aoEscolher = it.acao) }
        if (editando) {
            DialogoCampos("Mudar o nome", listOf(Campo("Título", serie.titulo, obrigatorio = true)), { editando = false }) { (nome) ->
                comandos.fazer { comandos.filmes.salvarSerie(serie.copy(titulo = nome)) }
            }
        }
        if (excluindo) {
            Confirmar("Excluir esta série?", "As datas, reações e anotações dela também serão apagadas.", "Excluir", { excluindo = false }) {
                comandos.voltar()
                comandos.fazer { comandos.filmes.excluirSerie(serie) }
            }
        }
    }
}

/** Traduz um episódio, ou todos com nulo. Na primeira vez, pede licença para baixar o tradutor. */
@Composable
private fun lembrarTraducao(serieId: Long): (Long?) -> Unit {
    val comandos = LocalComandos.current
    var traduzindo by remember { mutableStateOf(false) }
    var aoBaixar by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun traduzir(episodioId: Long?, baixando: Boolean) {
        traduzindo = true
        comandos.aviso = Aviso(if (baixando) "Baixando o tradutor…" else "Traduzindo…")
        comandos.fazer {
            try {
                comandos.filmes.traduzir(serieId, episodioId)
                comandos.aviso = Aviso("Tradução pronta")
            } finally {
                traduzindo = false
            }
        }
    }
    aoBaixar?.let { baixar ->
        Confirmar(
            "Baixar o tradutor?", "São cerca de 30 MB, uma vez só. Depois, a tradução é feita no aparelho, sem internet.",
            "Baixar", { aoBaixar = null }, baixar,
        )
    }
    return { episodioId ->
        if (!traduzindo) comandos.fazer {
            if (comandos.filmes.tradutorPronto()) traduzir(episodioId, baixando = false) else aoBaixar = { traduzir(episodioId, baixando = true) }
        }
    }
}

@Composable
private fun CabecalhoTemporada(t: Temporada, aberta: Boolean, aoTocar: () -> Unit, menu: List<ItemMenu>) {
    Surface(aoTocar, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.background) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.nome, style = MaterialTheme.typography.titleLarge)
                Text(
                    if (t.disponiveis.isEmpty()) "Ainda não estreou" else "${t.vistos} de ${t.disponiveis.size}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
            t.icone?.let { IconeReacao(it, Modifier.padding(horizontal = 8.dp)) }
            if (menu.isNotEmpty()) BotaoMenu(menu, descricao = "Opções da ${t.nome}")
            Icon(if (aberta) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (aberta) "Recolher" else "Mostrar episódios")
        }
    }
}

/** Nome do episódio sem entregar o título de um que ainda não foi visto. */
private fun nomeSeguro(e: EpisodioVisto, idioma: Idioma, ocultar: Boolean): String {
    val nome = e.episodio.nome(idioma)
    return if (nome.isBlank() || (ocultar && e.vezes == 0)) "Episódio ${e.episodio.numero}" else "${e.episodio.numero}. $nome"
}

@Composable
private fun LinhaEpisodio(indice: Int, total: Int, e: EpisodioVisto, s: SerieCompleta, proximo: Boolean, aoTocar: () -> Unit) {
    val comandos = LocalComandos.current
    val ocultar = LocalAjustes.current.ocultarSpoilers
    val disponivel = s.estaDisponivel(e)
    Linha(
        indice, total, nomeSeguro(e, s.serie.idioma, ocultar), Modifier.padding(horizontal = 16.dp),
        detalhe = e.episodio.exibicao?.porExtenso() ?: if (s.serie.catalogoId == null) null else "Sem data",
        aoTocar = aoTocar, destaque = proximo,
        depois = {
            val reacao = e.episodio.reacao
            when {
                e.vezesNaRodada > 0 && reacao != null -> IconeReacao(reacao.comoIcone()!!, Modifier.padding(12.dp))
                e.vezesNaRodada > 0 -> Icon(Icons.Rounded.Check, "Visto", Modifier.padding(12.dp), MaterialTheme.colorScheme.secondary)
                disponivel -> IconButton({ comandos.marcarEpisodio(e.episodio.id, e.episodio.codigo()) }) {
                    Icon(Icons.Rounded.RadioButtonUnchecked, "Marcar ${e.episodio.codigo()} como visto", tint = MaterialTheme.colorScheme.secondary)
                }
            }
        },
    )
}

@Composable
private fun FolhaEpisodio(
    e: EpisodioVisto,
    s: SerieCompleta,
    aoFechar: () -> Unit,
    aoTraduzir: () -> Unit,
    aoMarcarComData: () -> Unit,
    aoMarcarAteAqui: () -> Unit,
) {
    val comandos = LocalComandos.current
    val episodio = e.episodio
    val nome = episodio.nome(s.serie.idioma)
    val resumo = episodio.resumo(s.serie.idioma)
    val emPortugues = s.serie.idioma == Idioma.PORTUGUES
    val vistos by remember(episodio.id) { comandos.filmes.vistosDoEpisodio(episodio.id) }.collectAsStateWithLifecycle(emptyList())
    val notas by remember(episodio.id) { comandos.filmes.anotacoesDoEpisodio(episodio.id) }.collectAsStateWithLifecycle(emptyList())
    val protegido = LocalAjustes.current.ocultarSpoilers && e.vezes == 0
    var revelado by rememberSaveable(episodio.id) { mutableStateOf(false) }
    val visivel = !protegido || revelado

    ModalBottomSheet(aoFechar, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
            val temConteudo = nome.isNotBlank() || resumo.isNotBlank() || episodio.imagem != null
            if (!visivel && temConteudo) {
                Surface({ revelado = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.VisibilityOff, null)
                        Text("Toque para ver imagem, título e resumo", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            AnimatedVisibility(visivel && episodio.imagem != null) {
                Capa(episodio.imagem, "", Modifier.fillMaxWidth().aspectRatio(16f / 9f), RoundedCornerShape(28.dp))
            }
            Text(
                if (visivel && nome.isNotBlank()) nome else "Episódio ${episodio.numero}",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                listOfNotNull(episodio.codigo(), episodio.exibicao?.porExtenso(), episodio.duracao?.let(::duracaoPorExtenso)).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (visivel) {
                Sinopse(resumo)
                if (emPortugues && episodio.traduzido) {
                    Text("Traduzido pelo Google", Modifier.padding(horizontal = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                if (emPortugues && episodio.faltaTraduzir) {
                    OutlinedButton(aoTraduzir) {
                        Icon(Icons.Rounded.Translate, null, Modifier.padding(end = 8.dp).size(20.dp))
                        Text("Traduzir com o Google")
                    }
                }
            }
            if (s.estaDisponivel(e)) {
                BotaoPartido(
                    if (e.vezesNaRodada == 0) "Marcar visto" else "Vi de novo", Icons.Rounded.Check,
                    { aoFechar(); comandos.marcarEpisodio(episodio.id, episodio.codigo()) },
                    listOf(
                        ItemMenu("Marcar com outra data", Icons.Rounded.CalendarMonth, aoMarcarComData),
                        ItemMenu("Marcar todos até aqui", Icons.Rounded.DoneAll) { aoFechar(); aoMarcarAteAqui() },
                    ),
                )
                TituloSecao("O que achei")
                BotoesReacao(episodio.reacao, { comandos.fazer { comandos.filmes.reagirEpisodio(episodio.id, it) } })
            } else {
                // Exibição antecipada ou data errada no TVmaze: ainda dá para marcar.
                Button({ aoFechar(); comandos.marcarEpisodio(episodio.id, episodio.codigo()) }) { Text("Já vi este episódio") }
            }
            Column { Historico(vistos) }
            Column {
                Anotacoes(
                    notas, { data, texto -> Anotacao(episodioId = episodio.id, data = data, texto = texto) },
                    { comandos.fazer { comandos.filmes.salvar(it) } }, { comandos.fazer { comandos.filmes.excluir(it) } },
                )
            }
        }
    }
}
