package app.vereler.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vereler.BuildConfig
import app.vereler.dados.Ajustes
import app.vereler.dados.CorDestaque
import app.vereler.dados.ErroBackup
import app.vereler.dados.Fonte
import app.vereler.dados.Tema
import java.time.LocalDate

@Composable
fun TelaAjustes() {
    val comandos = LocalComandos.current
    val ajustes = LocalAjustes.current
    fun mudar(mudanca: (Ajustes) -> Ajustes) = comandos.fazer { comandos.partes.preferencias.mudar(mudanca) }

    TelaInterna("Ajustes") {
        bloco {
            TituloSecao("Tema")
            val atual = temaAtual()
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                Tema.entries.forEachIndexed { i, tema ->
                    ToggleButton(
                        atual == tema, { mudar { it.copy(tema = tema) } }, Modifier.weight(1f),
                        shapes = when (i) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            Tema.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp, 14.dp),
                    ) { Text(tema.rotulo) }
                }
            }
            TituloSecao("Cor de destaque", Modifier.padding(top = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CorDestaque.entries.chunked(5).forEach { fila ->
                    Row { fila.forEach { AmostraDeCor(it, it == ajustes.cor, Modifier.weight(1f)) { mudar { a -> a.copy(cor = it) } } } }
                }
            }
        }
        bloco {
            TituloSecao("Fonte", Modifier.padding(top = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Fonte.entries.chunked(2).forEach { fila ->
                    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        fila.forEachIndexed { i, fonte ->
                            ToggleButton(
                                ajustes.fonte == fonte, { mudar { it.copy(fonte = fonte) } }, Modifier.weight(1f),
                                shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes() else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp, 14.dp),
                            ) { Text(fonte.rotulo, fontFamily = fonte.familia, maxLines = 1) }
                        }
                    }
                }
            }
        }
        bloco {
            TituloSecao("Aparência e avisos", Modifier.padding(top = 8.dp))
            Chave(0, 3, "Usar a cor da capa", "Nas telas de cada título", ajustes.corDaCapa) { mudar { a -> a.copy(corDaCapa = it) } }
            Chave(1, 3, "Esconder spoilers", "Imagem, título e resumo de episódios não vistos", ajustes.ocultarSpoilers) { mudar { a -> a.copy(ocultarSpoilers = it) } }
            AvisoDeEpisodios(ajustes) { mudar { a -> a.copy(avisarEpisodios = it) } }
        }
        bloco { SecaoTvdb() }
        bloco { SecaoBackup() }
        bloco {
            TituloSecao("Sobre", Modifier.padding(top = 8.dp))
            Text(
                "Ver e ler ${BuildConfig.VERSION_NAME}. Filmes e séries: Wikidata, Wikipédia e TVmaze (tvmaze.com), com textos sob a licença " +
                    "CC BY-SA. Episódios também do TheTVDB (thetvdb.com), quando há uma chave. Livros: Google Books, Open Library e Wikidata. " +
                    "Fontes Roboto e Google Sans Flex sob a licença SIL Open Font License 1.1.\n\n" +
                    "Este app pode conter traduções feitas pelo Google. O Google não oferece nenhuma garantia sobre elas, expressa ou implícita, " +
                    "nem de exatidão, confiabilidade, comercialização, adequação a um fim específico ou não violação.",
                Modifier.padding(4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun AmostraDeCor(cor: CorDestaque, escolhida: Boolean, modifier: Modifier, aoTocar: () -> Unit) {
    val tom = Color(cor.argb)
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).selectable(escolhida, role = Role.RadioButton, onClick = aoTocar).padding(vertical = 6.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp).background(tom, if (escolhida) RoundedCornerShape(16.dp) else CircleShape), Alignment.Center) {
            if (escolhida) Icon(Icons.Rounded.Check, null, tint = if (contraste(Color.White, tom) >= 4f) Color.White else Color(0xFF111111))
        }
        Text(cor.rotulo, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun Chave(indice: Int, total: Int, titulo: String, detalhe: String, ligada: Boolean, aoMudar: (Boolean) -> Unit) =
    Linha(indice, total, titulo, detalhe = detalhe, aoTocar = { aoMudar(!ligada) }, depois = { Switch(ligada, aoMudar) })

@Composable
private fun AvisoDeEpisodios(ajustes: Ajustes, aoMudar: (Boolean) -> Unit) {
    val contexto = LocalContext.current
    var permitido by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val comandos = LocalComandos.current
    val pedido = rememberLauncherForActivityResult(RequestPermission()) { concedida ->
        permitido = concedida
        if (!concedida) comandos.aviso = Aviso("O aparelho bloqueou os avisos. Libere nas configurações do Android.")
    }
    Chave(2, 3, "Avisar de episódio novo", if (permitido) "Uma vez por dia" else "Falta permitir no aparelho", ajustes.avisarEpisodios && permitido) {
        aoMudar(it)
        if (it && !permitido) pedido.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
private fun SecaoTvdb() {
    val comandos = LocalComandos.current
    val partes = comandos.partes
    val chave by partes.preferencias.chaveTvdb.collectAsStateWithLifecycle("")
    val navegador = LocalUriHandler.current
    var editando by remember { mutableStateOf(false) }

    TituloSecao("Episódios em português", Modifier.padding(top = 8.dp))
    Text(
        "O app procura no TheTVDB, na Wikipédia e no Wikidata, nessa ordem. O TheTVDB precisa de uma chave gratuita; sem ela, a busca começa na Wikipédia.",
        Modifier.padding(4.dp), MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Linha(
        0, 1, "Chave do TheTVDB", detalhe = if (chave.isEmpty()) "Nenhuma" else "Guardada só neste aparelho", aoTocar = { editando = true },
        depois = {
            if (chave.isEmpty()) BotaoTexto({ navegador.openUri("https://thetvdb.com/api-information/signup") }) { Text("Criar chave") }
            else IconButton({ comandos.fazer { partes.preferencias.guardarChaveTvdb("") } }) { Icon(Icons.Rounded.Close, "Remover a chave") }
        },
    )
    if (editando) {
        DialogoCampos("Chave do TheTVDB", listOf(Campo("Chave", obrigatorio = true)), { editando = false }) { (nova) ->
            comandos.fazer {
                partes.tvdb.entrar(nova)
                partes.preferencias.guardarChaveTvdb(nova)
                comandos.aviso = Aviso("Chave aceita. Procurando os episódios…")
                partes.filmes.lerSeries().filter { it.serie.catalogoId != null }.forEach { partes.filmes.buscarPortugues(it.serie.id) }
                comandos.aviso = Aviso("Episódios atualizados")
            }
        }
    }
}

@Composable
private fun SecaoBackup() {
    val comandos = LocalComandos.current
    val contexto = LocalContext.current
    var restaurar by remember { mutableStateOf<android.net.Uri?>(null) }
    var ocupado by remember { mutableStateOf(false) }

    fun executar(mensagem: String, bloco: suspend () -> Unit) {
        ocupado = true
        comandos.fazer {
            try {
                bloco()
                comandos.aviso = Aviso(mensagem)
            } finally {
                ocupado = false
            }
        }
    }
    val salvar = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        if (uri != null) executar("Backup salvo") {
            val saida = contexto.contentResolver.openOutputStream(uri) ?: throw ErroBackup("Não foi possível escrever no arquivo.")
            comandos.partes.backup.exportar(saida)
        }
    }
    val abrir = rememberLauncherForActivityResult(OpenDocument()) { restaurar = it }
    fun tentar(acao: () -> Unit) = try {
        acao()
    } catch (_: ActivityNotFoundException) {
        comandos.aviso = Aviso("Não há um app de arquivos neste aparelho.")
    }

    TituloSecao("Backup", Modifier.padding(top = 8.dp))
    Text("Um arquivo .zip com tudo o que você registrou e as capas.", Modifier.padding(4.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
        Button({ tentar { salvar.launch("ver-e-ler-${LocalDate.now()}.zip") } }, enabled = !ocupado) { Text("Salvar backup") }
        OutlinedButton({ tentar { abrir.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) } }, enabled = !ocupado) { Text("Restaurar") }
    }
    restaurar?.let { uri ->
        Confirmar("Restaurar este backup?", "Tudo o que está no app agora será trocado pelo conteúdo do arquivo.", "Restaurar", { restaurar = null }) {
            executar("Backup restaurado") {
                val entrada = contexto.contentResolver.openInputStream(uri) ?: throw ErroBackup("Não foi possível abrir o arquivo.")
                comandos.partes.backup.restaurar(entrada)
            }
        }
    }
}
