package app.vereler.dados

import app.vereler.rede.json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

@Serializable
data class Registros(
    val colecoes: List<Colecao> = emptyList(),
    val filmes: List<Filme> = emptyList(),
    val series: List<Serie> = emptyList(),
    val episodios: List<Episodio> = emptyList(),
    val vistos: List<Visto> = emptyList(),
    val livros: List<Livro> = emptyList(),
    val leituras: List<Leitura> = emptyList(),
    val sagas: List<Saga> = emptyList(),
    val volumes: List<VolumeSaga> = emptyList(),
    val personagens: List<Personagem> = emptyList(),
    val citacoes: List<Citacao> = emptyList(),
    val listas: List<Lista> = emptyList(),
    val livrosNasListas: List<LivroNaLista> = emptyList(),
    val emprestimos: List<Emprestimo> = emptyList(),
    val metas: List<Meta> = emptyList(),
    val anotacoes: List<Anotacao> = emptyList(),
    val originais: List<Original> = emptyList(),
) {
    fun capas(): Set<String> = (
        filmes.flatMap { listOf(it.capa, it.fundo) } + series.flatMap { listOf(it.capa, it.fundo) } + livros.map { it.capa }
        ).filterNotNull().toSet()
}

@Serializable
private data class Copia(val versao: Int, val ajustes: Ajustes = Ajustes(), val registros: Registros)

class ErroBackup(mensagem: String, causa: Throwable? = null) : IOException(mensagem, causa)

/** Cópia de segurança: um .zip com `dados.json` e a pasta `capas`. */
class Backup(private val dao: CopiaDao, private val capas: Capas, private val preferencias: Preferencias, private val cache: File) {

    suspend fun exportar(saida: OutputStream) = withContext(Dispatchers.IO) {
        val registros = dao.ler()
        ZipOutputStream(saida.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(DADOS))
            zip.write(json.encodeToString(Copia(VERSAO, preferencias.ajustes.first(), registros)).toByteArray())
            zip.closeEntry()
            registros.capas().map(capas::arquivo).filter { it.exists() }.forEach { capa ->
                zip.putNextEntry(ZipEntry("$CAPAS${capa.name}"))
                capa.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Troca tudo pelo conteúdo do arquivo. Nada muda se o arquivo não servir. */
    suspend fun restaurar(entrada: InputStream) = withContext(Dispatchers.IO) {
        val pasta = File(cache, "restauracao").apply { deleteRecursively(); mkdirs() }
        try {
            val copia = abrir(entrada, pasta)
            pasta.listFiles().orEmpty().forEach { it.copyTo(capas.arquivo(it.name), overwrite = true) }
            try {
                dao.substituir(copia.registros)
            } catch (e: android.database.SQLException) {
                throw ErroBackup("O backup está incompleto. Nada foi alterado.", e)
            }
            preferencias.mudar { copia.ajustes }
            val emUso = copia.registros.capas()
            capas.pasta.listFiles().orEmpty().filter { it.name !in emUso }.forEach { it.delete() }
        } finally {
            pasta.deleteRecursively()
        }
    }

    private fun abrir(entrada: InputStream, pasta: File): Copia {
        var copia: Copia? = null
        try {
            ZipInputStream(entrada.buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { item ->
                    when {
                        item.name == DADOS -> copia = json.decodeFromString<Copia>(zip.readBytes().decodeToString())
                        // O nome é conferido para um arquivo adulterado não escrever fora da pasta.
                        nomeDeCapa.matches(item.name) ->
                            File(pasta, item.name.removePrefix(CAPAS)).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
        } catch (e: ZipException) {
            throw ErroBackup("O arquivo está estragado. Nada foi alterado.", e)
        } catch (e: SerializationException) {
            throw ErroBackup("O arquivo não é um backup deste app. Nada foi alterado.", e)
        } catch (e: IllegalArgumentException) {
            throw ErroBackup("O arquivo não é um backup deste app. Nada foi alterado.", e)
        }
        val lida = copia ?: throw ErroBackup("O arquivo não é um backup deste app. Nada foi alterado.")
        if (lida.versao > VERSAO) throw ErroBackup("O backup é de uma versão mais nova do app. Atualize antes de restaurar.")
        return lida
    }

    private companion object {
        const val VERSAO = 1
        const val DADOS = "dados.json"
        const val CAPAS = "capas/"
        val nomeDeCapa = Regex("capas/[A-Za-z0-9-]+\\.jpg")
    }
}
