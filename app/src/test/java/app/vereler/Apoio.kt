package app.vereler

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.vereler.dados.Banco
import app.vereler.dados.CapaSalva
import app.vereler.dados.Tradutor
import app.vereler.rede.Http
import java.io.IOException
import java.util.UUID
import okhttp3.OkHttpClient

val contexto: Context get() = ApplicationProvider.getApplicationContext()

fun bancoDeTeste() = Room.inMemoryDatabaseBuilder(contexto, Banco::class.java).allowMainThreadQueries().build()

/** Como um aparelho sem internet, para os testes não chamarem os serviços de verdade. */
fun httpSemRede() = Http(OkHttpClient.Builder().addInterceptor { throw IOException("Sem rede no teste") }.build())

/** Aplicação sem a rotina diária, que exigiria o WorkManager em todo teste. */
class AppDeTeste : android.app.Application()

fun Partes.capaLisa(cor: Int): CapaSalva {
    val nome = "${UUID.randomUUID()}.jpg"
    val imagem = Bitmap.createBitmap(20, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(cor) }
    capas.arquivo(nome).outputStream().use { imagem.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    return CapaSalva(nome, cor)
}

object TradutorDeTeste : Tradutor {
    override suspend fun pronto() = true
    override suspend fun traduzir(texto: String) = "pt:$texto"
}
