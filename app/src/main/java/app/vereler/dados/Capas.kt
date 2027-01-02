package app.vereler.dados

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.palette.graphics.Palette
import app.vereler.rede.Http
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class CapaSalva(val arquivo: String, val cor: Int?)

/** Capas guardadas como arquivos no aparelho. O banco guarda só o nome de cada uma. */
class Capas(private val contexto: Context, private val http: Http) {
    val pasta: File = File(contexto.filesDir, "capas").apply { mkdirs() }

    fun arquivo(nome: String) = File(pasta, nome)

    /** Sem internet ou com imagem estragada, o título fica sem capa. */
    suspend fun baixar(endereco: String?): CapaSalva? {
        if (endereco == null) return null
        val destino = novo()
        return try {
            http.baixar(endereco, destino)
            withContext(Dispatchers.Default) {
                val original = BitmapFactory.decodeFile(destino.path) ?: throw IOException("Imagem inválida")
                val imagem = reduzir(original)
                if (imagem !== original) destino.outputStream().use { imagem.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                CapaSalva(destino.name, corDe(imagem))
            }
        } catch (_: IOException) {
            destino.delete()
            null
        }
    }

    suspend fun copiar(origem: Uri): CapaSalva? = withContext(Dispatchers.IO) {
        val destino = novo()
        try {
            val imagem = reduzir(abrir(origem) ?: return@withContext null)
            destino.outputStream().use { imagem.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            CapaSalva(destino.name, corDe(imagem))
        } catch (_: IOException) {
            destino.delete()
            null
        }
    }

    suspend fun apagar(vararg nomes: String?) = withContext(Dispatchers.IO) {
        nomes.filterNotNull().forEach { arquivo(it).delete() }
    }

    /** Apaga imagens sem dono há mais de um dia, como a capa antiga de um livro editado. */
    suspend fun limpar(emUso: Set<String>) = withContext(Dispatchers.IO) {
        val ontem = System.currentTimeMillis() - 24 * 60 * 60 * 1000
        pasta.listFiles().orEmpty().filter { it.name !in emUso && it.lastModified() < ontem }.forEach { it.delete() }
    }

    private fun novo() = arquivo("${UUID.randomUUID()}.jpg")

    private fun abrir(origem: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(contexto.contentResolver, origem)) { decodificador, info, _ ->
            decodificador.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decodificador.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / LADO_MAXIMO))
        }
    } else {
        contexto.contentResolver.openInputStream(origem)?.use { BitmapFactory.decodeStream(it) }
    }

    private fun reduzir(imagem: Bitmap): Bitmap {
        val maior = maxOf(imagem.width, imagem.height)
        if (maior <= LADO_MAXIMO) return imagem
        val escala = LADO_MAXIMO.toFloat() / maior
        return Bitmap.createScaledBitmap(
            imagem, (imagem.width * escala).toInt().coerceAtLeast(1), (imagem.height * escala).toInt().coerceAtLeast(1), true,
        )
    }

    private fun corDe(imagem: Bitmap): Int? {
        val p = Palette.from(imagem).generate()
        return (p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.darkVibrantSwatch ?: p.mutedSwatch ?: p.dominantSwatch)?.rgb
    }

    private companion object {
        const val LADO_MAXIMO = 1000
    }
}
