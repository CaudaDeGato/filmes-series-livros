package app.vereler.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.vereler.dados.CapaSalva

/** Capa atual com a troca por uma imagem do aparelho. */
@Composable
fun ColumnScope.EscolherCapa(capa: String?, titulo: String, aoEscolher: (CapaSalva) -> Unit) {
    val comandos = LocalComandos.current
    val seletor = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) comandos.fazer {
            comandos.partes.capas.copiar(uri)?.let(aoEscolher) ?: run { comandos.aviso = Aviso("Não foi possível ler a imagem") }
        }
    }
    fun abrir() = seletor.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    Column(Modifier.align(Alignment.CenterHorizontally), Arrangement.Center, Alignment.CenterHorizontally) {
        Capa(capa, titulo, Modifier.width(130.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(24.dp)).clickable { abrir() }, RoundedCornerShape(24.dp))
        BotaoTexto(::abrir) { Text(if (capa == null) "Escolher capa" else "Trocar capa") }
    }
}
