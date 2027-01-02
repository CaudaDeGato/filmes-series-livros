package app.vereler.dados

import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class ErroTraducao(mensagem: String, causa: Throwable? = null) : IOException(mensagem, causa)

/** Traduz do inglês para o português. */
interface Tradutor {
    /** Falso enquanto o idioma não foi baixado. */
    suspend fun pronto(): Boolean
    suspend fun traduzir(texto: String): String
}

/** O tradutor do Google que roda no aparelho. Baixa o português uma vez, cerca de 30 MB, e depois não usa a internet. */
class TradutorDoAparelho : Tradutor {
    private val tradutor by lazy {
        Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.ENGLISH).setTargetLanguage(TranslateLanguage.PORTUGUESE).build(),
        )
    }

    override suspend fun pronto(): Boolean = tentar {
        RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.PORTUGUESE).build()).await()
    }

    override suspend fun traduzir(texto: String): String = tentar {
        // Sem internet, o aparelho deixa o download na fila em vez de falhar.
        withTimeoutOrNull(5.minutes) { tradutor.downloadModelIfNeeded(DownloadConditions.Builder().build()).await(); true }
            ?: throw ErroTraducao("O tradutor ainda não baixou. Confira a internet e tente de novo.")
        tradutor.translate(texto).await()
    }

    private suspend fun <T> tentar(bloco: suspend () -> T): T = try {
        bloco()
    } catch (e: MlKitException) {
        throw ErroTraducao("Não foi possível traduzir. Confira a internet e o espaço livre no aparelho.", e)
    }
}
