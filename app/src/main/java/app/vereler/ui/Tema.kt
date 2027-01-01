@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.vereler.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import app.vereler.dados.Ajustes
import app.vereler.dados.Tema

val LocalAjustes = compositionLocalOf { Ajustes() }

@Composable
fun temaAtual(): Tema = LocalAjustes.current.tema ?: if (isSystemInDarkTheme()) Tema.ESCURO else Tema.CLARO

@Composable
fun TemaVerELer(cor: Color = Color(LocalAjustes.current.cor.argb), conteudo: @Composable () -> Unit) {
    val tema = temaAtual()
    MaterialExpressiveTheme(
        colorScheme = remember(tema, cor) { esquema(tema, cor) },
        motionScheme = MotionScheme.expressive(),
        typography = tipografia,
        content = conteudo,
    )
}

/** Nas telas de um título, a cor da capa toma o lugar da cor de destaque, se o ajuste estiver ligado. */
@Composable
fun TemaDaCapa(cor: Int?, conteudo: @Composable () -> Unit) {
    if (cor == null || !LocalAjustes.current.corDaCapa) return conteudo()
    val tema = temaAtual()
    MaterialTheme(
        colorScheme = remember(tema, cor) { esquema(tema, legivel(Color(cor), fundoDe(tema))) },
        content = conteudo,
    )
}

fun contraste(a: Color, b: Color): Float {
    val (claro, escuro) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (claro + 0.05f) / (escuro + 0.05f)
}

/** Clareia ou escurece a cor aos poucos até ela se destacar do fundo. */
fun legivel(cor: Color, fundo: Color, minimo: Float = 3.5f): Color {
    val destino = if (fundo.luminance() < 0.5f) Color.White else Color.Black
    return (0..20).map { lerp(cor, destino, it / 20f) }.first { contraste(it, fundo) >= minimo }
}

private fun fundoDe(tema: Tema) = when (tema) {
    Tema.CLARO -> Color(0xFFFDFDFD)
    Tema.ESCURO -> Color(0xFF121212)
    Tema.AMOLED -> Color.Black
}

/** Fundos sempre neutros; só os elementos de destaque levam a cor escolhida. */
fun esquema(tema: Tema, cor: Color): ColorScheme {
    val fundo = fundoDe(tema)
    val claro = tema == Tema.CLARO
    val texto = if (claro) Color(0xFF1B1B1D) else Color(0xFFF1F1F3)
    val textoFraco = if (claro) Color(0xFF5E5E63) else Color(0xFFA6A6AC)
    fun sobre(forca: Float) = cor.copy(alpha = forca).compositeOver(fundo)
    val sobreCor = if (contraste(Color.White, cor) >= 4f) Color.White else Color(0xFF111111)
    val recipiente = sobre(if (claro) 0.24f else 0.30f)
    val neutros = when (tema) { // do mais baixo ao mais alto
        Tema.CLARO -> listOf(0xFFF7F7F9, 0xFFF3F3F5, 0xFFEFEFF1, 0xFFE9E9EC, 0xFFE2E2E6)
        Tema.ESCURO -> listOf(0xFF181819, 0xFF1C1C1E, 0xFF202022, 0xFF29292C, 0xFF333337)
        Tema.AMOLED -> listOf(0xFF0A0A0B, 0xFF0F0F10, 0xFF151517, 0xFF1E1E21, 0xFF29292C)
    }.map(::Color)
    val base = if (claro) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = cor, onPrimary = sobreCor, primaryContainer = recipiente, onPrimaryContainer = texto,
        inversePrimary = cor,
        // Texto e ícones soltos na cor de destaque precisam de mais contraste que os botões.
        secondary = legivel(cor, fundo, 4.5f), onSecondary = fundo, secondaryContainer = recipiente, onSecondaryContainer = texto,
        tertiary = cor, onTertiary = sobreCor, tertiaryContainer = sobre(if (claro) 0.36f else 0.45f), onTertiaryContainer = texto,
        background = fundo, onBackground = texto, surface = fundo, onSurface = texto,
        surfaceVariant = neutros[3], onSurfaceVariant = textoFraco, surfaceTint = Color.Transparent,
        surfaceBright = if (claro) fundo else neutros[4], surfaceDim = if (claro) neutros[4] else fundo,
        surfaceContainerLowest = fundo, surfaceContainerLow = neutros[0], surfaceContainer = neutros[1],
        surfaceContainerHigh = neutros[2], surfaceContainerHighest = neutros[3],
        inverseSurface = if (claro) Color(0xFF2C2C2F) else Color(0xFFE8E8EB),
        inverseOnSurface = if (claro) Color(0xFFF5F5F7) else Color(0xFF1B1B1D),
        outline = if (claro) Color(0xFF8C8C92) else Color(0xFF77777E),
        outlineVariant = if (claro) Color(0xFFD3D3D8) else Color(0xFF3A3A3F),
    )
}

private val tipografia = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.ExtraBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Bold),
        displayMedium = displayMedium.copy(fontWeight = FontWeight.ExtraBold),
    )
}
