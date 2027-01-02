package app.vereler.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.vereler.Partes
import app.vereler.dados.Desfazer
import app.vereler.dados.Reacao
import app.vereler.ui.filmes.BibliotecaFilmes
import app.vereler.ui.filmes.TelaColecao
import app.vereler.ui.filmes.TelaEditarFilme
import app.vereler.ui.filmes.TelaFilme
import app.vereler.ui.filmes.TelaNovaSerie
import app.vereler.ui.filmes.TelaSerie
import app.vereler.ui.livros.BibliotecaLivros
import app.vereler.ui.livros.TelaEditarLivro
import app.vereler.ui.livros.TelaLista
import app.vereler.ui.livros.TelaLivro
import app.vereler.ui.livros.TelaSaga
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object Principal
@Serializable object RotaAjustes
@Serializable data class RotaBusca(val livros: Boolean, val texto: String = "", val volumeId: Long = 0, val originalId: Long = 0)
@Serializable data class RotaBiblioteca(val livros: Boolean)
@Serializable data class RotaFilme(val id: Long)
@Serializable data class RotaSerie(val id: Long)
@Serializable data class RotaColecao(val id: Long)
@Serializable data class RotaEditarFilme(val id: Long = 0, val titulo: String = "")
@Serializable data class RotaNovaSerie(val titulo: String = "")
@Serializable data class RotaLivro(val id: Long)
@Serializable data class RotaSaga(val id: Long)
@Serializable data class RotaLista(val id: Long)
@Serializable data class RotaEditarLivro(val id: Long = 0, val titulo: String = "", val volumeId: Long = 0, val originalId: Long = 0)
@Serializable data class RotaRetrospectiva(val ano: Int, val livros: Boolean)

/** Mensagem curta no pé da tela, que pode pedir a reação oferecer desfazer ou levar a outra ação. */
data class Aviso(
    val texto: String,
    val desfazer: Desfazer? = null,
    val acao: ItemMenu? = null,
    val reagir: (suspend (Reacao) -> Unit)? = null,
)

/** O que toda tela usa: dados, navegação e avisos. */
class Comandos(val partes: Partes, val nav: NavHostController) {
    var aviso by mutableStateOf<Aviso?>(null)

    val filmes get() = partes.filmes
    val livros get() = partes.livros

    /** Executa fora da tela, para a gravação terminar mesmo que a pessoa saia dela. */
    fun fazer(bloco: suspend () -> Unit) = partes.escopo.launch {
        try {
            bloco()
        } catch (e: IOException) {
            aviso = Aviso(e.message ?: "Não deu certo. Tente de novo.")
        }
    }

    fun ir(rota: Any) = nav.navigate(rota) { launchSingleTop = true }
    fun voltar() { if (nav.previousBackStackEntry != null) nav.popBackStack() }
}

val LocalComandos = staticCompositionLocalOf<Comandos> { error("Fora do app") }

@Composable
fun App(partes: Partes, serieInicial: Long? = null, aoAbrirSerie: () -> Unit = {}) {
    val ajustes by partes.preferencias.ajustes.collectAsStateWithLifecycle(null)
    val nav = rememberNavController()
    val comandos = remember(nav) { Comandos(partes, nav) }
    CompositionLocalProvider(
        // Espera os ajustes para não piscar outro tema na abertura.
        LocalAjustes provides (ajustes ?: return),
        LocalComandos provides comandos,
    ) {
        TemaVerELer {
            BarrasDoSistema()
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box {
                    Navegacao(nav)
                    AvisoNoPe(comandos, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
    LaunchedEffect(Unit) { partes.escopo.launch { partes.originais.procurarPendentes() } }
    LaunchedEffect(serieInicial) {
        if (serieInicial != null) {
            comandos.ir(RotaSerie(serieInicial))
            aoAbrirSerie()
        }
    }
}

@Composable
private fun Navegacao(nav: NavHostController) {
    NavHost(nav, startDestination = Principal) {
        composable<Principal> { TelaPrincipal() }
        composable<RotaAjustes> { TelaAjustes() }
        composable<RotaBusca> { TelaBusca(it.toRoute()) }
        composable<RotaBiblioteca> { if (it.toRoute<RotaBiblioteca>().livros) BibliotecaLivros() else BibliotecaFilmes() }
        composable<RotaFilme> { TelaFilme(it.toRoute<RotaFilme>().id) }
        composable<RotaSerie> { TelaSerie(it.toRoute<RotaSerie>().id) }
        composable<RotaColecao> { TelaColecao(it.toRoute<RotaColecao>().id) }
        composable<RotaEditarFilme> { TelaEditarFilme(it.toRoute()) }
        composable<RotaNovaSerie> { TelaNovaSerie(it.toRoute<RotaNovaSerie>().titulo) }
        composable<RotaLivro> { TelaLivro(it.toRoute<RotaLivro>().id) }
        composable<RotaSaga> { TelaSaga(it.toRoute<RotaSaga>().id) }
        composable<RotaLista> { TelaLista(it.toRoute<RotaLista>().id) }
        composable<RotaEditarLivro> { TelaEditarLivro(it.toRoute()) }
        composable<RotaRetrospectiva> { TelaRetrospectiva(it.toRoute()) }
    }
}
