@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.vereler.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SentimentNeutral
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbsUpDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.vereler.dados.Reacao
import app.vereler.dados.Tema
import app.vereler.dominio.IconeCalculado
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

val portugues: Locale = Locale.forLanguageTag("pt-BR")
private val formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy", portugues)
fun LocalDate.porExtenso(): String = format(formatoData)
fun LocalDate?.ouSemData(): String = this?.porExtenso() ?: "Sem data"

fun plural(n: Int, um: String, varios: String) = if (n == 1) "1 $um" else "$n $varios"

/** Ícones da barra do sistema acompanham o tema do app, e não o do aparelho. */
@Composable
fun BarrasDoSistema() {
    val vista = LocalView.current
    val claro = temaAtual() == Tema.CLARO
    SideEffect {
        (vista.context as? Activity)?.window?.let {
            WindowCompat.getInsetsController(it, vista).apply {
                isAppearanceLightStatusBars = claro
                isAppearanceLightNavigationBars = claro
            }
        }
    }
}

// ---- Capas ----

/** [modelo] é o nome do arquivo guardado ou um endereço da internet. Sem imagem, mostra o título. */
@Composable
fun Capa(modelo: String?, titulo: String, modifier: Modifier = Modifier, forma: Shape = RoundedCornerShape(16.dp)) {
    val capas = LocalComandos.current.partes.capas
    Box(modifier.clip(forma).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
        if (modelo == null) {
            Text(
                titulo, Modifier.padding(6.dp), MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 4,
                textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
            )
        } else {
            val origem = remember(modelo) { if ("://" in modelo) modelo else capas.arquivo(modelo) }
            AsyncImage(origem, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** Capa com título embaixo, para grades e fileiras. */
@Composable
fun CartaoCapa(
    capa: String?,
    titulo: String,
    legenda: String,
    aoTocar: () -> Unit,
    modifier: Modifier = Modifier,
    icone: IconeCalculado? = null,
    lerAntes: Boolean = false,
) {
    Column(modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = aoTocar).padding(6.dp)) {
        Box {
            Capa(capa, titulo, Modifier.fillMaxWidth().aspectRatio(2f / 3f), RoundedCornerShape(20.dp))
            if (icone != null) {
                Surface(
                    Modifier.align(Alignment.BottomEnd).padding(6.dp), CircleShape, MaterialTheme.colorScheme.surface,
                ) { IconeReacao(icone, Modifier.padding(6.dp).size(16.dp)) }
            }
            if (lerAntes) {
                Surface(Modifier.align(Alignment.TopStart).padding(6.dp), CircleShape, MaterialTheme.colorScheme.primary) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, "Tem livro para ler antes", Modifier.padding(6.dp).size(18.dp))
                }
            }
        }
        Text(
            titulo, Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), fontWeight = FontWeight.Bold, maxLines = 2,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
        )
        Text(
            legenda, Modifier.padding(horizontal = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
        )
    }
}

// ---- Reações ----

val Reacao.icone: ImageVector
    get() = when (this) {
        Reacao.BAIXO -> Icons.Rounded.ThumbDown
        Reacao.NEUTRO -> Icons.Rounded.SentimentNeutral
        Reacao.CIMA -> Icons.Rounded.ThumbUp
        Reacao.CORACAO -> Icons.Rounded.Favorite
    }

@Composable
fun IconeReacao(calculado: IconeCalculado, modifier: Modifier = Modifier) = when (calculado) {
    is IconeCalculado.Unico ->
        Icon(calculado.reacao.icone, calculado.reacao.rotulo, modifier, MaterialTheme.colorScheme.secondary)
    IconeCalculado.Divergente ->
        Icon(Icons.Rounded.ThumbsUpDown, "Opiniões divididas", modifier, MaterialTheme.colorScheme.secondary)
}

fun Reacao?.comoIcone() = this?.let { IconeCalculado.Unico(it) }

/** Tocar na reação escolhida a remove. */
@Composable
fun BotoesReacao(atual: Reacao?, aoMudar: (Reacao?) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(8.dp)) {
        Reacao.entries.forEach { reacao ->
            FilledIconToggleButton(
                checked = atual == reacao, onCheckedChange = { aoMudar(reacao.takeIf { it != atual }) },
                shapes = IconButtonDefaults.toggleableShapes(), modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Icon(reacao.icone, reacao.rotulo) }
        }
    }
}

// ---- Listas e seções ----

@Composable
fun TituloSecao(texto: String, modifier: Modifier = Modifier, acao: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(texto, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        acao?.invoke()
    }
}

/** Uma linha de um grupo segmentado; os cantos dependem da posição no grupo. */
@Composable
fun Linha(
    indice: Int,
    total: Int,
    titulo: String,
    modifier: Modifier = Modifier,
    detalhe: String? = null,
    aoTocar: (() -> Unit)? = null,
    destaque: Boolean = false,
    linhasDoTitulo: Int = 2,
    antes: (@Composable () -> Unit)? = null,
    depois: (@Composable () -> Unit)? = null,
) {
    val formas = ListItemDefaults.segmentedShapes(indice, total)
    val cores = ListItemDefaults.segmentedColors(
        containerColor = if (destaque) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    )
    val margem = modifier.padding(bottom = if (indice == total - 1) 0.dp else ListItemDefaults.SegmentedGap)
    val apoio: (@Composable () -> Unit)? = detalhe?.let { { Text(it) } }
    val texto: @Composable () -> Unit = {
        Text(titulo, fontWeight = FontWeight.SemiBold, maxLines = linhasDoTitulo, overflow = TextOverflow.Ellipsis)
    }
    if (aoTocar != null) {
        SegmentedListItem(
            onClick = aoTocar, shapes = formas, modifier = margem, leadingContent = antes, trailingContent = depois,
            supportingContent = apoio, verticalAlignment = Alignment.CenterVertically, colors = cores, content = texto,
        )
    } else {
        SegmentedListItem(
            shapes = formas, modifier = margem, leadingContent = antes, trailingContent = depois,
            supportingContent = apoio, verticalAlignment = Alignment.CenterVertically, colors = cores, content = texto,
        )
    }
}

fun <T> LazyListScope.grupo(itens: List<T>, chave: (T) -> Any, linha: @Composable (Int, T) -> Unit) =
    items(itens.size, { chave(itens[it]) }) { linha(it, itens[it]) }

@Composable
fun Vazio(titulo: String, texto: String, modifier: Modifier = Modifier, botao: String? = null, aoTocar: () -> Unit = {}) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
    ) {
        Text(titulo, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (botao != null) Button(aoTocar) { Text(botao) }
    }
}

@Composable
fun Carregando(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { LoadingIndicator(Modifier.size(64.dp)) }
}

@Composable
fun Progresso(valor: Float, modifier: Modifier = Modifier) {
    // Parada: a onda em movimento redesenharia a tela o tempo todo, gastando bateria.
    LinearWavyProgressIndicator({ valor.coerceIn(0f, 1f) }, modifier.fillMaxWidth(), waveSpeed = 0.dp)
}

// ---- Botões e menus ----

class ItemMenu(val texto: String, val icone: ImageVector? = null, val acao: () -> Unit)

@Composable
private fun Itens(itens: List<ItemMenu>, aoFechar: () -> Unit) = itens.forEach { item ->
    DropdownMenuItem(
        text = { Text(item.texto) },
        onClick = { aoFechar(); item.acao() },
        leadingIcon = item.icone?.let { { Icon(it, null) } },
    )
}

@Composable
fun BotaoMenu(itens: List<ItemMenu>, modifier: Modifier = Modifier, descricao: String = "Mais opções") {
    var aberto by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton({ aberto = true }) { Icon(Icons.Rounded.MoreVert, descricao) }
        DropdownMenu(aberto, { aberto = false }, shape = RoundedCornerShape(20.dp)) { Itens(itens) { aberto = false } }
    }
}

@Composable
fun BotaoTexto(aoTocar: () -> Unit, conteudo: @Composable RowScope.() -> Unit) =
    TextButton(aoTocar, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.secondary), content = conteudo)

/** Ação principal, com as variações dela na parte menor do botão. */
@Composable
fun BotaoPartido(texto: String, icone: ImageVector, aoTocar: () -> Unit, itens: List<ItemMenu>, modifier: Modifier = Modifier) {
    var aberto by remember { mutableStateOf(false) }
    val altura = SplitButtonDefaults.MediumContainerHeight
    Box(modifier.fillMaxWidth()) {
        SplitButtonLayout(
            modifier = Modifier.fillMaxWidth(),
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    aoTocar, Modifier.fillMaxWidth().heightIn(altura), shapes = SplitButtonDefaults.leadingButtonShapesFor(altura),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Icon(icone, null, Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(texto, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    aberto, { aberto = it }, Modifier.heightIn(altura), shapes = SplitButtonDefaults.trailingButtonShapesFor(altura),
                ) { Icon(Icons.Rounded.KeyboardArrowDown, "Outras opções") }
            },
        )
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(aberto, { aberto = false }, shape = RoundedCornerShape(20.dp)) { Itens(itens) { aberto = false } }
        }
    }
}

// ---- Estrutura das telas internas ----

/** Barra com voltar, título e menu, fixa acima do [conteudo]. */
@Composable
fun Moldura(titulo: String, menu: List<ItemMenu> = emptyList(), conteudo: @Composable (PaddingValues) -> Unit) {
    val comandos = LocalComandos.current
    val margens = WindowInsets.safeDrawing // inclui o teclado, para ele não cobrir os campos
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(margens.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                comandos::voltar, IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
            ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar") }
            Text(
                titulo, Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            if (menu.isNotEmpty()) BotaoMenu(menu)
        }
        conteudo(margens.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom).asPaddingValues())
    }
}

@Composable
fun TelaInterna(titulo: String = "", menu: List<ItemMenu> = emptyList(), conteudo: LazyListScope.() -> Unit) =
    Moldura(titulo, menu) { margens ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = margens) {
            conteudo()
            item(key = "fim") { Spacer(Modifier.size(32.dp)) }
        }
    }

/** Campo de busca, filtros e uma grade de capas. */
@Composable
fun TelaBiblioteca(filtros: @Composable ColumnScope.() -> Unit, capas: LazyGridScope.() -> Unit) = Moldura("Biblioteca") { margens ->
    Box(Modifier.padding(margens)) {
        LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(4.dp), content = filtros) }
            capas()
        }
    }
}

/** Entrada da biblioteca nas telas de início. */
@Composable
fun LinhaBiblioteca(livros: Boolean, total: String, modifier: Modifier = Modifier) {
    val comandos = LocalComandos.current
    Linha(
        0, 1, "Biblioteca", modifier, detalhe = total, aoTocar = { comandos.ir(RotaBiblioteca(livros)) },
        antes = { Icon(Icons.Rounded.GridView, null) }, depois = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null) },
    )
}

/** Item com a margem lateral padrão. */
fun LazyListScope.bloco(chave: Any? = null, conteudo: @Composable ColumnScope.() -> Unit) =
    item(chave) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), content = conteudo) }

// ---- Diálogos ----

@Composable
fun Confirmar(titulo: String, texto: String, botao: String, aoFechar: () -> Unit, aoConfirmar: () -> Unit) {
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text(titulo) },
        text = { Text(texto) },
        confirmButton = { Button({ aoFechar(); aoConfirmar() }) { Text(botao) } },
        dismissButton = { BotaoTexto(aoFechar) { Text("Cancelar") } },
    )
}

@Composable
fun DialogoData(aoFechar: () -> Unit, inicial: LocalDate? = null, aoEscolher: (LocalDate?) -> Unit) {
    val estado = rememberDatePickerState((inicial ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = aoFechar,
        confirmButton = {
            Button({
                aoFechar()
                estado.selectedDateMillis?.let { aoEscolher(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }, enabled = estado.selectedDateMillis != null) { Text("Usar data") }
        },
        dismissButton = {
            BotaoTexto({ aoFechar(); aoEscolher(null) }) { Text("Sem data") }
            BotaoTexto(aoFechar) { Text("Cancelar") }
        },
    ) { DatePicker(estado, Modifier.verticalScroll(rememberScrollState())) }
}

private val textoComum = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

class Campo(
    val rotulo: String,
    val inicial: String = "",
    val longo: Boolean = false,
    val obrigatorio: Boolean = false,
    val numero: Boolean = false,
)

@Composable
fun DialogoCampos(
    titulo: String,
    campos: List<Campo>,
    aoFechar: () -> Unit,
    aoExcluir: (() -> Unit)? = null,
    aoSalvar: (List<String>) -> Unit,
) {
    val valores = remember { mutableStateListOf(*campos.map { it.inicial }.toTypedArray()) }
    AlertDialog(
        onDismissRequest = aoFechar,
        title = { Text(titulo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                campos.forEachIndexed { i, campo ->
                    OutlinedTextField(
                        valores[i], { valores[i] = if (campo.numero) it.filter(Char::isDigit).take(4) else it }, Modifier.fillMaxWidth(),
                        label = { Text(campo.rotulo) },
                        keyboardOptions = if (campo.numero) KeyboardOptions(keyboardType = KeyboardType.Number) else textoComum,
                        singleLine = !campo.longo, minLines = if (campo.longo) 3 else 1, shape = RoundedCornerShape(16.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                { aoFechar(); aoSalvar(valores.map { it.trim() }) },
                enabled = campos.indices.all { !campos[it].obrigatorio || valores[it].isNotBlank() },
            ) { Text("Salvar") }
        },
        dismissButton = {
            if (aoExcluir != null) BotaoTexto({ aoFechar(); aoExcluir() }) { Text("Excluir") }
            BotaoTexto(aoFechar) { Text("Cancelar") }
        },
    )
}

// ---- Aviso no pé da tela ----

@Composable
fun AvisoNoPe(comandos: Comandos, modifier: Modifier = Modifier) {
    val aviso = comandos.aviso
    var ultimo by remember { mutableStateOf<Aviso?>(null) }
    if (aviso != null) ultimo = aviso
    LaunchedEffect(aviso) {
        if (aviso != null) {
            delay(if (aviso.acao != null) 10000 else if (aviso.reagir != null) 7000 else 5000)
            if (comandos.aviso === aviso) comandos.aviso = null
        }
    }
    AnimatedVisibility(
        aviso != null, modifier, enter = slideInVertically { it }, exit = slideOutVertically { it },
    ) {
        val mostrado = ultimo ?: return@AnimatedVisibility
        Surface(
            Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth(), RoundedCornerShape(28.dp),
            MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 6.dp,
        ) {
            Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(mostrado.texto, Modifier.weight(1f).padding(vertical = 8.dp), fontWeight = FontWeight.SemiBold)
                    mostrado.desfazer?.let { desfazer ->
                        BotaoTexto({ comandos.aviso = null; comandos.fazer { desfazer() } }) { Text("Desfazer") }
                    }
                    mostrado.acao?.let { acao -> BotaoTexto({ comandos.aviso = null; acao.acao() }) { Text(acao.texto) } }
                }
                mostrado.reagir?.let { reagir ->
                    BotoesReacao(null, { r -> comandos.aviso = null; if (r != null) comandos.fazer { reagir(r) } }, Modifier.padding(end = 8.dp))
                }
            }
        }
    }
}
