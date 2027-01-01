package app.vereler

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.vereler.dados.Banco
import app.vereler.dados.CapaSalva
import java.util.UUID

val contexto: Context get() = ApplicationProvider.getApplicationContext()

fun bancoDeTeste() = Room.inMemoryDatabaseBuilder(contexto, Banco::class.java).allowMainThreadQueries().build()

/** Aplicação sem a rotina diária, que exigiria o WorkManager em todo teste. */
class AppDeTeste : android.app.Application()

fun Partes.capaLisa(cor: Int): CapaSalva {
    val nome = "${UUID.randomUUID()}.jpg"
    val imagem = Bitmap.createBitmap(20, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(cor) }
    capas.arquivo(nome).outputStream().use { imagem.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    return CapaSalva(nome, cor)
}
